package com.fortuneboot.integrationTest;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/**
 * 统一 SQLite 集成测试基类：
 * 保证同一 JVM 内所有 @SpringBootTest SQLite 用例共享同一 Spring ApplicationContext 与 SqlSessionFactory，
 * 避免 MyBatis-Plus ActiveRecord Model 静态表缓存跨多上下文指向已关闭数据源。
 */
@SpringBootTest(classes = IntegrationTestApplication.class)
@ActiveProfiles({"basic", "test"})
public abstract class AbstractSqliteIntegrationTest {

    protected static final Path SHARED_TEMP_DIR = initSharedTempDir();
    protected static final Path SHARED_SQLITE_DB = SHARED_TEMP_DIR.resolve("fortuneboot-shared-test.db");
    protected static final Path SHARED_FILES_DIR = SHARED_TEMP_DIR.resolve("files");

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
}
