package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.common.PageResult;
import com.hrms.domain.system.DictItem;
import com.hrms.domain.system.OperationLog;
import com.hrms.dto.CreateUserRequest;
import com.hrms.dto.ResetPasswordRequest;
import com.hrms.dto.UserVO;
import com.hrms.repository.DictItemRepository;
import com.hrms.service.AuditService;
import com.hrms.service.UserAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class SystemController {

    private final UserAdminService userAdminService;
    private final AuditService auditService;
    private final DictItemRepository dictRepository;

    @GetMapping("/users")
    public ApiResponse<List<UserVO>> users() {
        return ApiResponse.ok(userAdminService.list());
    }

    @PostMapping("/users")
    public ApiResponse<UserVO> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.ok(userAdminService.create(request));
    }

    /** 启用 / 禁用账号；禁用后旧令牌立即失效 */
    @PutMapping("/users/{id}/status")
    public ApiResponse<UserVO> updateUserStatus(@PathVariable Long id, @RequestParam Integer status) {
        return ApiResponse.ok(userAdminService.updateStatus(id, status));
    }

    @PutMapping("/users/{id}/role")
    public ApiResponse<UserVO> updateUserRole(@PathVariable Long id, @RequestParam String role) {
        return ApiResponse.ok(userAdminService.updateRole(id, role));
    }

    @PostMapping("/users/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody ResetPasswordRequest request) {
        userAdminService.resetPassword(id, request);
        return ApiResponse.ok();
    }

    /** 真实操作审计分页查询（模块 / 操作 / 结果 / 关键字） */
    @GetMapping("/logs")
    public ApiResponse<PageResult<OperationLog>> logs(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String result,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditService.search(module, action, keyword, result, page, size));
    }

    @GetMapping("/dicts")
    public ApiResponse<List<DictItem>> dicts(@RequestParam(required = false) String type) {
        if (type == null || type.isBlank()) {
            return ApiResponse.ok(dictRepository.findAll(Sort.by(Sort.Direction.ASC, "type", "sort")));
        }
        return ApiResponse.ok(dictRepository.findByTypeOrderBySortAsc(type));
    }
}
