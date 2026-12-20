package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.WebUtil;
import com.hrms.domain.system.User;
import com.hrms.dto.LoginRequest;
import com.hrms.dto.LoginResponse;
import com.hrms.repository.UserRepository;
import com.hrms.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;

    public LoginResponse login(LoginRequest request) {
        String username = request.getUsername() == null ? "" : request.getUsername().trim();
        String ip = WebUtil.clientIp();

        if (loginAttemptService.isBlocked(username, ip)) {
            long minutes = Math.max(1, (loginAttemptService.retryAfterSeconds(username, ip) + 59) / 60);
            auditService.recordAnonymous(username, "认证", "LOGIN",
                    "用户 " + username + " 登录被限流（失败次数过多）", "FAILURE");
            throw new BizException(429, "登录尝试过于频繁，请 " + minutes + " 分钟后再试");
        }

        User user = userRepository.findByUsername(username)
                .orElse(null);
        if (user == null) {
            loginAttemptService.onFailure(username, ip);
            auditService.recordAnonymous(username, "认证", "LOGIN",
                    "用户 " + username + " 登录失败：用户名或密码错误", "FAILURE");
            throw new BizException(401, "用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            auditService.recordAnonymous(username, "认证", "LOGIN",
                    "用户 " + username + " 登录失败：账号已禁用", "FAILURE");
            throw new BizException(403, "账号已被禁用");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            loginAttemptService.onFailure(username, ip);
            auditService.recordAnonymous(username, "认证", "LOGIN",
                    "用户 " + username + " 登录失败：用户名或密码错误", "FAILURE");
            throw new BizException(401, "用户名或密码错误");
        }

        loginAttemptService.onSuccess(username, ip);
        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        int tokenVersion = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
        String token = jwtUtil.generate(user.getId(), user.getUsername(), user.getRole(),
                user.getEmployeeId(), tokenVersion);
        String display = user.getDisplayName() != null && !user.getDisplayName().isBlank()
                ? user.getDisplayName() : username;
        auditService.recordAs(user.getId(), display, "认证", "LOGIN",
                "用户 " + username + " 登录成功", user.getId(), "SUCCESS");
        return new LoginResponse(token, user.getId(), user.getUsername(), user.getDisplayName(),
                user.getRole(), user.getEmployeeId(), jwtUtil.getExpire());
    }
}
