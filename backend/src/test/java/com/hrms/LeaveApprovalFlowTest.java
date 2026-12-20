package com.hrms;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.domain.attendance.AttendanceRecord;
import com.hrms.domain.attendance.LeaveRequest;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.hr.Todo;
import com.hrms.domain.org.Department;
import com.hrms.domain.system.OperationLog;
import com.hrms.domain.system.User;
import com.hrms.repository.*;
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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LeaveApprovalFlowTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired DepartmentRepository departmentRepository;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired UserRepository userRepository;
    @Autowired LeaveRequestRepository leaveRepository;
    @Autowired TodoRepository todoRepository;
    @Autowired AttendanceRecordRepository attendanceRepository;
    @Autowired OperationLogRepository operationLogRepository;

    private record Ctx(String suffix, Employee applicant, Employee manager, User employeeUser, User managerUser,
                       String employeeToken, String managerToken, String outsiderToken) {
    }

    private Ctx setup() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Department dept = new Department();
        dept.setName("测试部门-" + suffix);
        dept.setCode("TEST");
        dept.setSort(99);
        dept.setStatus(1);
        dept.setCreatedAt(LocalDateTime.now());
        dept.setUpdatedAt(LocalDateTime.now());
        dept = departmentRepository.save(dept);

        Employee manager = new Employee();
        manager.setEmployeeNo("MGR-" + suffix);
        manager.setName("测试主管");
        manager.setDepartment(dept);
        manager.setStatus("ACTIVE");
        manager.setHireDate(LocalDate.of(Year.now().getValue() - 6, 1, 1));
        manager = employeeRepository.save(manager);

        Employee applicant = new Employee();
        applicant.setEmployeeNo("EMP-" + suffix);
        applicant.setName("测试员工");
        applicant.setDepartment(dept);
        applicant.setManagerId(manager.getId());
        applicant.setStatus("ACTIVE");
        applicant.setHireDate(LocalDate.of(Year.now().getValue() - 3, 1, 1));
        applicant = employeeRepository.save(applicant);

        Employee outsiderManagerEmp = new Employee();
        outsiderManagerEmp.setEmployeeNo("OUT-" + suffix);
        outsiderManagerEmp.setName("隔壁主管");
        outsiderManagerEmp.setDepartment(dept);
        outsiderManagerEmp.setStatus("ACTIVE");
        outsiderManagerEmp.setHireDate(LocalDate.of(Year.now().getValue() - 4, 1, 1));
        outsiderManagerEmp = employeeRepository.save(outsiderManagerEmp);

        User managerUser = createUser("mgr_" + suffix, "测试主管账号", "MANAGER", manager.getId());
        User employeeUser = createUser("emp_" + suffix, "测试员工账号", "EMPLOYEE", applicant.getId());
        User outsider = createUser("out_" + suffix, "隔壁主管账号", "MANAGER", outsiderManagerEmp.getId());

        String employeeToken = login("emp_" + suffix, "pass123");
        String managerToken = login("mgr_" + suffix, "pass123");
        String outsiderToken = login("out_" + suffix, "pass123");
        return new Ctx(suffix, applicant, manager, employeeUser, managerUser, employeeToken, managerToken, outsiderToken);
    }

    private User createUser(String username, String displayName, String role, Long employeeId) {
        User u = new User();
        u.setUsername(username);
        u.setPassword(passwordEncoder.encode("pass123"));
        u.setDisplayName(displayName);
        u.setRole(role);
        u.setEmployeeId(employeeId);
        u.setStatus(1);
        u.setTokenVersion(0);
        u.setCreatedAt(LocalDateTime.now());
        u.setUpdatedAt(LocalDateTime.now());
        return userRepository.save(u);
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("token").asText();
    }

    private LocalDate testMonday() {
        LocalDate d = LocalDate.of(Year.now().getValue(), 1, 5);
        while (d.getDayOfWeek() != DayOfWeek.MONDAY) d = d.plusDays(1);
        return d;
    }

    private String applyBody(String type, LocalDate start, LocalDate end, String reason) {
        return "{\"type\":\"" + type + "\",\"startTime\":\"" + start + "T09:00:00\",\"endTime\":\""
                + end + "T18:00:00\",\"reason\":\"" + reason + "\"}";
    }

    private long applyLeave(Ctx ctx, String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/self-service/leaves")
                        .header("Authorization", "Bearer " + ctx.employeeToken())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("id").asLong();
    }

    @Test
    void applyApproveUpdatesBalanceAttendanceTodosAndAudit() throws Exception {
        Ctx ctx = setup();
        LocalDate start = testMonday();
        LocalDate end = start.plusDays(1);
        long leaveId = applyLeave(ctx, applyBody("年假", start, end, "家庭出行"));

        LeaveRequest saved = leaveRepository.findById(leaveId).orElseThrow();
        assertThat(saved.getApproverId()).isEqualTo(ctx.manager().getId());
        assertThat(saved.getDays()).isEqualTo(2.0);

        // 审批待办生成给直属主管账号
        List<Todo> approvalTodos = todoRepository.findByBizIdAndType(leaveId, "审批");
        assertThat(approvalTodos).anyMatch(t -> ctx.managerUser().getId().equals(t.getAssigneeId())
                && "PENDING".equals(t.getStatus()));

        // 主管可见，非审批链主管不可见且不能越权审批
        mockMvc.perform(get("/api/approvals/leaves").param("status", "PENDING")
                        .header("Authorization", "Bearer " + ctx.managerToken()))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.id == " + leaveId + ")]").isNotEmpty());
        mockMvc.perform(get("/api/approvals/leaves").param("status", "PENDING")
                        .header("Authorization", "Bearer " + ctx.outsiderToken()))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.id == " + leaveId + ")]").isEmpty());
        mockMvc.perform(post("/api/approvals/leaves/" + leaveId + "/approve")
                        .header("Authorization", "Bearer " + ctx.outsiderToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"越权\"}"))
                .andExpect(jsonPath("$.code").value(403));

        // 主管通过
        mockMvc.perform(post("/api/approvals/leaves/" + leaveId + "/approve")
                        .header("Authorization", "Bearer " + ctx.managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"同意\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.approverComment").value("同意"));

        // 重复审批与审批后撤回都被拒绝
        mockMvc.perform(post("/api/approvals/leaves/" + leaveId + "/approve")
                        .header("Authorization", "Bearer " + ctx.managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"再来一次\"}"))
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/self-service/leaves/" + leaveId + "/cancel")
                        .header("Authorization", "Bearer " + ctx.employeeToken()))
                .andExpect(jsonPath("$.code").value(400));

        // 考勤联动：区间内工作日生成/更新为 LEAVE
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            List<AttendanceRecord> records = attendanceRepository
                    .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(ctx.applicant().getId(), d, d);
            assertThat(records).isNotEmpty();
            assertThat(records.get(0).getStatus()).isEqualTo("LEAVE");
        }

        // 额度联动：年假已用 2 天
        mockMvc.perform(get("/api/self-service/leave-balance")
                        .header("Authorization", "Bearer " + ctx.employeeToken()))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.annualLeaveUsed").value(2.0))
                .andExpect(jsonPath("$.data.annualLeaveRemain").value(3.0));

        // 待办收口 + 申请人通知
        List<Todo> closed = todoRepository.findByBizIdAndType(leaveId, "审批");
        assertThat(closed).allMatch(t -> "COMPLETED".equals(t.getStatus()));
        assertThat(todoRepository.findByBizIdAndType(leaveId, "通知"))
                .anyMatch(t -> ctx.employeeUser().getId().equals(t.getAssigneeId()) && "PENDING".equals(t.getStatus()));

        // 重叠申请被拒绝
        mockMvc.perform(post("/api/self-service/leaves")
                        .header("Authorization", "Bearer " + ctx.employeeToken())
                        .contentType(MediaType.APPLICATION_JSON).content(applyBody("年假", start, end, "重复申请")))
                .andExpect(jsonPath("$.code").value(400));

        // 审计落库（成功与失败尝试）
        List<OperationLog> logs = operationLogRepository.findAll();
        assertThat(logs).anyMatch(l -> "请假管理".equals(l.getModule()) && "CREATE".equals(l.getAction())
                && leaveId == (l.getTargetId() == null ? -1 : l.getTargetId()) && "SUCCESS".equals(l.getResult()));
        assertThat(logs).anyMatch(l -> "请假管理".equals(l.getModule()) && "APPROVE".equals(l.getAction())
                && "FAILURE".equals(l.getResult()) && l.getDescription().contains("重复处理"));
    }

    @Test
    void cancelPendingAndRejectRequiresCommentAndFreesDates() throws Exception {
        Ctx ctx = setup();
        LocalDate start = testMonday();
        LocalDate end = start;
        long leaveId = applyLeave(ctx, applyBody("事假", start, end, "个人事务"));

        // 撤回待审批
        mockMvc.perform(post("/api/self-service/leaves/" + leaveId + "/cancel")
                        .header("Authorization", "Bearer " + ctx.employeeToken()))
                .andExpect(jsonPath("$.code").value(0));
        assertThat(leaveRepository.findById(leaveId).orElseThrow().getStatus()).isEqualTo("CANCELLED");
        mockMvc.perform(post("/api/approvals/leaves/" + leaveId + "/approve")
                        .header("Authorization", "Bearer " + ctx.managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value(400));

        // 同日重新申请（撤回后不占用时间与额度）
        long secondId = applyLeave(ctx, applyBody("事假", start, end, "重新提交"));
        // 驳回必须填写意见
        mockMvc.perform(post("/api/approvals/leaves/" + secondId + "/reject")
                        .header("Authorization", "Bearer " + ctx.managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"  \"}"))
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/approvals/leaves/" + secondId + "/reject")
                        .header("Authorization", "Bearer " + ctx.managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"业务高峰期\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.approverComment").value("业务高峰期"));
        assertThat(attendanceRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(
                ctx.applicant().getId(), start, end)).isEmpty();
        // 驳回不扣额度，也不阻塞重新申请
        mockMvc.perform(get("/api/self-service/leave-balance")
                        .header("Authorization", "Bearer " + ctx.employeeToken()))
                .andExpect(jsonPath("$.data.personalLeaveUsed").value(0.0));
        applyLeave(ctx, applyBody("事假", start, end, "再次提交"));
    }

    @Test
    void applyValidatesQuotaAndOwnership() throws Exception {
        Ctx ctx = setup();
        LocalDate start = testMonday();
        // 年假额度 5 天，一次申请 6 天应被拒绝
        mockMvc.perform(post("/api/self-service/leaves")
                        .header("Authorization", "Bearer " + ctx.employeeToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(applyBody("年假", start, start.plusDays(5), "超额度")))
                .andExpect(jsonPath("$.code").value(400));
        long leaveId = applyLeave(ctx, applyBody("年假", start, start, "正常申请"));
        // 主管账号不具备员工自助入口接口
        mockMvc.perform(get("/api/self-service/leaves")
                        .header("Authorization", "Bearer " + ctx.managerToken()))
                .andExpect(status().isForbidden());
        // 经理可通过审批接口看到（管理链上级）；员工不能访问审批接口
        mockMvc.perform(get("/api/approvals/leaves")
                        .header("Authorization", "Bearer " + ctx.employeeToken()))
                .andExpect(status().isForbidden());
        assertThat(leaveId).isPositive();
    }
}
