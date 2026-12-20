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
        "hrms.demo.seed-enabled=false",
        "spring.datasource.url=jdbc:h2:mem:hrms-no-demo;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=VALUE,TYPE,LEVEL,STATUS"
})
class NoDemoDataTest {
    @Autowired ApplicationContext context;
    @Autowired EmployeeRepository employees;
    @Autowired UserRepository users;

    @Test void disablingDemoDoesNotInsertAccountsOrEmployees() {
        assertThat(context.getBeansOfType(DataSeeder.class)).isEmpty();
        assertThat(employees.count()).isZero();
        assertThat(users.count()).isZero();
    }
}
