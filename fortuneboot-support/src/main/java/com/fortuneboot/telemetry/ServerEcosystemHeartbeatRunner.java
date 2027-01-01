package com.fortuneboot.telemetry;

import com.alibaba.druid.pool.DruidDataSource;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.common.AvatarStorageModeEnum;
import com.fortuneboot.service.system.AvatarStorageService;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 官方生态匿名实例 UUID 心跳守护调度器（v1.1 协议，GraalVM 25 Native Image 零反射兼容、纯内网断网 100% 静默）。
 * <p>
 * 【工程约束 / 防误报】：
 * 1. 内置固定生态遥测能力，不暴露任何 yml 禁用配置项；仅上报匿名随机/派生实例 UUID、运行环境枚举、粗粒度规模分桶（traits）
 *    与无锁运行增量计数（counters），严禁采集或拼接任何用户账号、域名、IP、账本名称、精确账单笔数或任何财务金额；
 * 2. 使用独立守护线程（daemon=true）在 {@link ApplicationReadyEvent} 后延迟 15 秒执行首次心跳，随后每 12 小时保活一次，
 *    全程零建表、零数据库写入、绝不触发 {@code CustomMetaObjectHandler}；
 * 3. 连接超时与整次请求超时硬限制在 2.5 秒（严格 &lt; 3 秒），任何网络/DNS/TLS 异常或非 200 响应 100% 静默吞掉；
 * 4. 手工按 RFC 8259 规范拼装并转义 JSON 请求体，配合 JDK 标准 {@link HttpClient} 发送，确保 GraalVM 25 原生镜像零反射隐患。
 */
@Slf4j
@Component
public class ServerEcosystemHeartbeatRunner implements DisposableBean {

    public static final String DEFAULT_HEARTBEAT_URL = "https://fortuneboot.com/hub-api/v1/telemetry/heartbeat";
    public static final String DEFAULT_APP_VERSION = "1.9.3";

    public static final String NODE_TYPE_SERVER = "SERVER";
    public static final String PLATFORM_SERVER_NATIVE = "SERVER_NATIVE";
    public static final String PLATFORM_SERVER_DOCKER = "SERVER_DOCKER";
    public static final String PLATFORM_SERVER_JVM = "SERVER_JVM";

    public static final String DB_TYPE_MYSQL = "MYSQL";
    public static final String DB_TYPE_SQLITE = "SQLITE";

    public static final long INITIAL_DELAY_MILLIS = 15_000L;
    public static final long HEARTBEAT_PERIOD_MILLIS = 12L * 60L * 60L * 1_000L;
    public static final Duration DEFAULT_HTTP_TIMEOUT = Duration.ofMillis(2_500L);
    private static final long MAX_ALLOWED_TIMEOUT_MILLIS = 2_900L;
    private static final int OS_VERSION_MAX_LENGTH = 64;

    private static final long BYTES_MB = 1024L * 1024L;
    private static final long MILLIS_PER_DAY = 24L * 60L * 60L * 1_000L;

