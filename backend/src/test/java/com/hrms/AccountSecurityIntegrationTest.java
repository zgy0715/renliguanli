package com.hrms;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.system.User;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.OperationLogRepository;
import com.hrms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountSecurityIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired UserRepository userRepository;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired OperationLogRepository operationLogRepository;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private User createUser(String username, String password, String role, Long employeeId, int status) {
        User u = new User();
        u.setUsername(username);
        u.setPassword(passwordEncoder.encode(password));
        u.setDisplayName(username + "-显示名");
        u.setRole(role);
        u.setEmployeeId(employeeId);
        u.setStatus(status);
        u.setTokenVersion(0);
        u.setCreatedAt(LocalDateTime.now());
        u.setUpdatedAt(LocalDateTime.now());
        return userRepository.save(u);
    }

    private Employee createEmployee() {
        Employee e = new Employee();
        e.setEmployeeNo("ACC-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 4));
        e.setName("账号测试员工");
        e.setStatus("ACTIVE");
        e.setHireDate(LocalDate.now().minusYears(2));
        return employeeRepository.save(e);
    }

    private JsonNode loginJson(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String loginToken(String username, String password) throws Exception {
        JsonNode root = loginJson(username, password);
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data").path("token").asText();
    }

    private void expectInvalidToken(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.path("code").asInt()).isEqualTo(401);
    }

    @Test
    void disableResetPasswordAndRoleChangeInvalidateExistingTokens() throws Exception {
        String username = "target_" + suffix;
        Employee emp = createEmployee();
        User target = createUser(username, "pass123", "EMPLOYEE", emp.getId(), 1);
        String adminName = "admin_" + suffix;
        createUser(adminName, "admin123", "ADMIN", null, 1);

        String adminToken = loginToken(adminName, "admin123");
        String targetToken = loginToken(username, "pass123");

        // 账号列表不返回密码字段
        MvcResult usersRes = mockMvc.perform(get("/api/system/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String usersJson = usersRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(usersJson).doesNotContain("\"password\"");

        // 普通员工不能访问系统管理接口
        mockMvc.perform(get("/api/system/users").header("Authorization", "Bearer " + targetToken))
                .andExpect(status().isForbidden());

        // 管理员不能停用自己
        User adminUser = userRepository.findByUsername(adminName).orElseThrow();
        mockMvc.perform(put("/api/system/users/" + adminUser.getId() + "/status").param("status", "0")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(400));

        // 禁用后旧 token 立即 401，且无法再次登录
        mockMvc.perform(put("/api/system/users/" + target.getId() + "/status").param("status", "0")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value(0));
        expectInvalidToken(targetToken);
        assertThat(loginJson(username, "pass123").path("code").asInt()).isEqualTo(403);

        // 重新启用后旧 token 仍失效（tokenVersion 已递增），重新登录可用
        mockMvc.perform(put("/api/system/users/" + target.getId() + "/status").param("status", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0));
        expectInvalidToken(targetToken);
        targetToken = loginToken(username, "pass123");

        // 重置密码后旧 token 失效，旧密码不可登录，新密码可登录
        mockMvc.perform(post("/api/system/users/" + target.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"newpass456\"}"))
                .andExpect(jsonPath("$.code").value(0));
        expectInvalidToken(targetToken);
        assertThat(loginJson(username, "pass123").path("code").asInt()).isEqualTo(401);
        targetToken = loginToken(username, "newpass456");

        // 角色变更后旧 token 失效，新登录拿到新角色
        mockMvc.perform(put("/api/system/users/" + target.getId() + "/role").param("role", "HR")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("HR"));
        expectInvalidToken(targetToken);
        JsonNode relogin = loginJson(username, "newpass456");
        assertThat(relogin.path("data").path("role").asText()).isEqualTo("HR");

        // 新建账号、重复校验与审计查询
        String newName = "created_" + suffix;
        mockMvc.perform(post("/api/system/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + newName + "\",\"password\":\"abc12345\","
                                + "\"displayName\":\"新账号\",\"role\":\"HR\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value(newName));
        mockMvc.perform(post("/api/system/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + newName + "\",\"password\":\"abc12345\","
                                + "\"displayName\":\"重复\",\"role\":\"HR\"}"))
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(get("/api/system/logs").param("keyword", "重置账号密码")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").isNumber())
                .andExpect(jsonPath("$.data.list").isArray());
        assertThat(operationLogRepository.findAll()).anyMatch(l -> "系统管理".equals(l.getModule())
                && l.getDescription() != null && l.getDescription().contains("重置账号密码：" + username));
    }

    @Test
    void roleChangeToEmployeeOrManagerRequiresBoundEmployeeProfile() throws Exception {
        String adminName = "roleadmin_" + suffix;
        createUser(adminName, "admin123", "ADMIN", null, 1);
        String adminToken = loginToken(adminName, "admin123");
        User unbound = createUser("unbound_" + suffix, "pass123", "HR", null, 1);

        for (String role : new String[]{"EMPLOYEE", "MANAGER"}) {
            mockMvc.perform(put("/api/system/users/" + unbound.getId() + "/role").param("role", role)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(jsonPath("$.code").value(400));
        }
        // ADMIN/HR 不依赖员工档案，仍可调整
        mockMvc.perform(put("/api/system/users/" + unbound.getId() + "/role").param("role", "ADMIN")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));

        // 绑定档案后可以调整为 EMPLOYEE
        User bound = createUser("bound_" + suffix, "pass123", "HR", createEmployee().getId(), 1);
        mockMvc.perform(put("/api/system/users/" + bound.getId() + "/role").param("role", "EMPLOYEE")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.data.role").value("EMPLOYEE"));
    }

    @Test
    void loginRateLimitBlocksAfterRepeatedFailures() throws Exception {
        String username = "ratelimit_" + suffix;
        createUser(username, "right123", "EMPLOYEE", createEmployee().getId(), 1);

        for (int i = 0; i < 5; i++) {
            assertThat(loginJson(username, "wrongpass").path("code").asInt()).isEqualTo(401);
        }
        JsonNode blocked = loginJson(username, "right123");
        assertThat(blocked.path("code").asInt()).isEqualTo(429);
        assertThat(operationLogRepository.findAll()).anyMatch(l -> "认证".equals(l.getModule())
                && "FAILURE".equals(l.getResult()) && username.equals(l.getOperatorName())
                && l.getDescription().contains("登录失败"));
    }
}
