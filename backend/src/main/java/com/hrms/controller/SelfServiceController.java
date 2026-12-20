package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.attendance.AttendanceRecord;
import com.hrms.domain.employee.Employee;
import com.hrms.dto.LeaveApplyRequest;
import com.hrms.domain.hr.Certificate;
import com.hrms.domain.payroll.PayrollRecord;
import com.hrms.domain.performance.PerformanceRecord;
import com.hrms.repository.*;
import com.hrms.service.CertificateService;
import com.hrms.service.LeaveBalanceService;
import com.hrms.service.LeaveService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 员工自助服务
 */
@RestController
@RequestMapping("/api/self-service")
@RequiredArgsConstructor
@PreAuthorize("hasRole('EMPLOYEE')")
public class SelfServiceController {

    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final PayrollRecordRepository payrollRepository;
    private final PerformanceRecordRepository performanceRepository;
    private final LeaveBalanceService leaveBalanceService;
    private final LeaveService leaveService;
    private final CertificateService certificateService;

    /** 我的档案 */
    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> profile() {
        Employee e = currentEmployee();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("employeeNo", e.getEmployeeNo());
        m.put("name", e.getName());
        m.put("gender", e.getGender());
        m.put("birthDate", e.getBirthDate());
        m.put("phone", e.getPhone());
        m.put("email", e.getEmail());
        m.put("department", e.getDepartment() != null ? e.getDepartment().getName() : "-");
        m.put("position", e.getPosition() != null ? e.getPosition().getName() : "-");
        m.put("level", e.getLevel());
        m.put("hireDate", e.getHireDate());
        m.put("regularDate", e.getRegularDate());
        m.put("education", e.getEducation());
        m.put("school", e.getSchool());
        m.put("major", e.getMajor());
        m.put("status", e.getStatus());
        m.put("tags", e.getTags());
        m.put("gridCell", e.getGridCell());
        return ApiResponse.ok(m);
    }

    /** 假期余额（按自然年度统计已批准记录） */
    @GetMapping("/leave-balance")
    public ApiResponse<Map<String, Object>> leaveBalance() {
        return ApiResponse.ok(leaveBalanceService.balance(currentEmployee()));
    }

    /** 我的请假申请 */
    @GetMapping("/leaves")
    public ApiResponse<List<Map<String, Object>>> myLeaves() {
        return ApiResponse.ok(leaveService.myLeaves(currentEmployee().getId()));
    }

    /** 提交请假申请 */
    @PostMapping("/leaves")
    public ApiResponse<Map<String, Object>> applyLeave(@Valid @RequestBody LeaveApplyRequest request) {
        return ApiResponse.ok(leaveService.apply(currentEmployee().getId(), request));
    }

    /** 撤回待审批申请 */
    @PostMapping("/leaves/{id}/cancel")
    public ApiResponse<Void> cancelLeave(@PathVariable Long id) {
        leaveService.cancel(currentEmployee().getId(), id);
        return ApiResponse.ok();
    }

    /** 我的工资条 */
    @GetMapping("/payslips")
    public ApiResponse<List<Map<String, Object>>> payslips() {
        Employee e = currentEmployee();
        // 一次查询该员工全部工资条（此前 findAll()+逐月查存在 N+1 且物化全公司薪资）
        List<Map<String, Object>> list = new ArrayList<>();
        for (PayrollRecord r : payrollRepository.findByEmployeeIdOrderByPayMonthDesc(e.getId())) {
            // 仅 HR 标记为已发放的工资条才对员工可见，草稿/核算中金额不得提前透露
            if (!"PAID".equals(r.getStatus())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("month", r.getPayMonth());
            m.put("gross", r.getGrossAmount());
            m.put("net", r.getNetAmount());
            m.put("status", r.getStatus());
            m.put("payDate", r.getPayDate());
            list.add(m);
        }
        return ApiResponse.ok(list);
    }

    /** 本人月度工资条明细：完整应发/扣减构成、规则版本与核算快照 */
    @GetMapping("/payslips/{month}")
    public ApiResponse<Map<String, Object>> payslipDetail(@PathVariable String month) {
        Employee e = currentEmployee();
        PayrollRecord r = payrollRepository.findByEmployeeIdAndPayMonth(e.getId(), month)
                .orElseThrow(() -> new BizException("未找到 " + month + " 的工资条"));
        if (!"PAID".equals(r.getStatus())) {
            throw new BizException(404, "该月工资条尚未发布");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("month", r.getPayMonth());
        m.put("status", r.getStatus());
        m.put("payDate", r.getPayDate());
        m.put("ruleVersion", r.getRuleVersion());
        // 应发项
        m.put("baseSalary", r.getBaseSalary());
        m.put("positionSalary", r.getPositionSalary());
        m.put("performanceSalary", r.getPerformanceSalary());
        m.put("allowance", r.getAllowance());
        m.put("overtimePay", r.getOvertimePay());
        m.put("bonus", r.getBonus());
        m.put("gross", r.getGrossAmount());
        // 扣减项
        m.put("socialPension", r.getSocialPension());
        m.put("socialMedical", r.getSocialMedical());
        m.put("socialUnemployment", r.getSocialUnemployment());
        m.put("housingFund", r.getHousingFund());
        m.put("tax", r.getTax());
        m.put("deduction", r.getDeduction());
        m.put("deductionTotal", r.getDeductionTotal());
        m.put("net", r.getNetAmount());
        m.put("calcDetail", r.getCalcDetail());
        return ApiResponse.ok(m);
    }

    /** 我的证明 */
    @GetMapping("/certificates")
    public ApiResponse<List<Certificate>> certificates() {
        return ApiResponse.ok(certificateService.myCertificates(currentEmployee().getId()));
    }

    @PostMapping("/certificates")
    public ApiResponse<Certificate> applyCertificate(@RequestParam String type, @RequestParam String purpose) {
        return ApiResponse.ok(certificateService.apply(currentEmployee().getId(), type, purpose));
    }

    /** 下载本人已开具且仍在有效期内的证明文件 */
    @GetMapping("/certificates/{id}/download")
    public ResponseEntity<byte[]> downloadCertificate(@PathVariable Long id) {
        CertificateService.CertificateFile file = certificateService.downloadMy(currentEmployee().getId(), id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body(file.content());
    }

    /** 我的出勤 */
    @GetMapping("/attendance")
    public ApiResponse<List<AttendanceRecord>> myAttendance(@RequestParam(required = false) String month) {
        Employee e = currentEmployee();
        YearMonth ym = (month == null || month.isBlank()) ? YearMonth.now() : YearMonth.parse(month);
        return ApiResponse.ok(attendanceRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(
                e.getId(), ym.atDay(1), ym.atEndOfMonth()));
    }

    /** 我的绩效 */
    @GetMapping("/performance")
    public ApiResponse<List<PerformanceRecord>> myPerformance() {
        Employee e = currentEmployee();
        return ApiResponse.ok(performanceRepository.findByEmployeeIdOrderByPeriodDesc(e.getId()));
    }

    private Employee currentEmployee() {
        Long employeeId = SecurityUtil.currentUser().employeeId();
        if (employeeId == null) {
            throw new BizException(403, "当前账号未绑定员工档案");
        }
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new BizException("员工档案不存在"));
    }
}
