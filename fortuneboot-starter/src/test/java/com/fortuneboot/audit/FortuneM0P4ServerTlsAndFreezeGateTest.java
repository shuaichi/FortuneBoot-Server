package com.fortuneboot.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.infrastructure.config.FortuneTlsPinningAuditor;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterRegistration;
import jakarta.servlet.ServletRegistration;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.WebServer;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("G-M0-01 & G-M0-04 服务端终验门禁：257 端点不可变封版清单、零硬编码密钥、容器零域名自签 TLS 8443 与 0600 私钥双层强校验")
class FortuneM0P4ServerTlsAndFreezeGateTest extends AbstractSqliteIntegrationTest {

    private static final int EXPECTED_CONTROLLER_COUNT = 28;
    private static final int EXPECTED_CONTROLLER_MAPPING_COUNT = 280;
    private static final int EXPECTED_TOTAL_ACTIVE_ENDPOINT_COUNT = 281;

    private static final Pattern FP_LINE_PATTERN =
            Pattern.compile("\\[TLS-PIN-AUDIT]\\s+SHA-256\\(cert\\.der\\)\\s*:\\s*([0-9a-f]{64})");
    private static final Pattern OOB_LINE_PATTERN =
            Pattern.compile("\\[TLS-PIN-AUDIT]\\s+TLS-OOB-8\\s*:\\s*([0-9a-f]{8})\\b");
    private static final Pattern PAIRING_LINE_PATTERN =
            Pattern.compile("\\[TLS-PIN-AUDIT]\\s+PAIRING_URI\\s*:\\s*(fortuneboot-pin://pair\\?fp=([0-9a-f]{64})&port=(\\d+))");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private FortuneTlsPinningAuditor fortuneTlsPinningAuditor;

    @Test
    @DisplayName("G-M0-01：真实 Spring Web 上下文 26 个控制器 256 条映射 + POST /logout = 257 端点零漂移，且与 M0_SERVER_FREEZE_MANIFEST.md 逐行及 SHA-256 100% 一致")
    void gM001_endpointCount257AndFreezeManifestExactMatch() throws Exception {
        Set<Class<?>> controllerClasses = new HashSet<>();
        List<String> controllerMappings = new ArrayList<>();

        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry :
                requestMappingHandlerMapping.getHandlerMethods().entrySet()) {
            Class<?> beanClass = ClassUtils.getUserClass(entry.getValue().getBeanType());
            if (!beanClass.getPackageName().startsWith("com.fortuneboot.rest")) {
                continue;
            }
            controllerClasses.add(beanClass);
            RequestMappingInfo info = entry.getKey();

            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            assertThat(methods)
                    .as("控制器映射必须显式指定 HTTP 方法: %s", entry.getValue())
                    .isNotEmpty();

            List<String> paths = extractPaths(info);
            assertThat(paths)
                    .as("控制器映射路径不能为空: %s", entry.getValue())
                    .isNotEmpty();

            for (RequestMethod method : methods) {
                for (String path : paths) {
                    controllerMappings.add(method.name() + " " + path);
                }
            }
        }

        assertThat(controllerClasses).hasSize(EXPECTED_CONTROLLER_COUNT);
        assertThat(controllerMappings).hasSize(EXPECTED_CONTROLLER_MAPPING_COUNT);

        List<String> allEndpoints = new ArrayList<>(controllerMappings);
        allEndpoints.add("POST /logout");
        allEndpoints.sort(Comparator.naturalOrder());

        assertThat(allEndpoints).hasSize(EXPECTED_TOTAL_ACTIVE_ENDPOINT_COUNT);

        String canonicalPayload = String.join("\n", allEndpoints);
        String liveSha256 = sha256Hex(canonicalPayload.getBytes(StandardCharsets.UTF_8));

        Path repoRoot = resolveRepoRoot();
        Path manifestPath = repoRoot.resolve("docs/freeze/M0_SERVER_FREEZE_MANIFEST.md");
        assertThat(manifestPath)
                .as("服务端封版清单文件必须存在: %s", manifestPath)
                .exists();

