package com.hrms;

import com.hrms.domain.system.User;
import com.hrms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms_devtest;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=VALUE,TYPE,LEVEL,STATUS",
        "hrms.admin.username=rootadmin",
        "hrms.admin.password=bootpass123"
})
class DevProfileBootstrapTest {

    @Autowired UserRepository userRepository;

    @Test
    void devProfileRunsFlywayWithoutDemoSeedAndBootstrapsAdmin() {
        // dev profile 关闭演示播种，仅初始化环境变量提供的管理员
        assertThat(userRepository.count()).isEqualTo(1);
        User admin = userRepository.findByUsername("rootadmin").orElseThrow();
        assertThat(admin.getRole()).isEqualTo("ADMIN");
        assertThat(admin.getStatus()).isEqualTo(1);
        assertThat(admin.getPassword()).isNotEqualTo("bootpass123").startsWith("$2");
    }
}
