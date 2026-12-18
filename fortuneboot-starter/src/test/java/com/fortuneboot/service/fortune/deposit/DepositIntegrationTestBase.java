package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.depositapi.DepositTestApplication;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;

/**
 * 存单集成测试基类：所有子类共享同一 Spring 上下文与同一 SQLite 库，避免多库锁冲突。
 */
@SpringBootTest(classes = DepositTestApplication.class)
public abstract class DepositIntegrationTestBase {

    @DynamicPropertySource
    static void sqliteProps(DynamicPropertyRegistry registry) {
        registry.add("deposit.test.sqlite-url", () -> DepositTestSupport.SHARED_URL);
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void baseSetUp() {
        DepositTestSupport.cleanAllTables(jdbc);
        DepositTestSupport.insertFixture(jdbc);
        SystemLoginUser user = new SystemLoginUser(1L, false, "tester", "", null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    @AfterEach
    void baseClear() {
        SecurityContextHolder.clearContext();
    }
}