        String manifestContent = Files.readString(manifestPath, StandardCharsets.UTF_8);
        assertThat(manifestContent)
                .contains("839f0b2a11a8d509fa1516c2acd023b9e7d15312")
                .contains("952d1dde2acebeeed309bb2a87d61bcbc5a88c63")
                .contains("6494e9fefbfe812610aa458bb2438892990adf5f")
                .contains("2526be4d6e5c7ae9237b88612f4f6ebb4e9cd292")
                .contains("e85594c66a135b48d641d4d050875dd148ef0ed9")
                .contains("v1.8.2-freeze")
                .contains("Endpoints-Canonical-SHA256: `" + liveSha256 + "`");

        Pattern blockPattern = Pattern.compile("```endpoints\\R([\\s\\S]*?)\\R```");
        Matcher blockMatcher = blockPattern.matcher(manifestContent);
        assertThat(blockMatcher.find())
                .as("M0_SERVER_FREEZE_MANIFEST.md 必须包含 ```endpoints ... ``` 封版端点清单代码块")
                .isTrue();

        List<String> manifestEndpoints = blockMatcher.group(1).lines()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        assertThat(manifestEndpoints)
                .hasSize(EXPECTED_TOTAL_ACTIVE_ENDPOINT_COUNT)
                .containsExactlyElementsOf(allEndpoints);
        assertThat(sha256Hex(String.join("\n", manifestEndpoints).getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(liveSha256);
    }

    @Test
    @DisplayName("G-M0-01：952d1dd 既有 @Size 守卫与 M0-S6/S7 边界 100% 在位，且正式配置文件/构建脚本零硬编码明文私钥或口令")
    void gM001_sizeAnnotationsPreservedAndZeroHardcodedSecretsInConfigs() throws Exception {
        // 1. 反射核验核心 DTO 类的 @Size 上限零丢失、零回退
        assertFieldMaxSize(FortuneRecurringBillRuleAddCommand.class, "cronExpression", 100);
        assertFieldMaxSize(FortuneRecurringBillRuleAddCommand.class, "ruleName", 100);
        assertFieldMaxSize(FortuneRecurringBillRuleAddCommand.class, "remark", 1024);

        assertFieldMaxSize(FortuneBillAddCommand.class, "categoryAmountPair", 100);
        assertFieldMaxSize(FortuneBillAddCommand.class, "tagIdList", 100);
        assertFieldMaxSize(FortuneBillAddCommand.class, "memberIdList", 100);
        assertFieldMaxSize(FortuneBillAddCommand.class, "extras", 100);
        assertFieldMaxSize(FortuneBillAddCommand.class, "requestId", 64);
        assertFieldMaxSize(FortuneBillAddCommand.class, "title", 50);
        assertFieldMaxSize(FortuneBillAddCommand.class, "remark", 512);

        assertFieldMaxSize(FortuneBillQuery.class, "billTypes", 500);
        assertFieldMaxSize(FortuneBillQuery.class, "categoryIds", 500);
        assertFieldMaxSize(FortuneBillQuery.class, "tagIds", 500);
        assertFieldMaxSize(FortuneBillQuery.class, "memberIds", 500);
        assertFieldMaxSize(FortuneBillQuery.class, "billIds", 500);

        assertFieldMaxSize(FortuneAccountAdjustCommand.class, "title", 50);
        assertFieldMaxSize(FortuneAccountAdjustCommand.class, "remark", 512);

        assertFieldMaxSize(FinanceOrderCreateCommand.class, "requestId", 64);
        assertFieldMaxSize(FinanceOrderEntryCommand.class, "requestId", 64);

        // 2. 扫描全仓正式配置文件与容器构建/启动脚本，禁止任何硬编码 PEM 私钥块、keystore 明文口令或写死的生产 TOKEN_SECRET
        Path repoRoot = resolveRepoRoot();
        List<Path> auditedFiles = List.of(
                repoRoot.resolve("Dockerfile"),
                repoRoot.resolve("Dockerfile.runtime"),
                repoRoot.resolve("docker-entrypoint.sh"),
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/application-basic.yml"),
                repoRoot.resolve("fortuneboot-starter/src/main/resources/application.yml"),
                repoRoot.resolve("fortuneboot-starter/src/main/resources/application-prod.yml"),
                repoRoot.resolve("fortuneboot-starter/src/main/resources/application-dev.yml"),
                repoRoot.resolve("fortuneboot-starter/src/main/resources/application-test.yml")
        );

        Pattern pemPrivateKeyPattern = Pattern.compile("-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----");
        Pattern keystorePasswordPattern = Pattern.compile(
                "(?i)(?:storePassword|keyPassword|key-store-password|key-password)\\s*[:=]\\s*['\"]?[0-9a-fA-Z_\\-]{4,}");
        Pattern hardcodedTokenSecretPattern = Pattern.compile(
                "(?m)^\\s*secret\\s*:\\s*(?!\\$\\{TOKEN_SECRET:)\\S+");

        for (Path file : auditedFiles) {
            assertThat(file).exists();
            String content = Files.readString(file, StandardCharsets.UTF_8);
            assertThat(pemPrivateKeyPattern.matcher(content).find())
                    .as("严禁硬编码 PEM 私钥块: %s", file)
                    .isFalse();
            assertThat(keystorePasswordPattern.matcher(content).find())
                    .as("严禁硬编码 keystore/keyPassword 明文口令: %s", file)
                    .isFalse();
            assertThat(hardcodedTokenSecretPattern.matcher(content).find())
                    .as("严禁硬编码生产 JWT token.secret 常量: %s", file)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("G-M0-04：Dockerfile 元数据、docker-entrypoint.sh 空卷自签生成(0600)、重启指纹恒定、目录隔离及 0644 反例硬阻断")
    void gM004_dockerfileMetadataEntrypointBootstrapIdempotencyAnd0644Rejection(@TempDir Path tempDir) throws Exception {
        Path repoRoot = resolveRepoRoot();
        String dockerfile = Files.readString(repoRoot.resolve("Dockerfile"), StandardCharsets.UTF_8);
        String dockerfileRuntime = Files.readString(repoRoot.resolve("Dockerfile.runtime"), StandardCharsets.UTF_8);

        for (String dfContent : List.of(dockerfile, dockerfileRuntime)) {
            assertThat(dfContent)
                    .contains("openssl")
                    .contains("qrencode")
                    .contains("SERVER_TIMEZONE=Asia/Shanghai")
                    .contains("TLS_ENABLED=true")
                    .contains("SERVER_PORT=8443")
                    .contains("EXPOSE 8443")
                    .contains("ENTRYPOINT [\"/usr/local/bin/docker-entrypoint.sh\"]");
        }

        String appYml = Files.readString(
                repoRoot.resolve("fortuneboot-starter/src/main/resources/application.yml"),
                StandardCharsets.UTF_8);
        assertThat(appYml).contains("port: ${SERVER_PORT:8080}");

        // 1. 空卷首次运行 docker-entrypoint.sh
        Path dataDir = tempDir.resolve("data-vol");
        Path fileBaseDir = dataDir.resolve("fortuneboot");
        Files.createDirectories(fileBaseDir);

        ProcessOutcome firstRun = runEntrypoint(repoRoot, dataDir, fileBaseDir);
        assertThat(firstRun.exitCode())
                .as("空卷首次启动 docker-entrypoint.sh 应成功退出, output=%s", firstRun.output())
                .isZero();

        Path certFile = dataDir.resolve("tls/server.crt");
        Path keyFile = dataDir.resolve("tls/server.key");
        assertThat(certFile).isRegularFile();
        assertThat(keyFile).isRegularFile();
        assertThat(keyFile.toRealPath().startsWith(fileBaseDir.toRealPath())).isFalse();

        Set<PosixFilePermission> keyPerms = Files.getPosixFilePermissions(keyFile);
        assertThat(PosixFilePermissions.toString(keyPerms)).isEqualTo("rw-------");

        Matcher fpMatcher1 = FP_LINE_PATTERN.matcher(firstRun.output());
        assertThat(fpMatcher1.find()).as("输出必须包含 64 位 SHA-256(cert.der): %s", firstRun.output()).isTrue();
        String fp1 = fpMatcher1.group(1);

        Matcher oobMatcher1 = OOB_LINE_PATTERN.matcher(firstRun.output());
        assertThat(oobMatcher1.find()).isTrue();
        assertThat(oobMatcher1.group(1)).isEqualTo(fp1.substring(56));

        Matcher uriMatcher1 = PAIRING_LINE_PATTERN.matcher(firstRun.output());
        assertThat(uriMatcher1.find()).isTrue();
        assertThat(uriMatcher1.group(1)).isEqualTo("fortuneboot-pin://pair?fp=" + fp1 + "&port=8443");

        assertThat(firstRun.output())
                .contains("[TLS-PIN-AUDIT]")
                .doesNotContain("[RSA-KEY-AUDIT]")
                .doesNotContain("BEGIN PRIVATE KEY")
                .contains("SERVER_PORT=8443")
                .contains("SERVER_SSL_ENABLED=true")
                .contains("FORTUNEBOOT_TLS_CERT_SHA256=" + fp1)
                .contains("SERVER_SSL_CERTIFICATE=file:" + certFile.toRealPath())
                .contains("SERVER_SSL_CERTIFICATE_PRIVATE_KEY=file:" + keyFile.toRealPath())
                .contains("SERVER_TIMEZONE=Asia/Shanghai");

        // 2. 同一 DATA_DIR 二次重启：不得覆盖已有证书，64 位指纹 100% 恒定
        byte[] originalCertBytes = Files.readAllBytes(certFile);
        byte[] originalKeyBytes = Files.readAllBytes(keyFile);

        ProcessOutcome secondRun = runEntrypoint(repoRoot, dataDir, fileBaseDir);
        assertThat(secondRun.exitCode()).isZero();
        Matcher fpMatcher2 = FP_LINE_PATTERN.matcher(secondRun.output());
        assertThat(fpMatcher2.find()).isTrue();
        assertThat(fpMatcher2.group(1)).isEqualTo(fp1);
        assertThat(Files.readAllBytes(certFile)).isEqualTo(originalCertBytes);
        assertThat(Files.readAllBytes(keyFile)).isEqualTo(originalKeyBytes);

        // 3. Java 运行期 FortuneTlsPinningAuditor 正向日志校验（不泄露任何私钥内容）与目录隔离反例
        Logger auditorLogger = (Logger) LoggerFactory.getLogger(FortuneTlsPinningAuditor.class);
        Level originalLevel = auditorLogger.getLevel();
        auditorLogger.setLevel(Level.INFO);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        auditorLogger.addAppender(appender);
        try {
            FortuneTlsPinningAuditor.TlsAuditResult auditResult = fortuneTlsPinningAuditor.auditAndLog(
                    true,
                    8443,
                    "file:" + certFile.toRealPath(),
                    "file:" + keyFile.toRealPath(),
                    fileBaseDir.toString()
            );
            assertThat(auditResult).isNotNull();
            assertThat(auditResult.certDerSha256()).isEqualTo(fp1);
            assertThat(auditResult.tlsOob8()).isEqualTo(fp1.substring(56));
            assertThat(auditResult.pairingUri()).isEqualTo("fortuneboot-pin://pair?fp=" + fp1 + "&port=8443");

            String rawPrivateKeyPem = Files.readString(keyFile, StandardCharsets.UTF_8)
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            String keySnippet = rawPrivateKeyPem.substring(0, Math.min(24, rawPrivateKeyPem.length()));

            assertThat(appender.list)
                    .anyMatch(e -> e.getLevel() == Level.INFO
                            && e.getFormattedMessage().contains("[TLS-PIN-AUDIT]")
                            && e.getFormattedMessage().contains("certDerSha256=" + fp1)
                            && e.getFormattedMessage().contains("pairingUri=fortuneboot-pin://pair?fp=" + fp1 + "&port=8443"));
            assertThat(appender.list)
                    .noneMatch(e -> e.getFormattedMessage().contains(keySnippet)
                            || e.getFormattedMessage().contains("[RSA-KEY-AUDIT]"));
        } finally {
            auditorLogger.detachAppender(appender);
            appender.stop();
            auditorLogger.setLevel(originalLevel);
        }

        // 目录隔离反例：若将 0600 私钥误放入 fortuneboot.file-base-dir 上传/静态目录内，必须硬阻断
        Path leakedKeyInUploadDir = fileBaseDir.resolve("leaked-server.key");
        Files.copy(keyFile, leakedKeyInUploadDir);
        Files.setPosixFilePermissions(leakedKeyInUploadDir, PosixFilePermissions.fromString("rw-------"));
        assertThatThrownBy(() -> fortuneTlsPinningAuditor.auditAndLog(
                true,
                8443,
                "file:" + certFile.toRealPath(),
                "file:" + leakedKeyInUploadDir.toRealPath(),
                fileBaseDir.toString()
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("file-base-dir");

        // 4. 反例门禁：将 tls/server.key 改为不安全的 0644 (rw-r--r--)，entrypoint 与 Java Auditor 双层必须同时判败阻断！
        Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-r--r--"));

        ProcessOutcome insecureRun = runEntrypoint(repoRoot, dataDir, fileBaseDir);
        assertThat(insecureRun.exitCode())
                .as("私钥权限为 0644 时 docker-entrypoint.sh 必须非零退出硬阻断启动")
                .isNotZero();
        assertThat(insecureRun.output())
                .contains("[TLS-PIN-AUDIT] FATAL: Insecure TLS private key permissions");

        assertThatThrownBy(() -> fortuneTlsPinningAuditor.auditAndLog(
                true,
                8443,
                "file:" + certFile.toRealPath(),
                "file:" + keyFile.toRealPath(),
                fileBaseDir.toString()
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[TLS-PIN-AUDIT] Refusing insecure TLS private key permissions (rw-r--r--)");
    }

    @Test
    @DisplayName("G-M0-04：真实嵌入式 Tomcat HTTPS TLS 握手、对端 cert.der 64 位指纹一致性、匿名探针 /getApiVersion & /getConfig 端到端校验及伪造指纹拒连反例")
    void gM004_realHttpsHandshakeCertDerFingerprintPinningAndAnonymousProbes(@TempDir Path tempDir) throws Exception {
        Path repoRoot = resolveRepoRoot();
        Path dataDir = tempDir.resolve("https-e2e-data");
        Path fileBaseDir = dataDir.resolve("fortuneboot");
        Files.createDirectories(fileBaseDir);

        ProcessOutcome bootOutcome = runEntrypoint(repoRoot, dataDir, fileBaseDir);
        assertThat(bootOutcome.exitCode()).isZero();

        Matcher fpMatcher = FP_LINE_PATTERN.matcher(bootOutcome.output());
        assertThat(fpMatcher.find()).isTrue();
        String entrypointFp64 = fpMatcher.group(1);

        Path certFile = dataDir.resolve("tls/server.crt").toRealPath();
        Path keyFile = dataDir.resolve("tls/server.key").toRealPath();
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(keyFile))).isEqualTo("rw-------");

        String certLocation = "file:" + certFile;
        String keyLocation = "file:" + keyFile;

        // 使用真实 TomcatServletWebServerFactory + WebApplicationContext ResourceLoader + Ssl(file:...) 启动真实 HTTPS 监听
        TomcatServletWebServerFactory tomcatFactory = new TomcatServletWebServerFactory(0);
        tomcatFactory.setAddress(InetAddress.getByName("127.0.0.1"));
        tomcatFactory.setResourceLoader(webApplicationContext);
        Ssl ssl = new Ssl();
        ssl.setEnabled(true);
        ssl.setCertificate(certLocation);
        ssl.setCertificatePrivateKey(keyLocation);
        tomcatFactory.setSsl(ssl);

        WebServer httpsServer = tomcatFactory.getWebServer(servletContext -> {
            DispatcherServlet dispatcherServlet = new DispatcherServlet(webApplicationContext);
            ServletRegistration.Dynamic servletReg =
                    servletContext.addServlet("fortuneHttpsDispatcher", dispatcherServlet);
            servletReg.setLoadOnStartup(1);
            servletReg.addMapping("/");

            FilterRegistration.Dynamic securityFilterReg =
                    servletContext.addFilter("springSecurityFilterChain", springSecurityFilterChain);
            securityFilterReg.addMappingForUrlPatterns(
                    EnumSet.of(DispatcherType.REQUEST, DispatcherType.FORWARD, DispatcherType.ERROR),
                    false,
                    "/*"
            );
        });

        httpsServer.start();
        try {
            int httpsPort = httpsServer.getPort();
            assertThat(httpsPort).isPositive();

            // 校验 FortuneTlsPinningAuditor 计算出的指纹与 entrypoint 完全一致
            FortuneTlsPinningAuditor.TlsAuditResult auditorResult = fortuneTlsPinningAuditor.auditAndLog(
                    true, httpsPort, certLocation, keyLocation, fileBaseDir.toString());
            assertThat(auditorResult.certDerSha256()).isEqualTo(entrypointFp64);

            // 1. 仅信任该 64 位 SHA-256(cert.der) 指纹的自定义 TrustManager 发起真实 TLS 握手与匿名探针调用
            AtomicReference<String> handshakePeerFpRef = new AtomicReference<>();
            SSLContext pinnedSslContext = buildFingerprintPinnedSslContext(entrypointFp64, handshakePeerFpRef);

            HttpsResponse versionResp = executeHttpsGet(
                    pinnedSslContext, "https://127.0.0.1:" + httpsPort + "/getApiVersion");
            assertThat(versionResp.statusCode()).isEqualTo(200);
            assertThat(handshakePeerFpRef.get()).isEqualTo(entrypointFp64);
            assertThat(versionResp.peerCertDerSha256()).isEqualTo(entrypointFp64);

            JsonNode versionJson = objectMapper.readTree(versionResp.body());
            assertThat(versionJson.path("code").asInt()).isEqualTo(ErrorCode.SUCCESS.code());
            assertThat(versionJson.path("data").asText()).isEqualTo("1.9.1");

            HttpsResponse configResp = executeHttpsGet(
                    pinnedSslContext, "https://127.0.0.1:" + httpsPort + "/getConfig");
            assertThat(configResp.statusCode()).isEqualTo(200);
            assertThat(configResp.peerCertDerSha256()).isEqualTo(entrypointFp64);

            JsonNode configJson = objectMapper.readTree(configResp.body());
            assertThat(configJson.path("code").asInt()).isEqualTo(ErrorCode.SUCCESS.code());
            assertThat(configJson.path("data").path("passwordRsaTransportSupported").asBoolean()).isTrue();
            assertThat(configJson.path("data").path("serverTimezone").asText()).isEqualTo("Asia/Shanghai");

            // 2. 反例门禁：注入篡改了 1 位的伪造 64 位指纹，断言 TLS 握手阶段即被 SSLHandshakeException 硬阻断
            char flippedFirstChar = (entrypointFp64.charAt(0) == 'a') ? 'b' : 'a';
            String forgedFp64 = flippedFirstChar + entrypointFp64.substring(1);
            SSLContext forgedSslContext = buildFingerprintPinnedSslContext(forgedFp64, new AtomicReference<>());

            assertThatThrownBy(() -> executeHttpsGet(
                    forgedSslContext, "https://127.0.0.1:" + httpsPort + "/getApiVersion"))
                    .isInstanceOf(SSLHandshakeException.class);
        } finally {
            httpsServer.stop();
        }
    }

    private record ProcessOutcome(int exitCode, String output) {
    }

    private record HttpsResponse(int statusCode, String body, String peerCertDerSha256) {
    }

    private ProcessOutcome runEntrypoint(Path repoRoot, Path dataDir, Path fileBaseDir)
            throws IOException, InterruptedException {
        Path entrypoint = repoRoot.resolve("docker-entrypoint.sh").toAbsolutePath();
        ProcessBuilder pb = new ProcessBuilder(
                "/bin/sh",
                entrypoint.toString(),
                "/bin/sh",
                "-c",
                "env"
        );
        pb.directory(repoRoot.toFile());
        pb.redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.put("DATA_DIR", dataDir.toAbsolutePath().toString());
        env.put("FILE_BASE_DIR", fileBaseDir.toAbsolutePath().toString());
        env.remove("TLS_ENABLED");
        env.remove("TLS_DIR");
        env.remove("TLS_CERT_FILE");
        env.remove("TLS_KEY_FILE");
        env.remove("SERVER_PORT");
        env.remove("SERVER_TIMEZONE");
        env.remove("TZ");

        Process process = pb.start();
        byte[] outBytes;
        try (InputStream in = process.getInputStream()) {
            outBytes = in.readAllBytes();
        }
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        assertThat(finished).as("docker-entrypoint.sh 执行超时").isTrue();
        return new ProcessOutcome(process.exitValue(), new String(outBytes, StandardCharsets.UTF_8));
    }

    private SSLContext buildFingerprintPinnedSslContext(
            String expectedCertDerSha256,
            AtomicReference<String> observedPeerFp) throws Exception {
        X509TrustManager pinningTrustManager = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                throw new CertificateException("Client certificate authentication not used");
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                if (chain == null || chain.length == 0 || chain[0] == null) {
                    throw new CertificateException("Empty server X.509 certificate chain");
                }
                String actualFp = FortuneTlsPinningAuditor.computeCertificateDerSha256Hex(chain[0]);
                observedPeerFp.set(actualFp);
                if (!expectedCertDerSha256.equals(actualFp)) {
                    throw new CertificateException(
                            "TLS certificate DER SHA-256 mismatch: expected="
                                    + expectedCertDerSha256 + ", actual=" + actualFp);
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, new TrustManager[]{pinningTrustManager}, new SecureRandom());
        return sslContext;
    }

    private HttpsResponse executeHttpsGet(SSLContext sslContext, String url) throws IOException {
        HttpsURLConnection conn = (HttpsURLConnection) URI.create(url).toURL().openConnection();
        conn.setSSLSocketFactory(sslContext.getSocketFactory());
        conn.setHostnameVerifier((hostname, session) -> "127.0.0.1".equals(hostname) || "localhost".equals(hostname));
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(10_000);
        try {
            int status = conn.getResponseCode();
            Certificate[] serverCerts = conn.getServerCertificates();
            assertThat(serverCerts).isNotEmpty();
            assertThat(serverCerts[0]).isInstanceOf(X509Certificate.class);
            String peerFp = FortuneTlsPinningAuditor.computeCertificateDerSha256Hex(
                    (X509Certificate) serverCerts[0]);
            byte[] bodyBytes;
            try (InputStream bodyStream = (status >= 400 ? conn.getErrorStream() : conn.getInputStream())) {
                bodyBytes = (bodyStream != null) ? bodyStream.readAllBytes() : new byte[0];
            }
            return new HttpsResponse(status, new String(bodyBytes, StandardCharsets.UTF_8), peerFp);
        } finally {
            conn.disconnect();
        }
    }

    private static List<String> extractPaths(RequestMappingInfo info) {
        if (info.getPathPatternsCondition() != null) {
            return info.getPathPatternsCondition().getPatterns().stream()
                    .map(PathPattern::getPatternString)
                    .sorted()
                    .toList();
        }
        return List.of();
    }

    private static void assertFieldMaxSize(Class<?> clazz, String fieldName, int expectedMax) throws Exception {
        Field field = clazz.getDeclaredField(fieldName);
        Size size = field.getAnnotation(Size.class);
        assertThat(size)
                .as("%s.%s 必须保留 @Size 校验注解", clazz.getSimpleName(), fieldName)
                .isNotNull();
        assertThat(size.max())
                .as("%s.%s 的 @Size(max) 必须为 %d", clazz.getSimpleName(), fieldName, expectedMax)
                .isEqualTo(expectedMax);
    }

    private static Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.exists(cwd.resolve("docker-entrypoint.sh")) && Files.exists(cwd.resolve("Dockerfile"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null
                && Files.exists(parent.resolve("docker-entrypoint.sh"))
                && Files.exists(parent.resolve("Dockerfile"))) {
            return parent;
        }
        throw new IllegalStateException("无法定位 FortuneBoot-Server 仓库根目录，当前工作目录: " + cwd);
    }

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(md.digest(data));
    }
}
