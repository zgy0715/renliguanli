package com.hrms.dto;

import java.time.LocalDateTime;

/**
 * 账号列表出参：不返回密码字段
 */
public record UserVO(
        Long id,
        String username,
        String displayName,
        String role,
        Long employeeId,
        Integer status,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt) {
}
