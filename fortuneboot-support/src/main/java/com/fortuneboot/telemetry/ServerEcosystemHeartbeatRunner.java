package com.fortuneboot.telemetry;

import com.alibaba.druid.pool.DruidDataSource;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 官方生态匿名实例 UUID 心跳守护调度器（GraalVM 25 Native Image 零反射兼容、纯内网断网 100% 静默）。
 * <p>
 * 【工程约束 / 防误报】：
 * 1. 内置固定生态遥测能力，不暴露任何 yml 禁用配置项；仅上报匿名随机/派生实例 UUID 与运行环境枚举（数据库类型、版本、OS 架构），
 *    严禁采集或拼接任何用户账号、域名、IP、账本名称、账单笔数或财务金额；
 * 2. 使用独立守护线程（daemon=true）在 {@link ApplicationReadyEvent} 后延迟 15 秒执行首次心跳，随后每 12 小时保活一次，
 *    绝不阻塞应用启动，也绝不占用业务定时记账任务线程池，全程零数据库写入、绝不触发 {@code CustomMetaObjectHandler}；
 * 3. 连接超时与整次请求超时硬限制在 2.5 秒（严格 &lt; 3 秒），使用 {@code sendAsync + CompletableFuture.get} 双重硬限时兜底
 *    防止内网黑洞 DNS 阻塞，任何网络/DNS/TLS 异常或非 200 响应 100% 静默吞掉（仅允许 {@code log.isTraceEnabled()} 打 trace，
 *    严禁输出任何 INFO / WARN / ERROR / DEBUG 日志）；
 * 4. 手工按 RFC 8259 规范拼装并转义 JSON 请求体，配合 JDK 标准 {@link HttpClient} 发送，确保 GraalVM 25 原生镜像零反射隐患。
 */
@Slf4j
@Component
public class ServerEcosystemHeartbeatRunner implements DisposableBean {

    public static final String DEFAULT_HEARTBEAT_URL = "https://fortuneboot.com/hub-api/v1/telemetry/heartbeat";
    public static final String DEFAULT_APP_VERSION = "1.9.2";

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

    /**
     * 仅供离线单元测试环境跳过对真实外网统计中枢的请求，生产配置与 yml 不暴露任何开关。
     */
    public static final String TEST_SKIP_EXTERNAL_PROPERTY = "fortuneboot.test.skip-external-heartbeat";

    private final AnonymousServerInstanceIdProvider instanceIdProvider;
    private final FortuneBootConfig fortuneBootConfig;
    private final Environment environment;
    private final DataSource dataSource;
    private final URI endpointUri;
    private final Duration effectiveTimeout;
    private final long initialDelayMillis;
    private final long periodMillis;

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
            @Autowired(required = false) DataSource dataSource) {
        this(
                instanceIdProvider,
                fortuneBootConfig,
                environment,
                dataSource,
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
        this.instanceIdProvider = Objects.requireNonNull(instanceIdProvider, "instanceIdProvider must not be null");
        this.fortuneBootConfig = fortuneBootConfig;
        this.environment = environment;
        this.dataSource = dataSource;
        this.endpointUri = endpointUri != null ? endpointUri : URI.create(DEFAULT_HEARTBEAT_URL);
        this.effectiveTimeout = clampTimeoutUnderThreeSeconds(httpTimeout);
        this.initialDelayMillis = Math.max(0L, initialDelayMillis);
        this.periodMillis = Math.max(1L, periodMillis);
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
     * 执行单次静默匿名心跳上报：严格限制在 3 秒内返回，0 异常逃逸、0 条 INFO/WARN/ERROR 日志。
     */
    public void sendHeartbeatOnce() {
        if (this.destroyed.get()) {
            return;
        }
        CompletableFuture<HttpResponse<Void>> responseFuture = null;
        try {
            String appVersion = resolveAppVersion();
            String payloadJson = buildHeartbeatPayloadJson(appVersion);
            HttpClient client = getOrCreateHttpClient();

            HttpRequest request = HttpRequest.newBuilder(this.endpointUri)
                    .timeout(this.effectiveTimeout)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "FortuneBoot-Server/" + appVersion)
                    .POST(HttpRequest.BodyPublishers.ofString(payloadJson, StandardCharsets.UTF_8))
                    .build();

            responseFuture = client.sendAsync(request, HttpResponse.BodyHandlers.discarding());
            HttpResponse<Void> response = responseFuture.get(this.effectiveTimeout.toMillis(), TimeUnit.MILLISECONDS);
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
     * 手工拼装符合 FortuneBoot-Hub 契约的 JSON 字符串（GraalVM 25 Native Image 100% 零反射）。
     */
    public String buildHeartbeatPayloadJson() {
        return buildHeartbeatPayloadJson(resolveAppVersion());
    }

    private String buildHeartbeatPayloadJson(String appVersion) {
        String installId = this.instanceIdProvider.getInstanceId();
        String platform = detectRuntimePlatform();
        String osVersion = resolveOsVersion(
                System.getProperty("os.name"),
                System.getProperty("os.arch"));
        String dbType = resolveDbType();
        String locale = resolveLocaleString();
        int tzOffsetMinutes = OffsetDateTime.now().getOffset().getTotalSeconds() / 60;

        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        appendJsonStringField(sb, "nodeType", NODE_TYPE_SERVER, true);
        appendJsonStringField(sb, "installId", installId, true);
        appendJsonStringField(sb, "platform", platform, true);
        appendJsonStringField(sb, "appVersion", appVersion, true);
        appendJsonStringField(sb, "osVersion", osVersion, true);
        appendJsonStringField(sb, "dbType", dbType, true);
        appendJsonStringField(sb, "locale", locale, true);
        sb.append("\"tzOffsetMinutes\":").append(tzOffsetMinutes);
        sb.append('}');
        return sb.toString();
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
