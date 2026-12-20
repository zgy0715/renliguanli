package com.hrms.service;

import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.system.User;
import com.hrms.dto.CreateUserRequest;
import com.hrms.dto.ResetPasswordRequest;
import com.hrms.dto.UserVO;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.UserRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 管理员账号生命周期：创建、启停、角色变更、重置密码。
 * 任一凭据/权限变化都会自增 tokenVersion，使已签发 JWT 立即失效。
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private static final Set<String> ROLES = Set.of("ADMIN", "HR", "MANAGER", "EMPLOYEE");

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<UserVO> list() {
        return userRepository.findAll().stream()
                .sorted((a, b) -> Long.compare(a.getId(), b.getId()))
                .map(this::toVO)
                .collect(Collectors.toList());
    }

    @Transactional
    public UserVO create(CreateUserRequest request) {
        String username = request.getUsername().trim();
        if (userRepository.existsByUsername(username)) {
            throw new BizException("用户名已存在：" + username);
        }
        String role = normalizeRole(request.getRole());
        Long employeeId = request.getEmployeeId();
        if (("EMPLOYEE".equals(role) || "MANAGER".equals(role)) && employeeId == null) {
            throw new BizException("员工/主管账号必须绑定员工档案");
        }
        if (employeeId != null) {
            if (!employeeRepository.existsById(employeeId)) {
                throw new BizException("绑定的员工档案不存在");
            }
            if (!userRepository.findByEmployeeId(employeeId).isEmpty()) {
                throw new BizException("该员工档案已绑定其他账号");
            }
        }
        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setDisplayName(request.getDisplayName().trim());
        user.setRole(role);
        user.setEmployeeId(employeeId);
        user.setStatus(1);
        user.setTokenVersion(0);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        user = userRepository.save(user);
        auditService.record("系统管理", "CREATE",
                "新建账号：" + username + "（角色 " + role + "）", user.getId(), "SUCCESS");
        return toVO(user);
    }

    @Transactional
    public UserVO updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException("账号状态只能为 1（启用）或 0（禁用）");
        }
        User user = requireUser(id);
        LoginUser current = SecurityUtil.currentUser();
        if (status == 0 && id.equals(current.id())) {
            throw new BizException("不能停用当前登录账号");
        }
        if (status == 0 && isLastActiveAdmin(user)) {
            throw new BizException("系统至少保留一个启用中的管理员账号");
        }
        user.setStatus(status);
        user.setTokenVersion(nextVersion(user));
        user.setUpdatedAt(LocalDateTime.now());
        userRepository.save(user);
        auditService.record("系统管理", "UPDATE",
                (status == 1 ? "启用账号：" : "停用账号：") + user.getUsername(), user.getId(), "SUCCESS");
        return toVO(user);
    }

    @Transactional
    public UserVO updateRole(Long id, String role) {
        String normalized = normalizeRole(role);
        User user = requireUser(id);
        LoginUser current = SecurityUtil.currentUser();
        if (id.equals(current.id()) && !normalized.equals(user.getRole())) {
            throw new BizException("不能修改当前登录账号的角色");
        }
        if (isLastActiveAdmin(user) && !"ADMIN".equals(normalized)) {
            throw new BizException("系统至少保留一个启用中的管理员账号");
        }
        // 员工/主管账号的数据范围依赖员工档案，禁止把未绑定档案的账号直接改成这两个角色
        if ("EMPLOYEE".equals(normalized) || "MANAGER".equals(normalized)) {
            if (user.getEmployeeId() == null) {
                throw new BizException("员工/主管账号必须绑定员工档案，请先绑定后再调整角色");
            }
            if (!employeeRepository.existsById(user.getEmployeeId())) {
                throw new BizException("绑定的员工档案不存在，无法调整为员工/主管角色");
            }
        }
        user.setRole(normalized);
        user.setTokenVersion(nextVersion(user));
        user.setUpdatedAt(LocalDateTime.now());
        userRepository.save(user);
        auditService.record("系统管理", "UPDATE",
                "调整账号角色：" + user.getUsername() + " → " + normalized, user.getId(), "SUCCESS");
        return toVO(user);
    }

    @Transactional
    public void resetPassword(Long id, ResetPasswordRequest request) {
        User user = requireUser(id);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setTokenVersion(nextVersion(user));
        user.setUpdatedAt(LocalDateTime.now());
        userRepository.save(user);
        // 审计仅记录操作对象，绝不写入明文/密文密码
        auditService.record("系统管理", "UPDATE",
                "重置账号密码：" + user.getUsername(), user.getId(), "SUCCESS");
    }

    private User requireUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new BizException("账号不存在"));
    }

    private String normalizeRole(String role) {
        String r = role == null ? "" : role.trim().toUpperCase();
        if (!ROLES.contains(r)) {
            throw new BizException("非法角色：" + role);
        }
        return r;
    }

    private boolean isLastActiveAdmin(User user) {
        if (!"ADMIN".equals(user.getRole()) || !Integer.valueOf(1).equals(user.getStatus())) return false;
        long activeAdmins = userRepository.findAll().stream()
                .filter(u -> "ADMIN".equals(u.getRole()) && Integer.valueOf(1).equals(u.getStatus()))
                .count();
        return activeAdmins <= 1;
    }

    private int nextVersion(User user) {
        return (user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1;
    }

    private UserVO toVO(User u) {
        return new UserVO(u.getId(), u.getUsername(),
                StringUtils.hasText(u.getDisplayName()) ? u.getDisplayName() : u.getUsername(),
                u.getRole(), u.getEmployeeId(), u.getStatus(), u.getLastLoginAt(), u.getCreatedAt());
    }
}
