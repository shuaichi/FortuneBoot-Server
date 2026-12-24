package com.fortuneboot.integrationTest;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.service.fortune.FortuneCurrencyService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/**
 * 统一 SQLite 集成测试基类：
 * 保证同一 JVM 内所有 @SpringBootTest SQLite 用例共享同一 Spring ApplicationContext 与 SqlSessionFactory，
 * 避免 MyBatis-Plus ActiveRecord Model 静态表缓存与 Hutool SpringUtil 静态上下文跨多切片上下文指向已关闭或残缺容器。
 */
@SpringBootTest(classes = IntegrationTestApplication.class)
@ActiveProfiles({"basic", "test"})
public abstract class AbstractSqliteIntegrationTest {

    protected static final Path SHARED_TEMP_DIR = initSharedTempDir();
    protected static final Path SHARED_SQLITE_DB = SHARED_TEMP_DIR.resolve("fortuneboot-shared-test.db");
    protected static final Path SHARED_FILES_DIR = SHARED_TEMP_DIR.resolve("files");

    @Autowired
    private ApplicationContext sharedApplicationContext;
    @Autowired
    private SqlSessionFactory sharedSqlSessionFactory;
    @Autowired
    private FortuneCurrencyService sharedCurrencyService;
    @Autowired
    private ApplicationScopeBo sharedApplicationScopeBo;

    private static Path initSharedTempDir() {
        try {
            Path dir = Files.createTempDirectory("fortuneboot-sqlite-suite-");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try (var walk = Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }));
            return dir;
        } catch (IOException e) {
            throw new IllegalStateException("初始化 SQLite 集成测试临时目录失败", e);
        }
    }

    @DynamicPropertySource
    static void registerSharedSqliteProperties(DynamicPropertyRegistry registry) {
        registry.add("db.type", () -> "sqlite");
        registry.add("db.sqlite.path", () -> SHARED_SQLITE_DB.toAbsolutePath().toString());
        registry.add("fortuneboot.file-base-dir", () -> SHARED_FILES_DIR.toAbsolutePath().toString());
        registry.add("fortuneboot.currency.auto-refresh-enabled", () -> "false");
        registry.add("fortuneboot.secret-persist-enabled", () -> "false");
    }

    /**
     * 【工程约束 / 防误报】同一 Surefire JVM 内存在 FinanceOrder*TestApplication 等独立切片 @SpringBootTest 上下文，
     * 其启动时会覆写 Hutool SpringUtil 静态 ApplicationContext 与 MyBatis-Plus TableInfoHelper 静态 Configuration。
     * 此处仅通过公开 API 在每个完整集成测试执行前重绑回共享完整容器，并校验汇率模板未被前序用例裁剪。
     */
    @BeforeEach
    void rebindSharedIntegrationStaticHolders() {
        if (sharedApplicationContext != null && SpringUtil.getApplicationContext() != sharedApplicationContext) {
            new SpringUtil().setApplicationContext(sharedApplicationContext);
        }
        if (sharedSqlSessionFactory != null) {
            Configuration targetConfig = sharedSqlSessionFactory.getConfiguration();
            for (TableInfo info : TableInfoHelper.getTableInfos()) {
                if (info != null && info.getEntityType() != null && info.getConfiguration() != targetConfig) {
                    String namespace = info.getCurrentNamespace() != null
                            ? info.getCurrentNamespace()
                            : info.getEntityType().getName();
                    TableInfoHelper.initTableInfo(
                            new MapperBuilderAssistant(targetConfig, namespace),
                            info.getEntityType());
                }
            }
        }
        if (sharedApplicationScopeBo != null && sharedCurrencyService != null) {
            List<CurrencyTemplateBo> rates = sharedApplicationScopeBo.getCurrencyTemplateBoList();
            if (rates == null || rates.size() < 10) {
                sharedCurrencyService.loadCurrencyTemplate();
            }
        }
    }
}
