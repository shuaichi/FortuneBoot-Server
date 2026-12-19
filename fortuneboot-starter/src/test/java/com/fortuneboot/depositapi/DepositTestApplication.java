package com.fortuneboot.depositapi;

import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.infrastructure.config.ApplicationConfig;
import com.fortuneboot.infrastructure.config.MyBatisConfig;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneIncludeService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.sqlite.SQLiteDataSource;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 存单集成测试专用 SQLite 上下文：固定时钟为 2026-12-18。
 */
@SpringBootConfiguration
@EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
@ComponentScan(basePackages = {"com.fortuneboot.service.fortune",
                "com.fortuneboot.strategy.bill",
                "com.fortuneboot.factory.fortune",
                "com.fortuneboot.repository.fortune.impl"},
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                classes = {FortuneGroupService.class, FortuneUserGroupRelationService.class, FortuneIncludeService.class,
                        com.fortuneboot.service.fortune.order.FinanceOrderSqliteTestApplication.class}))
@Import({ApplicationConfig.class, MyBatisConfig.class, ApplicationScopeBo.class})
@MapperScan(value = "com.fortuneboot.dao.fortune",
        markerInterface = com.baomidou.mybatisplus.core.mapper.BaseMapper.class,
        sqlSessionTemplateRef = "sqlSessionTemplate")
public class DepositTestApplication {

    @Bean
    @ConditionalOnProperty(name = "deposit.test.db-type", havingValue = "sqlite", matchIfMissing = true)
    DataSource dataSource(@Value("${deposit.test.sqlite-url}") String url) {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl(url);
        dataSource.setEnforceForeignKeys(false);
        return dataSource;
    }

    @Bean
    @Primary
    Clock testClock() {
        return Clock.fixed(LocalDate.of(2026, 12, 18).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant(),
                ZoneId.of("Asia/Shanghai"));
    }
}