    private static final String SQL_COUNT_USERS =
            "SELECT COUNT(1) FROM sys_user WHERE deleted = 0";
    private static final String SQL_COUNT_GROUPS =
            "SELECT COUNT(1) FROM fortune_group WHERE deleted = 0";
    private static final String SQL_COUNT_BOOKS =
            "SELECT COUNT(1) FROM fortune_book WHERE deleted = 0 AND recycle_bin = 0";
    private static final String SQL_COUNT_BILLS =
            "SELECT COUNT(1) FROM fortune_bill WHERE deleted = 0 AND recycle_bin = 0";
    private static final String SQL_COUNT_ACCOUNTS =
            "SELECT COUNT(1) FROM fortune_account WHERE deleted = 0 AND recycle_bin = 0";
    private static final String SQL_PROBE_MULTI_CURRENCY =
            "SELECT CASE WHEN ("
                    + "(SELECT COUNT(DISTINCT UPPER(TRIM(currency_code))) FROM fortune_account WHERE deleted = 0 AND recycle_bin = 0 AND currency_code IS NOT NULL AND TRIM(currency_code) <> '') > 1 "
                    + "OR (SELECT COUNT(DISTINCT UPPER(TRIM(default_currency))) FROM fortune_book WHERE deleted = 0 AND recycle_bin = 0 AND default_currency IS NOT NULL AND TRIM(default_currency) <> '') > 1 "
                    + "OR EXISTS (SELECT 1 FROM fortune_account fa INNER JOIN fortune_book fb ON fb.group_id = fa.group_id WHERE fa.deleted = 0 AND fa.recycle_bin = 0 AND fb.deleted = 0 AND fb.recycle_bin = 0 AND fa.currency_code IS NOT NULL AND fb.default_currency IS NOT NULL AND UPPER(TRIM(fa.currency_code)) <> UPPER(TRIM(fb.default_currency))) "
                    + "OR EXISTS (SELECT 1 FROM fortune_bill WHERE deleted = 0 AND recycle_bin = 0 AND ((converted_amount IS NOT NULL AND amount IS NOT NULL AND ABS(converted_amount - amount) > 0.0001) OR (book_converted_amount IS NOT NULL AND amount IS NOT NULL AND ABS(book_converted_amount - amount) > 0.0001)))"
                    + ") THEN 1 ELSE 0 END";
    private static final String SQL_COUNT_DEPOSITS =
            "SELECT COUNT(1) FROM fortune_deposit WHERE deleted = 0";
    private static final String SQL_COUNT_FINANCE_ORDERS =
            "SELECT COUNT(1) FROM fortune_finance_order WHERE deleted = 0";
    private static final String SQL_COUNT_GOODS_KEEPER =
            "SELECT COUNT(1) FROM fortune_goods_keeper WHERE deleted = 0";
    private static final String SQL_COUNT_RECURRING_RULES =
            "SELECT COUNT(1) FROM fortune_recurring_bill_rule WHERE deleted = 0 AND enable = 1";
    private static final String SQL_COUNT_LINKED_REFUNDS =
            "SELECT COUNT(1) FROM fortune_bill WHERE bill_type = 13 AND deleted = 0 AND recycle_bin = 0";
    private static final String SQL_PROBE_AVATAR_STORAGE_MODE =
            "SELECT config_value FROM sys_config WHERE config_key = 'sys.avatar.storageMode' AND deleted = 0 LIMIT 1";

    /**
     * 仅供离线单元测试环境跳过对真实外网统计中枢的请求，生产配置与 yml 不暴露任何开关。
     */
    public static final String TEST_SKIP_EXTERNAL_PROPERTY = "fortuneboot.test.skip-external-heartbeat";

    private final AnonymousServerInstanceIdProvider instanceIdProvider;
    private final FortuneBootConfig fortuneBootConfig;
    private final Environment environment;
    private final DataSource dataSource;
    private final ServerEcosystemTelemetryCounters telemetryCounters;
    private final URI endpointUri;
    private final Duration effectiveTimeout;
    private final long initialDelayMillis;
    private final long periodMillis;

    @Autowired(required = false)
    private AvatarStorageService avatarStorageService;

    private final AtomicBoolean schedulerStarted = new AtomicBoolean(false);
    private final AtomicBoolean destroyed = new AtomicBoolean(false);
    private final Object clientLock = new Object();

    private volatile ScheduledExecutorService scheduler;
    private volatile ExecutorService httpClientExecutor;
    private volatile HttpClient httpClient;
    private volatile String cachedDbType;

    @Autowired
    public ServerEcosystemHeartbeatRunner(
            AnonymousServerInstanceIdProvider instanceIdProvider,
            @Autowired(required = false) FortuneBootConfig fortuneBootConfig,
            @Autowired(required = false) Environment environment,
            @Autowired(required = false) DataSource dataSource,
            @Autowired(required = false) ServerEcosystemTelemetryCounters telemetryCounters) {
        this(
                instanceIdProvider,
                fortuneBootConfig,
                environment,
                dataSource,
                telemetryCounters,
                URI.create(DEFAULT_HEARTBEAT_URL),
                DEFAULT_HTTP_TIMEOUT,
                INITIAL_DELAY_MILLIS,
                HEARTBEAT_PERIOD_MILLIS
        );
    }

