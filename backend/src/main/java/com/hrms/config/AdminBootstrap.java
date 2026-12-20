package com.hrms.config;

import com.hrms.domain.system.User;
import com.hrms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 管理员初始化：演示数据关闭且系统无任何账号时，使用环境变量创建首个管理员，
 * 避免生产环境依赖演示账号或默认弱口令。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "hrms.seed", name = "demo-data", havingValue = "false", matchIfMissing = true)
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${hrms.admin.username:admin}")
    private String adminUsername;

    @Value("${hrms.admin.password:}")
    private String adminPassword;

    @Value("${hrms.admin.display-name:系统管理员}")
    private String adminDisplayName;

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) return;
        if (!StringUtils.hasText(adminPassword) || adminPassword.length() < 6) {
            throw new IllegalStateException("系统尚无账号，请通过环境变量 HRMS_ADMIN_PASSWORD 设置至少 6 位的管理员初始密码后重启");
        }
        if (!StringUtils.hasText(adminUsername)) {
            throw new IllegalStateException("hrms.admin.username 不能为空");
        }
        User admin = new User();
        admin.setUsername(adminUsername.trim());
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setDisplayName(StringUtils.hasText(adminDisplayName) ? adminDisplayName : "系统管理员");
        admin.setRole("ADMIN");
        admin.setStatus(1);
        admin.setTokenVersion(0);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        userRepository.save(admin);
        log.info("已初始化首个管理员账号：{}（密码来自环境变量，不记录到日志）", admin.getUsername());
    }
}
