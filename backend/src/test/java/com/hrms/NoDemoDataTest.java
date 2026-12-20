package com.hrms;

import com.hrms.config.DataSeeder;
import com.hrms.repository.EmployeeRepository;
import com.hrms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "hrms.seed.demo-data=false",
        "hrms.admin.password=testadmin123",
        "spring.datasource.url=jdbc:h2:mem:hrms-no-demo;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=VALUE,TYPE,LEVEL,STATUS"
})
class NoDemoDataTest {
    @Autowired ApplicationContext context;
    @Autowired EmployeeRepository employees;
    @Autowired UserRepository users;

    @Test void disablingDemoDoesNotInsertAccountsOrEmployees() {
        assertThat(context.getBeansOfType(DataSeeder.class)).isEmpty();
        assertThat(employees.count()).isZero();
        // 合成版在无账号时会由 AdminBootstrap 用配置密码初始化唯一管理员，不算演示数据
        assertThat(users.count()).isLessThanOrEqualTo(1);
    }
}
