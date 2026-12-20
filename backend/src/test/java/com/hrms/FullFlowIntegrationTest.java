package com.hrms;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.domain.employee.Employee;
import com.hrms.domain.org.Department;
import com.hrms.domain.org.Position;
import com.hrms.domain.payroll.PayrollRecord;
import com.hrms.domain.performance.PerformanceRecord;
import com.hrms.domain.system.User;
import com.hrms.repository.CandidateRepository;
import com.hrms.repository.DepartmentRepository;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.JobRequisitionRepository;
import com.hrms.repository.PayrollRecordRepository;
import com.hrms.repository.PerformanceRecordRepository;
import com.hrms.repository.PositionRepository;
import com.hrms.repository.RecruitmentStageRepository;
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

import java.math.BigDecimal;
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
class FullFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired UserRepository userRepository;
    @Autowired DepartmentRepository departmentRepository;
    @Autowired PositionRepository positionRepository;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollRecordRepository payrollRecordRepository;
    @Autowired PerformanceRecordRepository performanceRepository;
    @Autowired JobRequisitionRepository jobRepository;
    @Autowired CandidateRepository candidateRepository;
    @Autowired RecruitmentStageRepository stageRepository;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private User createUser(String username, String password, String role, Long employeeId) {
        User u = new User();
        u.setUsername(username);
        u.setPassword(passwordEncoder.encode(password));
        u.setDisplayName(username);
        u.setRole(role);
        u.setEmployeeId(employeeId);
        u.setStatus(1);
        u.setTokenVersion(0);
        u.setCreatedAt(LocalDateTime.now());
        u.setUpdatedAt(LocalDateTime.now());
        return userRepository.save(u);
    }

    private JsonNode login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String token(String username, String password) throws Exception {
        JsonNode root = login(username, password);
        assertThat(root.path("code").asInt()).isEqualTo(0);
        return root.path("data").path("token").asText();
    }

    private Department dept(String name) {
        Department d = new Department();
        d.setName(name + "-" + UUID.randomUUID().toString().substring(0, 4));
        d.setCode("T");
        d.setSort(99);
        d.setStatus(1);
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        return departmentRepository.save(d);
    }

    private Position position(String name, Long deptId) {
        Position p = new Position();
        p.setName(name);
        p.setCode("P");
        p.setDeptId(deptId);
        p.setLevel("P3");
        p.setCategory("技术");
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(LocalDateTime.now());
        return positionRepository.save(p);
    }

    private Employee employee(String no, String name, Department d, Position p) {
        Employee e = new Employee();
        e.setEmployeeNo(no);
        e.setName(name);
        e.setDepartment(d);
        e.setPosition(p);
        e.setStatus("ACTIVE");
        e.setHireDate(LocalDate.now().minusYears(2));
        e.setBaseSalary(new BigDecimal("12000"));
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        return employeeRepository.save(e);
    }

    private long onboard(String adminToken, String body) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/employees/onboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("employee").path("id").asLong();
    }

    @Test
    void payrollBatchRuleMakerCheckerAndReconciliation() throws Exception {
        createUser("hr_" + suffix, "pass123", "HR", null);
        createUser("admin_" + suffix, "pass123", "ADMIN", null);
        String hrToken = token("hr_" + suffix, "pass123");
        String adminToken = token("admin_" + suffix, "pass123");

        // 入离职折算样本：月中入职员工
        Department d = dept("薪酬测试部");
        Position p = position("工程师", d.getId());
        Employee mid = new Employee();
        mid.setEmployeeNo("PAY-" + suffix);
        mid.setName("月中入职员工");
        mid.setDepartment(d);
        mid.setPosition(p);
        mid.setStatus("PROBATION");
        mid.setHireDate(LocalDate.of(2031, 1, 16));
        mid.setBaseSalary(new BigDecimal("10000"));
        mid.setCreatedAt(LocalDateTime.now());
        mid.setUpdatedAt(LocalDateTime.now());
        employeeRepository.save(mid);

        String month = "2031-01";
        mockMvc.perform(post("/api/payroll/calculate").param("month", month)
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(0));

        MvcResult sumRes = mockMvc.perform(get("/api/payroll/summary").param("month", month)
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.batch.status").value("CALCULATED"))
                .andExpect(jsonPath("$.data.batch.ruleVersion").value("2026.1"))
                .andReturn();
        JsonNode sumRoot = objectMapper.readTree(sumRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        long batchId = sumRoot.path("data").path("batch").path("id").asLong();

        // 逐条对账 + 月中入职折算
        PayrollRecord midRecord = payrollRecordRepository.findByEmployeeIdAndPayMonth(mid.getId(), month).orElseThrow();
        assertThat(midRecord.getBaseSalary()).isLessThan(new BigDecimal("10000"));
        assertThat(midRecord.getGrossAmount()).isEqualByComparingTo(
                midRecord.getBaseSalary().add(midRecord.getPositionSalary()).add(midRecord.getPerformanceSalary())
                        .add(midRecord.getAllowance()).add(midRecord.getOvertimePay()).add(midRecord.getBonus()));
        assertThat(midRecord.getDeductionTotal()).isEqualByComparingTo(
                midRecord.getSocialPension().add(midRecord.getSocialMedical()).add(midRecord.getSocialUnemployment())
                        .add(midRecord.getHousingFund()).add(midRecord.getTax()).add(midRecord.getDeduction()));
        assertThat(midRecord.getNetAmount()).isEqualByComparingTo(
                midRecord.getGrossAmount().subtract(midRecord.getDeductionTotal()));
        assertThat(midRecord.getRuleVersion()).isEqualTo("2026.1");
        assertThat(midRecord.getCalcDetail()).contains("paidDays");

        // 核算人不能自己确认
        mockMvc.perform(post("/api/payroll/batches/" + batchId + "/confirm")
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(403));
        // 其他管理员复核确认
        mockMvc.perform(post("/api/payroll/batches/" + batchId + "/confirm")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));
        // 已确认不可重算
        mockMvc.perform(post("/api/payroll/calculate").param("month", month)
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(400));
        // 确认后发放
        mockMvc.perform(post("/api/payroll/batches/" + batchId + "/pay")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PAID"));
        assertThat(payrollRecordRepository.findByPayMonth(month))
                .allMatch(r -> "PAID".equals(r.getStatus()) && r.getPayDate() != null);
        // 批次记录不可走旧单条接口
        PayrollRecord one = payrollRecordRepository.findByEmployeeIdAndPayMonth(mid.getId(), month).orElseThrow();
        mockMvc.perform(put("/api/payroll/records/" + one.getId() + "/status").param("status", "CONFIRMED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.code").value(400));

        // 规则列表与新增版本
        mockMvc.perform(get("/api/payroll/rules").header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].version").value("2026.1"));
    }

    @Test
    void lifecycleOnboardRegularTransferCycleAndLeaveDisablesAccount() throws Exception {
        createUser("admin_" + suffix, "pass123", "ADMIN", null);
        String adminToken = token("admin_" + suffix, "pass123");
        Department d1 = dept("入职部门");
        Department d2 = dept("调入部门");
        Position p1 = position("专员", d1.getId());
        Position p2 = position("主管", d2.getId());
        String empUser = "newemp_" + suffix;
        long managerId = onboard(adminToken,
                "{\"employeeNo\":\"MGR-" + suffix + "\",\"name\":\"入职主管\",\"departmentId\":" + d1.getId()
                        + ",\"positionId\":" + p1.getId() + ",\"hireDate\":\"2024-01-01\",\"baseSalary\":15000}");
        long empId = onboard(adminToken,
                "{\"employeeNo\":\"NEW-" + suffix + "\",\"name\":\"新员工\",\"departmentId\":" + d1.getId()
                        + ",\"positionId\":" + p1.getId() + ",\"managerId\":" + managerId
                        + ",\"hireDate\":\"2026-01-01\",\"baseSalary\":8000,\"username\":\"" + empUser + "\",\"password\":\"pass123\"}");

        // 入职创建的账号可登录（试用期）
        String empToken = token(empUser, "pass123");
        mockMvc.perform(get("/api/self-service/profile").header("Authorization", "Bearer " + empToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PROBATION"));

        // 转正
        mockMvc.perform(post("/api/employees/" + empId + "/lifecycle")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"REGULAR\",\"effectiveDate\":\"" + LocalDate.now() + "\",\"reason\":\"试用期考核通过\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.employee.status").value("ACTIVE"));

        // 组织成环校验：把主管的上级设为他的下属
        mockMvc.perform(post("/api/employees/" + managerId + "/lifecycle")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TRANSFER\",\"targetManagerId\":" + empId + ",\"reason\":\"成环测试\"}"))
                .andExpect(jsonPath("$.code").value(400));

        // 调岗到另一部门岗位
        mockMvc.perform(post("/api/employees/" + empId + "/lifecycle")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TRANSFER\",\"toDeptId\":" + d2.getId() + ",\"toPositionId\":" + p2.getId()
                                + ",\"effectiveDate\":\"" + LocalDate.now() + "\",\"reason\":\"组织调整\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.employee.department.id").value(d2.getId()));

        // 离职：停用账号、旧 token 立即失效、合同终止
        mockMvc.perform(post("/api/employees/" + empId + "/lifecycle")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"LEAVE\",\"effectiveDate\":\"" + LocalDate.now() + "\",\"reason\":\"个人原因\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.employee.status").value("LEFT"));
        mockMvc.perform(get("/api/self-service/profile").header("Authorization", "Bearer " + empToken))
                .andExpect(status().isUnauthorized());
        assertThat(login(empUser, "pass123").path("code").asInt()).isEqualTo(403);
        assertThat(employeeRepository.findById(empId).orElseThrow().getLeaveDate()).isNotNull();
        assertThat(userRepository.findByEmployeeId(empId)).allMatch(u -> u.getStatus() == 0);
    }

    @Test
    void certificateApprovalDownloadAndAccessControl() throws Exception {
        createUser("hr_" + suffix, "pass123", "HR", null);
        String hrToken = token("hr_" + suffix, "pass123");
        Department d = dept("证明部门");
        Position p = position("专员", d.getId());
        Employee e = employee("CERT-" + suffix, "证明员工", d, p);
        Employee other = employee("CERT2-" + suffix, "其他员工", d, p);
        String user1 = "cert_" + suffix;
        String user2 = "cert2_" + suffix;
        createUser(user1, "pass123", "EMPLOYEE", e.getId());
        createUser(user2, "pass123", "EMPLOYEE", other.getId());
        String t1 = token(user1, "pass123");
        String t2 = token(user2, "pass123");

        MvcResult applied = mockMvc.perform(post("/api/self-service/certificates")
                        .header("Authorization", "Bearer " + t1)
                        .param("type", "EMPLOYMENT").param("purpose", "购房贷款"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long certId = objectMapper.readTree(applied.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();

        // 未开具不可下载
        mockMvc.perform(get("/api/self-service/certificates/" + certId + "/download")
                        .header("Authorization", "Bearer " + t1))
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(get("/api/approvals/certificates").param("status", "PENDING")
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.id == " + certId + ")]").isNotEmpty());

        mockMvc.perform(post("/api/approvals/certificates/" + certId + "/approve")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"同意\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.certificateNo").isNotEmpty())
                .andExpect(jsonPath("$.data.validUntil").isNotEmpty());

        // 重复审批被拦截
        mockMvc.perform(post("/api/approvals/certificates/" + certId + "/approve")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value(400));

        // 本人可下载，内容为 HTML 且包含证明信息
        MvcResult dl = mockMvc.perform(get("/api/self-service/certificates/" + certId + "/download")
                        .header("Authorization", "Bearer " + t1))
                .andExpect(status().isOk()).andReturn();
        String html = new String(dl.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(html).contains("在职证明").contains("证明员工").contains("购房贷款");
        // 其他员工越权下载被拒绝
        mockMvc.perform(get("/api/self-service/certificates/" + certId + "/download")
                        .header("Authorization", "Bearer " + t2))
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void recruitmentConvertIsUniqueAndUpdatesJobFilled() throws Exception {
        createUser("hr_" + suffix, "pass123", "HR", null);
        String hrToken = token("hr_" + suffix, "pass123");
        Department d = dept("招聘部门");
        Position p = position("开发工程师", d.getId());
        com.hrms.domain.recruitment.JobRequisition job = new com.hrms.domain.recruitment.JobRequisition();
        job.setTitle("招聘岗位-" + suffix);
        job.setDeptId(d.getId());
        job.setHeadcount(1);
        job.setFilled(0);
        job.setStatus("OPEN");
        job.setPriority("高");
        job.setCreatedAt(LocalDateTime.now());
        job = jobRepository.save(job);

        MvcResult created = mockMvc.perform(post("/api/recruitment/candidates")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"候选人甲\",\"position\":\"" + job.getTitle() + "\",\"jobId\":" + job.getId()
                                + ",\"channel\":\"内推\",\"education\":\"本科\",\"status\":\"Offer\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long candId = objectMapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();

        // 禁止直接把候选人状态推进为入职
        mockMvc.perform(put("/api/recruitment/candidates/" + candId + "/status").param("status", "入职")
                        .header("Authorization", "Bearer " + hrToken))
                .andExpect(jsonPath("$.code").value(400));

        String body = "{\"employeeNo\":\"REC-" + suffix + "\",\"departmentId\":" + d.getId()
                + ",\"positionId\":" + p.getId() + ",\"level\":\"P3\",\"baseSalary\":9000,\"hireDate\":\""
                + LocalDate.now() + "\"}";
        MvcResult converted = mockMvc.perform(post("/api/recruitment/candidates/" + candId + "/convert")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.candidate.status").value("入职"))
                .andExpect(jsonPath("$.data.job.filled").value(1))
                .andExpect(jsonPath("$.data.job.status").value("FILLED"))
                .andReturn();
        long empId = objectMapper.readTree(converted.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("employee").path("id").asLong();
        assertThat(employeeRepository.findById(empId).orElseThrow().getSourceCandidateId()).isEqualTo(candId);
        assertThat(jobRepository.findById(job.getId()).orElseThrow().getFilled()).isEqualTo(1);

        // 同一候选人不能重复转员工
        mockMvc.perform(post("/api/recruitment/candidates/" + candId + "/convert")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNo\":\"REC2-" + suffix + "\",\"departmentId\":" + d.getId()
                                + ",\"positionId\":" + p.getId() + "}"))
                .andExpect(jsonPath("$.code").value(400));
        // 阶段流转记录保留
        assertThat(stageRepository.findByCandidateIdOrderByCreatedAtAscIdAsc(candId)).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void managerDataScopeLimitsEmployeeAndPerformanceQueries() throws Exception {
        Department d = dept("范围部门");
        Position p = position("专员", d.getId());
        Employee mgrEmp = employee("MGR-" + suffix, "主管", d, p);
        Employee sub = employee("SUB-" + suffix, "下属", d, p);
        sub.setManagerId(mgrEmp.getId());
        employeeRepository.save(sub);
        Employee outsider = employee("OUT-" + suffix, "范围外员工", d, p);
        createUser("mgr_" + suffix, "pass123", "MANAGER", mgrEmp.getId());
        String mgrToken = token("mgr_" + suffix, "pass123");

        PerformanceRecord r1 = new PerformanceRecord();
        r1.setEmployeeId(sub.getId());
        r1.setPeriod("2031-Q1");
        r1.setScore(90.0);
        r1.setRating("A");
        r1.setStatus("APPROVED");
        performanceRepository.save(r1);
        PerformanceRecord r2 = new PerformanceRecord();
        r2.setEmployeeId(outsider.getId());
        r2.setPeriod("2031-Q1");
        r2.setScore(88.0);
        r2.setRating("A");
        r2.setStatus("APPROVED");
        performanceRepository.save(r2);

        // 员工列表只出现本人与下属，不出现范围外员工
        MvcResult res = mockMvc.perform(get("/api/employees").param("keyword", "-" + suffix)
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(jsonPath("$.code").value(0)).andReturn();
        String body = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("SUB-" + suffix).contains("MGR-" + suffix).doesNotContain("OUT-" + suffix);

        // 详情越权被拒绝
        mockMvc.perform(get("/api/employees/" + outsider.getId())
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(jsonPath("$.code").value(403));

        // 绩效列表只包含管理链范围
        MvcResult perfRes = mockMvc.perform(get("/api/performance/list").param("period", "2031-Q1")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(jsonPath("$.code").value(0)).andReturn();
        String perfBody = perfRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(perfBody).contains("下属").doesNotContain("范围外员工");
    }

    @Test
    void payslipDetailOnlyReturnsOwnCompleteBreakdown() throws Exception {
        Department d = dept("工资条部门");
        Position p = position("工资条岗位", d.getId());
        Employee me = employee("PS-" + suffix + "-1", "本人", d, p);
        Employee other = employee("PS-" + suffix + "-2", "他人", d, p);
        createUser("self_" + suffix, "pass123", "EMPLOYEE", me.getId());
        String selfToken = token("self_" + suffix, "pass123");
        String month = "2031-08";

        PayrollRecord others = new PayrollRecord();
        others.setEmployeeId(other.getId());
        others.setPayMonth(month);
        others.setGrossAmount(new BigDecimal("20000"));
        others.setNetAmount(new BigDecimal("16000"));
        others.setStatus("PAID");
        others.setCreatedAt(LocalDateTime.now());
        payrollRecordRepository.save(others);

        // 只看得到自己的月份，构造他人记录不应被该接口返回
        mockMvc.perform(get("/api/self-service/payslips/" + month)
                        .header("Authorization", "Bearer " + selfToken))
                .andExpect(jsonPath("$.code").value(400));

        PayrollRecord mine = new PayrollRecord();
        mine.setEmployeeId(me.getId());
        mine.setPayMonth(month);
        mine.setBaseSalary(new BigDecimal("12000"));
        mine.setPositionSalary(new BigDecimal("2000"));
        mine.setSocialPension(new BigDecimal("960"));
        mine.setHousingFund(new BigDecimal("1440"));
        mine.setTax(new BigDecimal("300"));
        mine.setGrossAmount(new BigDecimal("14000"));
        mine.setDeductionTotal(new BigDecimal("2700"));
        mine.setNetAmount(new BigDecimal("11300"));
        mine.setRuleVersion("2026.1");
        mine.setStatus("PAID");
        mine.setCreatedAt(LocalDateTime.now());
        payrollRecordRepository.save(mine);

        mockMvc.perform(get("/api/self-service/payslips/" + month)
                        .header("Authorization", "Bearer " + selfToken))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.month").value(month))
                .andExpect(jsonPath("$.data.baseSalary").value(12000))
                .andExpect(jsonPath("$.data.gross").value(14000))
                .andExpect(jsonPath("$.data.deductionTotal").value(2700))
                .andExpect(jsonPath("$.data.net").value(11300))
                .andExpect(jsonPath("$.data.ruleVersion").value("2026.1"));

        // 非 EMPLOYEE 角色不能访问员工自助接口
        createUser("hrps_" + suffix, "pass123", "HR", null);
        mockMvc.perform(get("/api/self-service/payslips/" + month)
                        .header("Authorization", "Bearer " + token("hrps_" + suffix, "pass123")))
                .andExpect(status().isForbidden());
    }
}