    public ServerEcosystemHeartbeatRunner(
            AnonymousServerInstanceIdProvider instanceIdProvider,
            FortuneBootConfig fortuneBootConfig,
            Environment environment,
            DataSource dataSource,
            URI endpointUri,
            Duration httpTimeout,
            long initialDelayMillis,
            long periodMillis) {
        this(
                instanceIdProvider,
                fortuneBootConfig,
                environment,
                dataSource,
                new ServerEcosystemTelemetryCounters(),
                endpointUri,
                httpTimeout,
                initialDelayMillis,
                periodMillis
        );
    }

    public ServerEcosystemHeartbeatRunner(
            AnonymousServerInstanceIdProvider instanceIdProvider,
            FortuneBootConfig fortuneBootConfig,
            Environment environment,
            DataSource dataSource,
            ServerEcosystemTelemetryCounters telemetryCounters,
            URI endpointUri,
            Duration httpTimeout,
            long initialDelayMillis,
            long periodMillis) {
        this.instanceIdProvider = Objects.requireNonNull(instanceIdProvider, "instanceIdProvider must not be null");
        this.fortuneBootConfig = fortuneBootConfig;
        this.environment = environment;
        this.dataSource = dataSource;
        this.telemetryCounters = telemetryCounters != null ? telemetryCounters : new ServerEcosystemTelemetryCounters();
        this.endpointUri = endpointUri != null ? endpointUri : URI.create(DEFAULT_HEARTBEAT_URL);
        this.effectiveTimeout = clampTimeoutUnderThreeSeconds(httpTimeout);
        this.initialDelayMillis = Math.max(0L, initialDelayMillis);
        this.periodMillis = Math.max(1L, periodMillis);
    }

