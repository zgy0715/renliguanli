package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.domain.payroll.PayrollBatch;
import com.hrms.domain.payroll.PayrollRule;
import com.hrms.dto.PayrollRuleRequest;
import com.hrms.service.PayrollService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/payroll")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','HR')")
public class PayrollController {

    private final PayrollService payrollService;

    @GetMapping("/list")
    public ApiResponse<Map<String, Object>> list(@RequestParam String month) {
        return ApiResponse.ok(payrollService.list(month));
    }

    @GetMapping("/summary")
    public ApiResponse<Map<String, Object>> summary(@RequestParam String month) {
        return ApiResponse.ok(payrollService.summary(month));
    }

    @GetMapping("/dept-cost")
    public ApiResponse<Map<String, Object>> deptCost(@RequestParam String month) {
        return ApiResponse.ok(payrollService.deptCost(month));
    }

    @GetMapping("/payslip")
    public ApiResponse<Map<String, Object>> payslip(@RequestParam Long employeeId,
                                                    @RequestParam String month) {
        return ApiResponse.ok(payrollService.payslip(employeeId, month));
    }

    @PostMapping("/calculate")
    public ApiResponse<Integer> calculate(@RequestParam String month) {
        return ApiResponse.ok(payrollService.calculate(month));
    }

    @GetMapping("/batches")
    public ApiResponse<List<PayrollBatch>> batches(@RequestParam(required = false) String month) {
        return ApiResponse.ok(payrollService.batches(month));
    }

    @PostMapping("/batches/{id}/confirm")
    public ApiResponse<Map<String, Object>> confirmBatch(@PathVariable Long id) {
        return ApiResponse.ok(payrollService.confirmBatch(id));
    }

    @PostMapping("/batches/{id}/pay")
    public ApiResponse<Map<String, Object>> payBatch(@PathVariable Long id) {
        return ApiResponse.ok(payrollService.payBatch(id));
    }

    @GetMapping("/rules")
    public ApiResponse<List<PayrollRule>> rules() {
        return ApiResponse.ok(payrollService.rules());
    }

    @PostMapping("/rules")
    public ApiResponse<PayrollRule> createRule(@Valid @RequestBody PayrollRuleRequest request) {
        return ApiResponse.ok(payrollService.createRule(request));
    }

    /** 兼容旧版：仅无批次的演示记录可用 */
    @PutMapping("/records/{id}/status")
    public ApiResponse<Void> updateStatus(@PathVariable Long id, @RequestParam String status) {
        payrollService.updateStatus(id, status);
        return ApiResponse.ok();
    }
}
