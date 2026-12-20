package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.common.PageResult;
import com.hrms.domain.employee.Employee;
import com.hrms.dto.EmployeeVO;
import com.hrms.dto.LifecycleRequest;
import com.hrms.dto.OnboardRequest;
import com.hrms.service.EmployeeLifecycleService;
import com.hrms.service.EmployeeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;
    private final EmployeeLifecycleService lifecycleService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
    public ApiResponse<PageResult<EmployeeVO>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String education,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(employeeService.search(keyword, deptId, status, level, education, gender, tag, page, size));
    }

    @GetMapping("/tags")
    @PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
    public ApiResponse<List<String>> tags() {
        return ApiResponse.ok(employeeService.allTags());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(employeeService.detail(id));
    }

    /** 入职办理：创建档案 + 合同 + 入职异动记录，可选同时创建员工账号 */
    @PostMapping("/onboard")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Map<String, Object>> onboard(@Valid @RequestBody OnboardRequest request) {
        return ApiResponse.ok(lifecycleService.onboard(request));
    }

    /** 员工业务动作：转正 / 调岗 / 晋升 / 调薪 / 离职 */
    @PostMapping("/{id}/lifecycle")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Map<String, Object>> lifecycle(@PathVariable Long id,
                                                      @Valid @RequestBody LifecycleRequest request) {
        return ApiResponse.ok(lifecycleService.lifecycle(id, request));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Employee> create(@RequestBody Employee employee) {
        return ApiResponse.ok(employeeService.create(employee));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Employee> update(@PathVariable Long id, @RequestBody Employee employee) {
        return ApiResponse.ok(employeeService.update(id, employee));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        employeeService.delete(id);
        return ApiResponse.ok();
    }
}