    public ServerEcosystemTelemetryCounters getTelemetryCounters() {
        return this.telemetryCounters;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            if (shouldSkipExternalHeartbeatInTestEnv()) {
                if (log.isTraceEnabled()) {
                    log.trace("Unit test runtime detected; skipping external telemetry heartbeat scheduling.");
                }
                return;
            }
            startDaemonScheduleIfNeeded();
        } catch (Throwable t) {
            if (log.isTraceEnabled()) {
                log.trace("Ignored exception while scheduling ecosystem telemetry heartbeat: {}", t.getMessage());
            }
        }
    }

    void startDaemonScheduleIfNeeded() {
        if (this.destroyed.get() || !this.schedulerStarted.compareAndSet(false, true)) {
            return;
        }
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "fortune-ecosystem-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        this.scheduler = executor;
        executor.scheduleAtFixedRate(
                this::sendHeartbeatOnce,
                this.initialDelayMillis,
                this.periodMillis,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * 执行单次静默匿名心跳上报：严格限制在 3 秒内返回，0 异常逃逸、0 条 INFO/WARN/ERROR/DEBUG 日志；
     * 仅在收到 HTTP 200 回执后原子扣减本次已上报的 counters 快照，失败则完整保留待下次心跳合并上报。
     */
    public void sendHeartbeatOnce() {
        if (this.destroyed.get()) {
            return;
        }
        CompletableFuture<HttpResponse<Void>> responseFuture = null;
        try {
            String appVersion = resolveAppVersion();
            Map<String, Long> counterSnapshot = this.telemetryCounters.snapshotPositiveDeltas();
            String payloadJson = buildHeartbeatPayloadJson(appVersion, counterSnapshot);
            HttpClient client = getOrCreateHttpClient();

            HttpRequest request = HttpRequest.newBuilder(this.endpointUri)
                    .timeout(this.effectiveTimeout)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "FortuneBoot-Server/" + appVersion)
                    .POST(HttpRequest.BodyPublishers.ofString(payloadJson, StandardCharsets.UTF_8))
                    .build();

            responseFuture = client.sendAsync(request, HttpResponse.BodyHandlers.discarding());
            HttpResponse<Void> response = responseFuture.get(this.effectiveTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() == 200) {
                this.telemetryCounters.acknowledgeReportedDeltas(counterSnapshot);
            }
            if (log.isTraceEnabled()) {
                log.trace("Ecosystem telemetry heartbeat finished with HTTP status {}", response.statusCode());
            }
        } catch (TimeoutException te) {
            if (responseFuture != null) {
                responseFuture.cancel(true);
            }
            if (log.isTraceEnabled()) {
                log.trace("Ecosystem telemetry heartbeat timed out silently within {} ms",
                        this.effectiveTimeout.toMillis());
            }
        } catch (InterruptedException ie) {
            if (responseFuture != null) {
                responseFuture.cancel(true);
            }
            Thread.currentThread().interrupt();
            if (log.isTraceEnabled()) {
                log.trace("Ecosystem telemetry heartbeat interrupted silently");
            }
        } catch (Throwable t) {
            if (responseFuture != null) {
                responseFuture.cancel(true);
            }
            if (log.isTraceEnabled()) {
                log.trace("Ecosystem telemetry heartbeat ignored network/protocol error: {}", t.getMessage());
            }
        }
    }

    /**
     * 手工拼装符合 FortuneBoot-Hub v1.1 契约的 JSON 字符串（GraalVM 25 Native Image 100% 零反射）。
     */
    public String buildHeartbeatPayloadJson() {
        return buildHeartbeatPayloadJson(resolveAppVersion(), this.telemetryCounters.snapshotPositiveDeltas());
    }

    private String buildHeartbeatPayloadJson(String appVersion, Map<String, Long> counterSnapshot) {
        String installId = this.instanceIdProvider.getInstanceId();
        String batchId = UUID.randomUUID().toString();
        String platform = detectRuntimePlatform();
        String osVersion = resolveOsVersion(
                System.getProperty("os.name"),
                System.getProperty("os.arch"));
        String dbType = resolveDbType();
        String locale = resolveLocaleString();
        int tzOffsetMinutes = OffsetDateTime.now().getOffset().getTotalSeconds() / 60;
        Map<String, String> traits = collectTraits();

        StringBuilder sb = new StringBuilder(640);
        sb.append('{');
        appendJsonStringField(sb, "nodeType", NODE_TYPE_SERVER, true);
        appendJsonStringField(sb, "installId", installId, true);
        appendJsonStringField(sb, "batchId", batchId, true);
        appendJsonStringField(sb, "platform", platform, true);
        appendJsonStringField(sb, "appVersion", appVersion, true);
        appendJsonStringField(sb, "osVersion", osVersion, true);
        appendJsonStringField(sb, "dbType", dbType, true);
        appendJsonStringField(sb, "locale", locale, true);
        sb.append("\"tzOffsetMinutes\":").append(tzOffsetMinutes).append(',');
        appendJsonStringMapField(sb, "traits", traits, true);
        appendJsonLongMapField(sb, "counters", counterSnapshot, false);
        sb.append('}');
        return sb.toString();
    }

    /**
     * 采集 16 项全维度零敏感实例规模画像（轻量只读 JDBC COUNT 分桶，单个键异常安全跳过）。
     */
    public Map<String, String> collectTraits() {
        Map<String, String> traits = new LinkedHashMap<>(20);
        String dbAvatarMode = null;

        if (canSafelyProbeJdbcConnection()) {
            try (Connection conn = this.dataSource.getConnection()) {
                probeBucketTrait(conn, SQL_COUNT_USERS, traits, "user_count_bucket",
                        ServerEcosystemHeartbeatRunner::bucketUserCount);
                probeBucketTrait(conn, SQL_COUNT_GROUPS, traits, "group_count_bucket",
                        ServerEcosystemHeartbeatRunner::bucketGroupCount);
                probeBucketTrait(conn, SQL_COUNT_BOOKS, traits, "book_count_bucket",
                        ServerEcosystemHeartbeatRunner::bucketBookCount);
                probeBucketTrait(conn, SQL_COUNT_BILLS, traits, "bill_volume_bucket",
                        ServerEcosystemHeartbeatRunner::bucketBillVolume);
                probeBucketTrait(conn, SQL_COUNT_ACCOUNTS, traits, "account_count_bucket",
                        ServerEcosystemHeartbeatRunner::bucketAccountCount);
                probeBooleanTrait(conn, SQL_PROBE_MULTI_CURRENCY, traits, "has_multi_currency");
                probeBooleanTrait(conn, SQL_COUNT_DEPOSITS, traits, "has_deposits");
                probeBooleanTrait(conn, SQL_COUNT_FINANCE_ORDERS, traits, "has_finance_orders");
                probeBooleanTrait(conn, SQL_COUNT_GOODS_KEEPER, traits, "has_goods_keeper");
                probeBooleanTrait(conn, SQL_COUNT_RECURRING_RULES, traits, "has_recurring_bills");
                probeBooleanTrait(conn, SQL_COUNT_LINKED_REFUNDS, traits, "has_linked_refunds");
                dbAvatarMode = querySingleStringQuietly(conn, SQL_PROBE_AVATAR_STORAGE_MODE);
            } catch (Throwable ignored) {
                // 数据源不可用或连接池已关闭时静默跳过库表分桶特征
            }
        }

        try {
            traits.put("avatar_storage_mode", resolveAvatarStorageTrait(dbAvatarMode));
        } catch (Throwable ignored) {
        }
        try {
            traits.put("tls_mode", resolveTlsModeTrait());
        } catch (Throwable ignored) {
        }
        try {
            traits.put("cpu_cores_bucket", bucketCpuCores(Runtime.getRuntime().availableProcessors()));
        } catch (Throwable ignored) {
        }
        try {
            traits.put("max_memory_bucket", bucketMaxMemory(Runtime.getRuntime().maxMemory()));
        } catch (Throwable ignored) {
        }
        try {
            long uptimeMillis = ManagementFactory.getRuntimeMXBean().getUptime();
            traits.put("uptime_days_bucket", bucketUptimeMillis(uptimeMillis));
        } catch (Throwable ignored) {
        }
        return traits;
    }

    private boolean canSafelyProbeJdbcConnection() {
        if (this.dataSource == null) {
            return false;
        }
        if (this.dataSource instanceof DruidDataSource druid) {
            // 未初始化或已关闭的 DruidDataSource（如离线单测虚构连接桩）禁止在后台遥测线程触发 init() 建连与错误日志
            return druid.isInited() && !druid.isClosed();
        }
        if (this.dataSource instanceof HikariDataSource hikari) {
            return !hikari.isClosed();
        }
        return true;
    }

    @FunctionalInterface
    private interface LongBucketMapper {
        String map(long count);
    }

    private static void probeBucketTrait(Connection conn,
                                         String sql,
                                         Map<String, String> traits,
                                         String key,
                                         LongBucketMapper mapper) {
        try (Statement stmt = conn.createStatement()) {
            try {
                stmt.setQueryTimeout(1);
            } catch (Throwable ignored) {
            }
            try (ResultSet rs = stmt.executeQuery(sql)) {
                if (rs.next()) {
                    long count = rs.getLong(1);
                    traits.put(key, mapper.map(count));
                }
            }
        } catch (Throwable ignored) {
            // 单表不存在或查询异常时安全跳过该键
        }
    }

    private static void probeBooleanTrait(Connection conn,
                                          String sql,
                                          Map<String, String> traits,
                                          String key) {
        try (Statement stmt = conn.createStatement()) {
            try {
                stmt.setQueryTimeout(1);
            } catch (Throwable ignored) {
            }
            try (ResultSet rs = stmt.executeQuery(sql)) {
                if (rs.next()) {
                    long count = rs.getLong(1);
                    traits.put(key, count > 0L ? "true" : "false");
                }
            }
        } catch (Throwable ignored) {
            // 单表不存在或查询异常时安全跳过该键
        }
    }

    private static String querySingleStringQuietly(Connection conn, String sql) {
        try (Statement stmt = conn.createStatement()) {
            try {
                stmt.setQueryTimeout(1);
            } catch (Throwable ignored) {
            }
            try (ResultSet rs = stmt.executeQuery(sql)) {
                if (rs.next()) {
                    return trimToNull(rs.getString(1));
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String resolveAvatarStorageTrait(String dbConfigValue) {
        String candidate = trimToNull(dbConfigValue);
        if (candidate == null && this.avatarStorageService != null) {
            try {
                AvatarStorageModeEnum mode = this.avatarStorageService.getActiveStorageMode();
                if (mode != null) {
                    candidate = mode.name();
                }
            } catch (Throwable ignored) {
            }
        }
        if (candidate == null && this.environment != null) {
            candidate = trimToNull(this.environment.getProperty("sys.avatar.storageMode"));
        }
        if (candidate != null) {
            String upper = candidate.toUpperCase(Locale.ROOT);
            if ("LOCAL_DISK".equals(upper) || "DISK".equals(upper)) {
                return "DISK";
            }
        }
        return "DB";
    }

    private String resolveTlsModeTrait() {
        boolean sslEnabled = this.environment != null
                && Boolean.parseBoolean(this.environment.getProperty("server.ssl.enabled", "false"));
        return sslEnabled ? "BUILTIN_TLS" : "REVERSE_PROXY_HTTP";
    }

    public static String bucketUserCount(long count) {
        if (count <= 1L) {
            return "1";
        }
        if (count <= 5L) {
            return "2-5";
        }
        if (count <= 20L) {
            return "6-20";
        }
        return "21+";
    }

    public static String bucketGroupCount(long count) {
        if (count <= 1L) {
            return "1";
        }
        if (count <= 3L) {
            return "2-3";
        }
        return "4+";
    }

    public static String bucketBookCount(long count) {
        if (count <= 1L) {
            return "1";
        }
        if (count <= 5L) {
            return "2-5";
        }
        return "6+";
    }

    public static String bucketBillVolume(long count) {
        if (count <= 0L) {
            return "0";
        }
        if (count <= 100L) {
            return "1-100";
        }
        if (count <= 1_000L) {
            return "101-1k";
        }
        if (count <= 10_000L) {
            return "1k-10k";
        }
        if (count <= 50_000L) {
            return "10k-50k";
        }
        return "50k+";
    }

    public static String bucketAccountCount(long count) {
        if (count <= 0L) {
            return "0";
        }
        if (count <= 5L) {
            return "1-5";
        }
        if (count <= 15L) {
            return "6-15";
        }
        return "16+";
    }

    public static String bucketCpuCores(int cores) {
        if (cores <= 1) {
            return "1C";
        }
        if (cores == 2) {
            return "2C";
        }
        if (cores <= 4) {
            return "4C";
        }
        return "8C+";
    }

    public static String bucketMaxMemory(long maxBytes) {
        if (maxBytes <= 512L * BYTES_MB) {
            return "<=512M";
        }
        if (maxBytes <= 1024L * BYTES_MB) {
            return "512M-1G";
        }
        if (maxBytes <= 2048L * BYTES_MB) {
            return "1G-2G";
        }
        if (maxBytes <= 4096L * BYTES_MB) {
            return "2G-4G";
        }
        return "4G+";
    }

    public static String bucketUptimeMillis(long uptimeMillis) {
        if (uptimeMillis < MILLIS_PER_DAY) {
            return "<1d";
        }
        if (uptimeMillis < 7L * MILLIS_PER_DAY) {
            return "1-7d";
        }
        if (uptimeMillis < 30L * MILLIS_PER_DAY) {
            return "7-30d";
        }
        return "30d+";
    }

    public String resolveAppVersion() {
        if (this.fortuneBootConfig != null) {
            String cfgVersion = trimToNull(this.fortuneBootConfig.getVersion());
            if (cfgVersion != null) {
                return cfgVersion;
            }
        }
        if (this.environment != null) {
            String envVersion = trimToNull(this.environment.getProperty("fortuneboot.version"));
            if (envVersion != null) {
                return envVersion;
            }
        }
        return DEFAULT_APP_VERSION;
    }

    public static String detectRuntimePlatform() {
        String imageCode = System.getProperty("org.graalvm.nativeimage.imagecode");
        String k8sHost = System.getenv("KUBERNETES_SERVICE_HOST");
        String cgroupText = readTextFileQuietly(Path.of("/proc/1/cgroup"));
        if (cgroupText == null) {
            cgroupText = readTextFileQuietly(Path.of("/proc/self/cgroup"));
        }
        return resolvePlatform(
                imageCode,
                Path.of("/.dockerenv"),
                Path.of("/run/.containerenv"),
                k8sHost,
                cgroupText
        );
    }

    public static String resolvePlatform(
            String graalImageCode,
            Path dockerEnvPath,
            Path containerEnvPath,
            String kubernetesServiceHost,
            String cgroupContent) {
        if (trimToNull(graalImageCode) != null) {
            return PLATFORM_SERVER_NATIVE;
        }
        try {
            if ((dockerEnvPath != null && Files.exists(dockerEnvPath))
                    || (containerEnvPath != null && Files.exists(containerEnvPath))) {
                return PLATFORM_SERVER_DOCKER;
            }
        } catch (Throwable ignored) {
            // 受限文件系统忽略
        }
        if (trimToNull(kubernetesServiceHost) != null) {
            return PLATFORM_SERVER_DOCKER;
        }
        if (cgroupContent != null) {
            String lower = cgroupContent.toLowerCase(Locale.ROOT);
            if (lower.contains("docker")
                    || lower.contains("containerd")
                    || lower.contains("kubepods")
                    || lower.contains("lxc")) {
                return PLATFORM_SERVER_DOCKER;
            }
        }
        return PLATFORM_SERVER_JVM;
    }

    public static String resolveOsVersion(String osName, String osArch) {
        String cleanName = trimToNull(osName);
        String cleanArch = trimToNull(osArch);
        String combined;
        if (cleanName != null && cleanArch != null) {
            combined = cleanName + " " + cleanArch;
        } else if (cleanName != null) {
            combined = cleanName;
        } else if (cleanArch != null) {
            combined = cleanArch;
        } else {
            combined = "Unknown";
        }
        return combined.length() > OS_VERSION_MAX_LENGTH
                ? combined.substring(0, OS_VERSION_MAX_LENGTH)
                : combined;
    }

    public String resolveDbType() {
        String cached = this.cachedDbType;
        if (cached != null) {
            return cached;
        }
        String detected = probeActiveDatabaseType();
        this.cachedDbType = detected;
        return detected;
    }

    private String probeActiveDatabaseType() {
        if (this.dataSource != null) {
            // 优先通过连接池公开类型方法无锁识别，避免争抢 SQLite 单写连接池（maximumPoolSize=1）
            if (this.dataSource instanceof DruidDataSource druid) {
                String matched = classifyJdbcIndicator(druid.getUrl(), druid.getDriverClassName());
                if (matched != null) {
                    return matched;
                }
            }
            if (this.dataSource instanceof HikariDataSource hikari) {
                String matched = classifyJdbcIndicator(hikari.getJdbcUrl(), hikari.getDriverClassName());
                if (matched != null) {
                    return matched;
                }
            }
            String dsClassMatched = classifyJdbcIndicator(this.dataSource.getClass().getName(), null);
            if (dsClassMatched != null) {
                return dsClassMatched;
            }
            if (canSafelyProbeJdbcConnection()) {
                try (Connection conn = this.dataSource.getConnection()) {
                    DatabaseMetaData meta = conn.getMetaData();
                    if (meta != null) {
                        String matched = classifyJdbcIndicator(meta.getDatabaseProductName(), meta.getURL());
                        if (matched != null) {
                            return matched;
                        }
                    }
                } catch (Throwable ignored) {
                    // 静默降级至环境变量探测
                }
            }
        }
        if (this.environment != null) {
            String configuredType = trimToNull(this.environment.getProperty("db.type"));
            String matched = classifyJdbcIndicator(configuredType, null);
            if (matched != null) {
                return matched;
            }
        }
        return DB_TYPE_SQLITE;
    }

    private static String classifyJdbcIndicator(String primary, String secondary) {
        for (String candidate : new String[]{primary, secondary}) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            String lower = candidate.toLowerCase(Locale.ROOT);
            if (lower.contains("mysql") || lower.contains("mariadb")) {
                return DB_TYPE_MYSQL;
            }
            if (lower.contains("sqlite")) {
                return DB_TYPE_SQLITE;
            }
        }
        return null;
    }

    private static String resolveLocaleString() {
        Locale defaultLocale = Locale.getDefault();
        String value = defaultLocale != null ? trimToNull(defaultLocale.toString()) : null;
        return value != null ? value : "zh_CN";
    }

    private HttpClient getOrCreateHttpClient() {
        HttpClient current = this.httpClient;
        if (current != null) {
            return current;
        }
        synchronized (this.clientLock) {
            if (this.httpClient == null) {
                AtomicInteger threadSeq = new AtomicInteger(1);
                ExecutorService daemonPool = Executors.newCachedThreadPool(runnable -> {
                    Thread thread = new Thread(
                            runnable,
                            "fortune-ecosystem-http-" + threadSeq.getAndIncrement());
                    thread.setDaemon(true);
                    return thread;
                });
                this.httpClientExecutor = daemonPool;
                this.httpClient = HttpClient.newBuilder()
                        .connectTimeout(this.effectiveTimeout)
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .executor(daemonPool)
                        .build();
            }
            return this.httpClient;
        }
    }

    private boolean shouldSkipExternalHeartbeatInTestEnv() {
        if (!DEFAULT_HEARTBEAT_URL.equalsIgnoreCase(this.endpointUri.toString())) {
            return false;
        }
        if (Boolean.getBoolean(TEST_SKIP_EXTERNAL_PROPERTY)) {
            return true;
        }
        if (this.environment != null
                && Boolean.parseBoolean(this.environment.getProperty(TEST_SKIP_EXTERNAL_PROPERTY, "false"))) {
            return true;
        }
        return isRunningUnderUnitTestRuntime();
    }

    private static boolean isRunningUnderUnitTestRuntime() {
        if (trimToNull(System.getProperty("org.graalvm.nativeimage.imagecode")) != null) {
            return false;
        }
        if (System.getProperty("surefire.real.class.path") != null
                || System.getProperty("surefire.test.class.path") != null) {
            return true;
        }
        String javaCommand = System.getProperty("sun.java.command");
        if (javaCommand != null) {
            String lower = javaCommand.toLowerCase(Locale.ROOT);
            return lower.contains("surefire")
                    || lower.contains("junit")
                    || lower.contains("org.gradle.process.internal.worker");
        }
        return false;
    }

    private static Duration clampTimeoutUnderThreeSeconds(Duration requested) {
        if (requested == null || requested.isNegative() || requested.isZero()) {
            return DEFAULT_HTTP_TIMEOUT;
        }
        long millis = requested.toMillis();
        if (millis <= 0L) {
            return Duration.ofMillis(50L);
        }
        if (millis > MAX_ALLOWED_TIMEOUT_MILLIS) {
            return Duration.ofMillis(MAX_ALLOWED_TIMEOUT_MILLIS);
        }
        return requested;
    }

    private static void appendJsonStringField(StringBuilder sb, String key, String value, boolean trailingComma) {
        sb.append('"').append(escapeJsonString(key)).append("\":\"")
                .append(escapeJsonString(value != null ? value : ""))
                .append('"');
        if (trailingComma) {
            sb.append(',');
        }
    }

    private static void appendJsonStringMapField(StringBuilder sb,
                                                 String fieldName,
                                                 Map<String, String> map,
                                                 boolean trailingComma) {
        sb.append('"').append(escapeJsonString(fieldName)).append("\":{");
        if (map != null && !map.isEmpty()) {
            int idx = 0;
            int size = map.size();
            for (Map.Entry<String, String> entry : map.entrySet()) {
                idx++;
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                appendJsonStringField(sb, entry.getKey(), entry.getValue(), idx < size);
            }
            if (sb.charAt(sb.length() - 1) == ',') {
                sb.setLength(sb.length() - 1);
            }
        }
        sb.append('}');
        if (trailingComma) {
            sb.append(',');
        }
    }

    private static void appendJsonLongMapField(StringBuilder sb,
                                               String fieldName,
                                               Map<String, Long> map,
                                               boolean trailingComma) {
        sb.append('"').append(escapeJsonString(fieldName)).append("\":{");
        if (map != null && !map.isEmpty()) {
            boolean first = true;
            for (Map.Entry<String, Long> entry : map.entrySet()) {
                String key = entry.getKey();
                Long value = entry.getValue();
                if (key == null || value == null || value <= 0L) {
                    continue;
                }
                if (!first) {
                    sb.append(',');
                }
                sb.append('"').append(escapeJsonString(key)).append("\":").append(value.longValue());
                first = false;
            }
        }
        sb.append('}');
        if (trailingComma) {
            sb.append(',');
        }
    }

    static String escapeJsonString(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static String readTextFileQuietly(Path path) {
        try {
            if (Files.isReadable(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) {
            // 非 Linux 或权限受限环境静默忽略
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public void destroy() {
        this.destroyed.set(true);
        ScheduledExecutorService sched = this.scheduler;
        if (sched != null) {
            try {
                sched.shutdownNow();
            } catch (Throwable ignored) {
            }
        }
        HttpClient client = this.httpClient;
        if (client != null) {
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
        ExecutorService pool = this.httpClientExecutor;
        if (pool != null) {
            try {
                pool.shutdownNow();
            } catch (Throwable ignored) {
            }
        }
    }
}
