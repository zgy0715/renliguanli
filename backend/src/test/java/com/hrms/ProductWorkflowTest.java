package com.hrms;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.domain.attendance.LeaveRequest;
import com.hrms.domain.payroll.PayrollRecord;
import com.hrms.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms-tests;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=VALUE,TYPE,LEVEL,STATUS",
        "logging.level.com.hrms.config.DataSeeder=warn"
})
@AutoConfigureMockMvc
@Transactional
class ProductWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EmployeeRepository employees;
    @Autowired DepartmentRepository departments;
    @Autowired PayrollRecordRepository payroll;
    @Autowired CandidateRepository candidates;
    @Autowired LeaveRequestRepository leaves;
    @Autowired UserRepository users;

    private String login(String username) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", "123456"))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data").path("token").asText();
    }
    private ResultActions read(String path, String role) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + login(role)));
    }
    private ResultActions update(String path, Object body) throws Exception {
        return mvc.perform(put(path).header("Authorization", "Bearer " + login("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }
    private ResultActions createEmployee(Object body) throws Exception {
        return mvc.perform(post("/api/employees").header("Authorization", "Bearer " + login("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    @Test void wrongPasswordUses401() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"incorrect\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test void rootDepartmentFilterIncludesDescendants() throws Exception {
        Long rootId = departments.findAll().stream().filter(d -> d.getParentId() == null).findFirst().orElseThrow().getId();
        read("/api/employees?deptId=" + rootId + "&size=100", "admin")
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value((int) employees.count()));
    }

    @ParameterizedTest @ValueSource(strings = {"page=0", "page=-1", "size=0", "size=101", "page=not-a-number"})
    void invalidPaginationIs400(String query) throws Exception {
        read("/api/employees?" + query, "admin").andExpect(status().isBadRequest());
    }

    @Test void phoneEditPreservesProbationStatusAndDepartment() throws Exception {
        var employee = employees.findByStatus("PROBATION").get(0);
        Long departmentId = employee.getDepartment().getId();
        update("/api/employees/" + employee.getId(), Map.of("phone", "13800000000"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PROBATION"))
                .andExpect(jsonPath("$.data.department.id").value(departmentId.intValue()));
    }

    @ParameterizedTest @ValueSource(strings = {"", "   "})
    void emptyNameCannotCreateEmployee(String name) throws Exception {
        long count = employees.count();
        createEmployee(Map.of("employeeNo", "QA-empty", "name", name, "hireDate", "2026-07-01"))
                .andExpect(status().isBadRequest());
        assertThat(employees.count()).isEqualTo(count);
    }

    @Test void negativeSalaryAndMissingDepartmentAreRejected() throws Exception {
        Long id = employees.findAll().get(0).getId();
        update("/api/employees/" + id, Map.of("baseSalary", -1)).andExpect(status().isBadRequest());
        update("/api/employees/" + id, Map.of("department", Map.of("id", 999999))).andExpect(status().isBadRequest());
    }

    @Test void duplicateNumberIs409AndCannotOverwriteEmployee() throws Exception {
        var existing = employees.findAll().get(0);
        createEmployee(Map.of("employeeNo", existing.getEmployeeNo(), "name", "重复工号", "hireDate", "2026-07-01"))
                .andExpect(status().isConflict());
    }

    @Test void createIgnoresInjectedIdentity() throws Exception {
        var existing = employees.findAll().get(0);
        String originalName = existing.getName();
        var response = createEmployee(Map.of("id", existing.getId(), "employeeNo", "QA-new", "name", "新员工", "hireDate", "2026-07-01"))
                .andExpect(status().isOk()).andReturn();
        JsonNode created = json.readTree(response.getResponse().getContentAsString()).path("data");
        assertThat(created.path("id").asLong()).isNotEqualTo(existing.getId());
        assertThat(employees.findById(existing.getId()).orElseThrow().getName()).isEqualTo(originalName);
    }

    @Test void managersCannotReadPersonalSalary() throws Exception {
        Long id = employees.findAll().get(0).getId();
        read("/api/employees?size=100", "manager1").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].baseSalary").isEmpty());
        read("/api/employees/" + id, "manager1").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.employee.baseSalary").doesNotExist());
        read("/api/employees/" + id, "hr").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.employee.baseSalary").isNumber());
    }

    @Test void deletionKeepsHistoricalEmployeeRecords() throws Exception {
        Long id = employees.findAll().get(0).getId();
        mvc.perform(delete("/api/employees/" + id).header("Authorization", "Bearer " + login("admin")))
                .andExpect(status().isConflict());
        assertThat(employees.existsById(id)).isTrue();
        assertThat(payroll.existsByEmployeeId(id)).isTrue();
    }

    @Test void employeePayslipAlwaysUsesAuthenticatedEmployee() throws Exception {
        Long self = users.findByUsername("employee1").orElseThrow().getEmployeeId();
        String month = payroll.findByEmployeeIdAndStatusOrderByPayMonthDesc(self, "PAID").get(0).getPayMonth();
        read("/api/self-service/payslips/" + month + "?employeeId=1", "employee1")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.record.employeeId").value(self.intValue()));
        read("/api/payroll/payslip?employeeId=1&month=" + month, "employee1").andExpect(status().isForbidden());
    }

    @ParameterizedTest @ValueSource(strings = {"2026-13", "2026-00", "2026-1", "garbage"})
    void invalidMonthCannotReachPayrollOrAttendance(String month) throws Exception {
        read("/api/payroll/list?month=" + month, "admin").andExpect(status().isBadRequest());
        read("/api/attendance/monthly?month=" + month, "admin").andExpect(status().isBadRequest());
        read("/api/self-service/attendance?month=" + month, "employee1").andExpect(status().isBadRequest());
    }

    @Test void payrollMustConfirmThenPayAndCannotRevert() throws Exception {
        PayrollRecord record = new PayrollRecord();
        record.setPayMonth("2030-01"); record.setEmployeeId(1L); record.setStatus("CALCULATED");
        payroll.saveAndFlush(record);
        String path = "/api/payroll/records/" + record.getId() + "/status?status=";
        update(path + "PAID", Map.of()).andExpect(status().isConflict());
        update(path + "CONFIRMED", Map.of()).andExpect(status().isOk());
        update(path + "PAID", Map.of()).andExpect(status().isOk());
        update(path + "PAID", Map.of()).andExpect(status().isOk());
        update(path + "DRAFT", Map.of()).andExpect(status().isConflict());
        update(path + "CONFIRMED", Map.of()).andExpect(status().isConflict());
        assertThat(record.getPayDate()).isEqualTo(LocalDate.now());
        assertThat(record.getOperatorId()).isEqualTo(users.findByUsername("admin").orElseThrow().getId());
    }

    @ParameterizedTest @CsvSource({"PAID,DRAFT", "CONFIRMED,CALCULATED", "DRAFT,CONFIRMED", "CALCULATED,BOGUS"})
    void payrollRejectsInvalidTransitions(String from, String to) throws Exception {
        PayrollRecord record = new PayrollRecord();
        record.setPayMonth("2030-02"); record.setEmployeeId(1L); record.setStatus(from);
        payroll.saveAndFlush(record);
        update("/api/payroll/records/" + record.getId() + "/status?status=" + to, Map.of()).andExpect(status().isConflict());
        assertThat(record.getStatus()).isEqualTo(from);
    }

    @Test void recruitmentStagesMustAdvanceOneAtATime() throws Exception {
        var candidate = candidates.findByStatusOrderByApplyDateDesc("简历筛选").get(0);
        String path = "/api/recruitment/candidates/" + candidate.getId() + "/status";
        String token = login("hr");
        mvc.perform(put(path).param("status", "入职").header("Authorization", "Bearer " + token)).andExpect(status().isConflict());
        mvc.perform(put(path).param("status", "初试").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mvc.perform(put(path).param("status", "淘汰").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mvc.perform(put(path).param("status", "复试").header("Authorization", "Bearer " + token)).andExpect(status().isConflict());
        mvc.perform(put(path).param("status", "复试").header("Authorization", "Bearer " + login("manager1"))).andExpect(status().isForbidden());
    }

    @Test void blankCertificatePurposeIsRejected() throws Exception {
        mvc.perform(post("/api/self-service/certificates").param("type", "EMPLOYMENT").param("purpose", "   ")
                .header("Authorization", "Bearer " + login("employee1"))).andExpect(status().isBadRequest());
    }

    @Test void annualLeaveOnlyCountsApprovedDaysInCurrentYear() throws Exception {
        Long self = users.findByUsername("employee1").orElseThrow().getEmployeeId();
        leaves.deleteAll(leaves.findByEmployeeIdOrderByCreatedAtDesc(self)); leaves.flush();
        int year = LocalDate.now().getYear();
        addLeave(self, LocalDate.of(year-1, 6, 1), LocalDate.of(year-1, 6, 2), 2., "APPROVED");
        addLeave(self, LocalDate.of(year, 3, 1), LocalDate.of(year, 3, 1), 1., "APPROVED");
        addLeave(self, LocalDate.of(year-1, 12, 31), LocalDate.of(year, 1, 2), 3., "APPROVED");
        addLeave(self, LocalDate.of(year, 4, 1), LocalDate.of(year, 4, 2), 2., "PENDING");
        read("/api/self-service/leave-balance", "employee1").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.annualLeaveUsed").value(3.0));
    }
    @Test void userListDoesNotSerializeOrMutatePasswords() throws Exception {
        String original = users.findByUsername("admin").orElseThrow().getPassword();
        read("/api/system/users", "admin").andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].password").doesNotExist());
        assertThat(users.findByUsername("admin").orElseThrow().getPassword()).isEqualTo(original);
        login("admin");
    }

    @Test void healthIsAvailableWithoutCredentials() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"));
    }

    @Test void payslipSupportsEmployeeWithoutOptionalProfileFields() throws Exception {
        var response = createEmployee(Map.of("employeeNo", "QA-slip", "name", "工资条测试", "hireDate", "2026-07-01"))
                .andExpect(status().isOk()).andReturn();
        long employeeId = json.readTree(response.getResponse().getContentAsString()).path("data").path("id").asLong();
        PayrollRecord record = new PayrollRecord();
        record.setPayMonth("2030-03"); record.setEmployeeId(employeeId); record.setStatus("CALCULATED");
        payroll.saveAndFlush(record);
        read("/api/payroll/payslip?employeeId=" + employeeId + "&month=2030-03", "hr").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.employee.name").value("工资条测试"));
    }

    @Test void payrollEligibilityUsesTheSelectedMonthInsteadOfCurrentEmploymentStatus() throws Exception {
        var future = new com.hrms.domain.employee.Employee();
        future.setEmployeeNo("QA-future"); future.setName("未来入职"); future.setHireDate(LocalDate.of(2031, 1, 1));
        employees.saveAndFlush(future);
        var former = new com.hrms.domain.employee.Employee();
        former.setEmployeeNo("QA-former"); former.setName("当月离职"); former.setStatus("LEFT");
        former.setHireDate(LocalDate.of(2029, 1, 1)); former.setLeaveDate(LocalDate.of(2030, 4, 15));
        employees.saveAndFlush(former);
        mvc.perform(post("/api/payroll/calculate").param("month", "2030-04")
                .header("Authorization", "Bearer " + login("hr"))).andExpect(status().isOk());
        assertThat(payroll.findByEmployeeIdAndPayMonth(future.getId(), "2030-04")).isEmpty();
        assertThat(payroll.findByEmployeeIdAndPayMonth(former.getId(), "2030-04")).isPresent();
    }

    @Test void unapprovedPayrollIsHiddenFromEmployeeAndAssistant() throws Exception {
        Long self = users.findByUsername("employee1").orElseThrow().getEmployeeId();
        String unpublishedMonth = payroll.findByEmployeeIdOrderByPayMonthDesc(self).get(0).getPayMonth();
        read("/api/self-service/payslips/" + unpublishedMonth, "employee1").andExpect(status().isNotFound());
        var list = read("/api/self-service/payslips", "employee1").andExpect(status().isOk()).andReturn();
        for (JsonNode row : json.readTree(list.getResponse().getContentAsString()).path("data")) {
            assertThat(row.path("status").asText()).isEqualTo("PAID");
        }
        var result = mvc.perform(post("/api/assistant/ask").header("Authorization", "Bearer " + login("employee1"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"我的工资\"}"))
                .andExpect(status().isOk()).andReturn();
        String reply = json.readTree(result.getResponse().getContentAsString()).path("data").path("reply").asText();
        assertThat(reply).doesNotContain(unpublishedMonth);
        assertThat(reply).contains(payroll.findByEmployeeIdAndStatusOrderByPayMonthDesc(self, "PAID").get(0).getPayMonth());
    }

    @Test void everySeededAndCalculatedPayslipReconciles() throws Exception {
        assertReconciles(payroll.findAll());
        mvc.perform(post("/api/payroll/calculate").param("month", "2030-05")
                .header("Authorization", "Bearer " + login("hr"))).andExpect(status().isOk());
        assertReconciles(payroll.findByPayMonth("2030-05"));
    }

    private void assertReconciles(java.util.List<PayrollRecord> records) {
        assertThat(records).isNotEmpty();
        for (PayrollRecord r : records) {
            var gross = r.getBaseSalary().add(r.getPositionSalary()).add(r.getPerformanceSalary())
                    .add(r.getAllowance()).add(r.getOvertimePay()).add(r.getBonus());
            var deductions = r.getSocialPension().add(r.getSocialMedical()).add(r.getSocialUnemployment())
                    .add(r.getHousingFund()).add(r.getTax()).add(r.getDeduction());
            assertThat(gross).as("gross of record %s", r.getId()).isEqualByComparingTo(r.getGrossAmount());
            assertThat(deductions).as("deductions of record %s", r.getId()).isEqualByComparingTo(r.getDeductionTotal());
            assertThat(gross.subtract(deductions)).as("net of record %s", r.getId()).isEqualByComparingTo(r.getNetAmount());
        }
    }

    private void addLeave(Long employeeId, LocalDate start, LocalDate end, double days, String status) {
        LeaveRequest leave = new LeaveRequest(); leave.setEmployeeId(employeeId); leave.setType("年假");
        leave.setStartTime(start.atTime(9, 0)); leave.setEndTime(end.atTime(18, 0)); leave.setDays(days); leave.setStatus(status);
        leaves.saveAndFlush(leave);
    }
}
