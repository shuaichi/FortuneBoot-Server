package com.fortuneboot.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.infrastructure.mybatisplus.CustomMetaObjectHandler;
import com.fortuneboot.telemetry.AnonymousServerInstanceIdProvider;
import com.fortuneboot.telemetry.ServerEcosystemHeartbeatRunner;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.mock.env.MockEnvironment;
import org.sqlite.SQLiteDataSource;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * v1.9.3 官方生态匿名实例 UUID 心跳能力门禁单元测试：
 * 1. 验证 .fortune-instance-id 首次生成合法 RFC 4122 UUID、跨重启读取幂等不变、损坏文件自愈，以及只读文件系统降级派生稳定合法 UUID；
 * 2. 使用本地 JDK HttpServer 桩核验 POST /hub-api/v1/telemetry/heartbeat 请求头、JSON 8 项契约字段与 0 隐私数据泄露；
 * 3. 模拟连接拒绝、延迟响应超时、TLS 握手异常及 HTTP 503 异常响应，核验调用严格在 3 秒内安全静默返回，0 异常抛出、0 条 INFO/WARN/ERROR 日志。
 */
@DisplayName("v1.9.3 服务端匿名实例 UUID 心跳契约、只读兜底与 3 秒内断网绝对静默门禁测试")
class ServerEcosystemHeartbeatRunnerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private record CapturedRequest(
            String method,
            String path,
            String contentType,
            String userAgent,
            String rawBody
    ) {
    }

    @Test
    @DisplayName("1. .fortune-instance-id 首次生成合法小写 UUID、跨实例二次读取 100% 幂等不变，且脏内容可静默自愈")
    void instanceIdFileGenerationCrossRestartIdempotencyAndCorruptedSelfHeal(@TempDir Path tempDir) throws Exception {
        Path storageRoot = tempDir.resolve("fortuneboot-data");

        AnonymousServerInstanceIdProvider firstBootProvider =
                new AnonymousServerInstanceIdProvider(storageRoot, null);
        String firstUuid = firstBootProvider.getInstanceId();

        assertThat(firstUuid).isNotBlank();
        assertThat(AnonymousServerInstanceIdProvider.isValidUuid(firstUuid)).isTrue();
        assertThat(firstUuid).isEqualTo(firstUuid.toLowerCase(Locale.ROOT));
        assertThatCode(() -> UUID.fromString(firstUuid)).doesNotThrowAnyException();

        // 同一进程二次调用保持幂等
        assertThat(firstBootProvider.getInstanceId()).isEqualTo(firstUuid);

        // 隐藏文件 .fortune-instance-id 已落盘且内容完全一致
        Path idFile = storageRoot.resolve(AnonymousServerInstanceIdProvider.INSTANCE_ID_FILE_NAME);
        assertThat(idFile).isRegularFile();
        assertThat(Files.readString(idFile, StandardCharsets.UTF_8).trim()).isEqualTo(firstUuid);

        // 模拟容器重建后挂载同一数据目录启动新实例：必须复用已有 UUID，不得重新生成
        AnonymousServerInstanceIdProvider secondBootProvider =
                new AnonymousServerInstanceIdProvider(storageRoot, null);
        assertThat(secondBootProvider.getInstanceId()).isEqualTo(firstUuid);
        assertThat(Files.readString(idFile, StandardCharsets.UTF_8).trim()).isEqualTo(firstUuid);

        // 模拟磁盘文件损坏为空或非法字符串：重启后静默自愈重写为新的合法小写 UUID
        Path corruptedRoot = tempDir.resolve("corrupted-data");
        Files.createDirectories(corruptedRoot);
        Path corruptedFile = corruptedRoot.resolve(AnonymousServerInstanceIdProvider.INSTANCE_ID_FILE_NAME);
        Files.writeString(corruptedFile, "invalid-corrupted-content", StandardCharsets.UTF_8);

        AnonymousServerInstanceIdProvider healedProvider =
                new AnonymousServerInstanceIdProvider(corruptedRoot, null);
        String healedUuid = healedProvider.getInstanceId();
        assertThat(AnonymousServerInstanceIdProvider.isValidUuid(healedUuid)).isTrue();
        assertThat(Files.readString(corruptedFile, StandardCharsets.UTF_8).trim()).isEqualTo(healedUuid);
    }

    @Test
    @DisplayName("2. 只读目录/不可写文件系统降级：基于内置初始化特征单向 SHA-256 派生稳定合法 RFC 4122 UUID，0 建表写库、0 日志刷屏")
    void readOnlyDirectoryFallbackDerivesDeterministicValidUuidSilently(@TempDir Path tempDir) throws Exception {
        // 准备只读探测用的 SQLite 数据库，仅含内置 flyway_schema_history 首条初始化特征
        Path dbFile = tempDir.resolve("readonly-seed.db");
        SQLiteDataSource sqliteDs = new SQLiteDataSource();
        sqliteDs.setUrl("jdbc:sqlite:" + dbFile.toAbsolutePath());
        try (Connection conn = sqliteDs.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE flyway_schema_history ("
                    + "installed_rank INT PRIMARY KEY, version VARCHAR(50), script VARCHAR(200), installed_on VARCHAR(32))");
            stmt.execute("INSERT INTO flyway_schema_history VALUES "
                    + "(1, '1.5.0', 'V1.5.0__init_schema.sql', '2026-12-30 10:00:00')");
        }

        // 构造双重不可写路径：POSIX r-xr-xr-x 只读目录 + 以普通文件作为父节点的内核级不可创建子目录（兼容 root 容器环境）
        Path posixReadOnlyDir = tempDir.resolve("ro-dir");
        Files.createDirectories(posixReadOnlyDir);
        try {
            Files.setPosixFilePermissions(posixReadOnlyDir, PosixFilePermissions.fromString("r-xr-xr-x"));
        } catch (UnsupportedOperationException ignored) {
        }

        Path blockerFile = tempDir.resolve("blocker-regular-file");
        Files.writeString(blockerFile, "immutable", StandardCharsets.UTF_8);
        Path kernelUnwritableDir = blockerFile.resolve("mounted-data");

        ListAppender<ILoggingEvent> logAppender = attachLogCapture(Level.DEBUG);
        try {
            // 2a. 有 DataSource 内置记录特征时的只读降级：两次重启派生出的 UUID 100% 恒定且合法
            AnonymousServerInstanceIdProvider roProvider1 =
                    new AnonymousServerInstanceIdProvider(kernelUnwritableDir, sqliteDs);
            String derived1 = roProvider1.getInstanceId();

            AnonymousServerInstanceIdProvider roProvider2 =
                    new AnonymousServerInstanceIdProvider(kernelUnwritableDir, sqliteDs);
            String derived2 = roProvider2.getInstanceId();

            assertThat(AnonymousServerInstanceIdProvider.isValidUuid(derived1)).isTrue();
            assertThat(derived1).isEqualTo(derived2);
            assertThat(Files.exists(kernelUnwritableDir.resolve(
                    AnonymousServerInstanceIdProvider.INSTANCE_ID_FILE_NAME))).isFalse();

            // 2b. POSIX 0555 只读目录（及无 DataSource 纯盐值降级）同样稳定生成合法 UUID
            AnonymousServerInstanceIdProvider saltProvider1 =
                    new AnonymousServerInstanceIdProvider(posixReadOnlyDir, null);
            AnonymousServerInstanceIdProvider saltProvider2 =
                    new AnonymousServerInstanceIdProvider(posixReadOnlyDir, null);
            String saltUuid1 = saltProvider1.getInstanceId();
            String saltUuid2 = saltProvider2.getInstanceId();

            assertThat(AnonymousServerInstanceIdProvider.isValidUuid(saltUuid1)).isTrue();
            assertThat(saltUuid1).isEqualTo(saltUuid2);

            // 全程 0 条 DEBUG/INFO/WARN/ERROR 日志，且绝不触发 CustomMetaObjectHandler
            assertThat(logAppender.list).isEmpty();
        } finally {
            try {
                Files.setPosixFilePermissions(posixReadOnlyDir, PosixFilePermissions.fromString("rwxr-xr-x"));
            } catch (Exception ignored) {
            }
            detachLogCapture(logAppender);
        }
    }

    @Test
    @DisplayName("3. 本地 HttpServer 桩核验：请求头、8 项 JSON 契约字段、MYSQL/SQLITE 与平台自动探测及 0 隐私数据泄露")
    void localHttpServerContractDbTypePlatformDetectionAndZeroPrivacyLeakage(@TempDir Path tempDir) throws Exception {
        BlockingQueue<CapturedRequest> receivedQueue = new LinkedBlockingQueue<>();
        HttpServer stubServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        stubServer.setExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "stub-hub-server");
            t.setDaemon(true);
            return t;
        }));
        stubServer.createContext("/hub-api/v1/telemetry/heartbeat", exchange -> {
            byte[] bodyBytes;
            try (InputStream in = exchange.getRequestBody()) {
                bodyBytes = in.readAllBytes();
            }
            receivedQueue.offer(new CapturedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestHeaders().getFirst("User-Agent"),
                    new String(bodyBytes, StandardCharsets.UTF_8)
            ));
            byte[] ok = "{\"code\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(ok);
            }
        });
        stubServer.start();

        try {
            int port = stubServer.getAddress().getPort();
            URI stubUri = URI.create("http://127.0.0.1:" + port + "/hub-api/v1/telemetry/heartbeat");

            Path storageDir = tempDir.resolve("profile-storage");
            AnonymousServerInstanceIdProvider idProvider = new AnonymousServerInstanceIdProvider(storageDir, null);
            String expectedInstallId = idProvider.getInstanceId();

            // 注入高敏诱饵配置，验证上报报文中 100% 零泄露
            MockEnvironment env = new MockEnvironment()
                    .withProperty("fortuneboot.version", "1.9.3")
                    .withProperty("db.type", "sqlite")
                    .withProperty("spring.datasource.druid.url", "jdbc:mysql://secret-nas.internal.lan:3306/private_ledger")
                    .withProperty("spring.datasource.druid.username", "super_secret_admin")
                    .withProperty("spring.datasource.druid.password", "UltraSecretPwd!2026")
                    .withProperty("token.secret", "JwtTopSecretTokenValue999");

            FortuneBootConfig config = new FortuneBootConfig();
            config.setName("家庭私密账本-张氏家族");
            config.setVersion("1.9.3");

            HikariDataSource sqliteHikari = new HikariDataSource();
            sqliteHikari.setJdbcUrl("jdbc:sqlite:" + tempDir.resolve("private-family-book.db"));

            // 3a. 验证 onApplicationReady 异步守护线程首次心跳上报（SQLite 数据源）
            ServerEcosystemHeartbeatRunner sqliteRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    env,
                    sqliteHikari,
                    stubUri,
                    Duration.ofSeconds(2),
                    20L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            try {
                sqliteRunner.onApplicationReady();
                CapturedRequest sqliteReq = receivedQueue.poll(3, TimeUnit.SECONDS);
                assertThat(sqliteReq).isNotNull();
                assertThat(sqliteReq.method()).isEqualTo("POST");
                assertThat(sqliteReq.path()).isEqualTo("/hub-api/v1/telemetry/heartbeat");
                assertThat(sqliteReq.contentType()).isEqualTo("application/json");
                assertThat(sqliteReq.userAgent()).isEqualTo("FortuneBoot-Server/1.9.3");

                JsonNode json = objectMapper.readTree(sqliteReq.rawBody());
                Set<String> fieldNames = new HashSet<>();
                json.fieldNames().forEachRemaining(fieldNames::add);
                assertThat(fieldNames).containsExactlyInAnyOrder(
                        "nodeType", "installId", "batchId", "platform", "appVersion",
                        "osVersion", "dbType", "locale", "tzOffsetMinutes", "traits", "counters"
                );

                assertThat(json.get("nodeType").asText()).isEqualTo("SERVER");
                assertThat(json.get("installId").asText()).isEqualTo(expectedInstallId);
                assertThat(json.get("platform").asText()).isIn("SERVER_NATIVE", "SERVER_DOCKER", "SERVER_JVM");
                assertThat(json.get("appVersion").asText()).isEqualTo("1.9.3");
                assertThat(json.get("osVersion").asText()).isNotBlank();
                assertThat(json.get("osVersion").asText().length()).isLessThanOrEqualTo(64);
                assertThat(json.get("dbType").asText()).isEqualTo("SQLITE");
                assertThat(json.get("locale").asText()).isEqualTo(Locale.getDefault().toString());
                int expectedTzOffset = OffsetDateTime.now().getOffset().getTotalSeconds() / 60;
                assertThat(json.get("tzOffsetMinutes").isInt()).isTrue();
                assertThat(json.get("tzOffsetMinutes").asInt()).isEqualTo(expectedTzOffset);

                // 0 隐私数据泄露强断言
                assertThat(sqliteReq.rawBody())
                        .doesNotContain("secret-nas.internal.lan")
                        .doesNotContain("private_ledger")
                        .doesNotContain("super_secret_admin")
                        .doesNotContain("UltraSecretPwd!2026")
                        .doesNotContain("JwtTopSecretTokenValue999")
                        .doesNotContain("家庭私密账本")
                        .doesNotContain("private-family-book.db");
            } finally {
                sqliteRunner.destroy();
            }

            // 3b. 验证 MySQL 数据源（DruidDataSource）自动识别为 dbType="MYSQL"
            DruidDataSource mysqlDruid = new DruidDataSource();
            mysqlDruid.setUrl("jdbc:mysql://10.0.0.8:3306/fortune_boot");
            mysqlDruid.setDriverClassName("com.mysql.cj.jdbc.Driver");

            ServerEcosystemHeartbeatRunner mysqlRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    new MockEnvironment().withProperty("db.type", "mysql"),
                    mysqlDruid,
                    stubUri,
                    Duration.ofSeconds(2),
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            try {
                mysqlRunner.sendHeartbeatOnce();
                CapturedRequest mysqlReq = receivedQueue.poll(3, TimeUnit.SECONDS);
                assertThat(mysqlReq).isNotNull();
                JsonNode mysqlJson = objectMapper.readTree(mysqlReq.rawBody());
                assertThat(mysqlJson.get("dbType").asText()).isEqualTo("MYSQL");
                assertThat(mysqlReq.rawBody()).doesNotContain("10.0.0.8").doesNotContain("fortune_boot");
            } finally {
                mysqlRunner.destroy();
            }

            // 3c. 验证平台枚举三分支（SERVER_NATIVE / SERVER_DOCKER / SERVER_JVM）与 osVersion 64 字符截断
            Path existingMarker = Files.createTempFile(tempDir, "dockerenv", ".marker");
            Path missingMarker = tempDir.resolve("non-existent-marker");
            assertThat(ServerEcosystemHeartbeatRunner.resolvePlatform(
                    "runtime", existingMarker, missingMarker, "10.96.0.1", "docker"))
                    .isEqualTo("SERVER_NATIVE");
            assertThat(ServerEcosystemHeartbeatRunner.resolvePlatform(
                    null, existingMarker, missingMarker, null, null))
                    .isEqualTo("SERVER_DOCKER");
            assertThat(ServerEcosystemHeartbeatRunner.resolvePlatform(
                    null, missingMarker, missingMarker, null, "0::/init.scope"))
                    .isEqualTo("SERVER_JVM");

            String longOs = ServerEcosystemHeartbeatRunner.resolveOsVersion(
                    "Linux-Custom-Enterprise-NAS-Distribution-With-Very-Long-Release-Name",
                    "aarch64-little-endian");
            assertThat(longOs).hasSize(64);
        } finally {
            stubServer.stop(0);
        }
    }

    @Test
    @DisplayName("4. 内网断网绝对静默：连接拒绝、延迟超时、TLS 握手失败及非 200 响应均在 3 秒内安全返回，0 异常抛出、0 条 DEBUG/INFO/WARN/ERROR 日志")
    void connectionRefusedTimeoutTlsErrorAndHttp503ReturnSilentlyWithinThreeSeconds(@TempDir Path tempDir)
            throws Exception {
        AnonymousServerInstanceIdProvider idProvider =
                new AnonymousServerInstanceIdProvider(tempDir.resolve("offline-data"), null);
        FortuneBootConfig config = new FortuneBootConfig();
        config.setVersion("1.9.3");

        // 获取一个已关闭的本地不可达端口（模拟内网连接拒绝 Connection Refused）
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }

        // 启动模拟慢响应（挂起 6 秒）与 503 错误响应的本地明文 HTTP 桩服务（同时用于模拟 HTTPS 请求打到非 TLS 端口触发 TLS 异常）
        HttpServer faultServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        faultServer.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fault-hub-server");
            t.setDaemon(true);
            return t;
        }));
        faultServer.createContext("/hang", exchange -> {
            try {
                Thread.sleep(6_000L);
                exchange.sendResponseHeaders(200, -1);
            } catch (Exception ignored) {
            } finally {
                exchange.close();
            }
        });
        faultServer.createContext("/error503", exchange -> {
            byte[] err = "Bad Gateway".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, err.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(err);
            }
        });
        faultServer.start();

        ListAppender<ILoggingEvent> logAppender = attachLogCapture(Level.DEBUG);
        try {
            int faultPort = faultServer.getAddress().getPort();

            // 4a. 连接拒绝：0 异常、3 秒内返回
            ServerEcosystemHeartbeatRunner refusedRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    new MockEnvironment(),
                    null,
                    URI.create("http://127.0.0.1:" + closedPort + "/hub-api/v1/telemetry/heartbeat"),
                    ServerEcosystemHeartbeatRunner.DEFAULT_HTTP_TIMEOUT,
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            long t0 = System.nanoTime();
            assertThatCode(refusedRunner::sendHeartbeatOnce).doesNotThrowAnyException();
            long refusedElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            refusedRunner.destroy();
            assertThat(refusedElapsedMs)
                    .as("连接拒绝必须在 3 秒内静默返回，实际耗时 %d ms", refusedElapsedMs)
                    .isLessThan(3_000L);

            // 4b. 对端挂起 6 秒超时（使用生产默认 DEFAULT_HTTP_TIMEOUT = 2500ms）：必须在 3 秒内切断并静默返回
            ServerEcosystemHeartbeatRunner timeoutRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    new MockEnvironment(),
                    null,
                    URI.create("http://127.0.0.1:" + faultPort + "/hang"),
                    ServerEcosystemHeartbeatRunner.DEFAULT_HTTP_TIMEOUT,
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            long t1 = System.nanoTime();
            assertThatCode(timeoutRunner::sendHeartbeatOnce).doesNotThrowAnyException();
            long timeoutElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t1);
            timeoutRunner.destroy();
            assertThat(timeoutElapsedMs)
                    .as("延迟超时响应必须在 3 秒内静默切断返回，实际耗时 %d ms", timeoutElapsedMs)
                    .isLessThan(3_000L);

            // 4c. TLS 握手异常（向明文 HTTP 端口发起 https:// 请求）：必须在 3 秒内静默捕获忽略
            ServerEcosystemHeartbeatRunner tlsErrorRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    new MockEnvironment(),
                    null,
                    URI.create("https://127.0.0.1:" + faultPort + "/error503"),
                    ServerEcosystemHeartbeatRunner.DEFAULT_HTTP_TIMEOUT,
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            long tTls = System.nanoTime();
            assertThatCode(tlsErrorRunner::sendHeartbeatOnce).doesNotThrowAnyException();
            long tlsElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tTls);
            tlsErrorRunner.destroy();
            assertThat(tlsElapsedMs)
                    .as("TLS 握手异常必须在 3 秒内静默返回，实际耗时 %d ms", tlsElapsedMs)
                    .isLessThan(3_000L);

            // 4d. 非 200 响应（HTTP 503）：0 异常、3 秒内静默忽略
            ServerEcosystemHeartbeatRunner errorStatusRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    config,
                    new MockEnvironment(),
                    null,
                    URI.create("http://127.0.0.1:" + faultPort + "/error503"),
                    ServerEcosystemHeartbeatRunner.DEFAULT_HTTP_TIMEOUT,
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            long t2 = System.nanoTime();
            assertThatCode(errorStatusRunner::sendHeartbeatOnce).doesNotThrowAnyException();
            long statusElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t2);
            errorStatusRunner.destroy();
            assertThat(statusElapsedMs).isLessThan(3_000L);

            // 严格断言：0 条 DEBUG / INFO / WARN / ERROR 日志输出（仅允许 TRACE 级别）
            assertThat(logAppender.list)
                    .as("网络拒绝、超时、TLS 异常或非 200 响应严禁输出任何 DEBUG/INFO/WARN/ERROR 日志")
                    .isEmpty();
        } finally {
            faultServer.stop(0);
            detachLogCapture(logAppender);
        }
    }

    private ListAppender<ILoggingEvent> attachLogCapture(Level thresholdLevel) {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        for (Class<?> target : targetAuditedClasses()) {
            Logger logger = (Logger) LoggerFactory.getLogger(target);
            logger.setLevel(thresholdLevel);
            logger.addAppender(appender);
        }
        return appender;
    }

    private void detachLogCapture(ListAppender<ILoggingEvent> appender) {
        List<Class<?>> classes = targetAuditedClasses();
        for (Class<?> target : classes) {
            Logger logger = (Logger) LoggerFactory.getLogger(target);
            logger.detachAppender(appender);
            logger.setLevel(null);
        }
        appender.stop();
    }

    private static List<Class<?>> targetAuditedClasses() {
        List<Class<?>> list = new ArrayList<>();
        list.add(AnonymousServerInstanceIdProvider.class);
        list.add(ServerEcosystemHeartbeatRunner.class);
        list.add(CustomMetaObjectHandler.class);
        return list;
    }
}
