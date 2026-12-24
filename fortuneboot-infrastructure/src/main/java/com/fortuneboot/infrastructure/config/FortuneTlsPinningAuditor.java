package com.fortuneboot.infrastructure.config;

import com.fortuneboot.common.config.FortuneBootConfig;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.ResourceUtils;

/**
 * M0-S8 运行期 TLS 证书指纹固定（Pinning）与私钥安全双层审计器。
 *
 * <p>【工程约束 / 防误报】：
 * <ul>
 *   <li>全部校验均基于 JDK 标准库（{@link CertificateFactory}、{@link MessageDigest}、{@link Files#getPosixFilePermissions}），
 *       零动态类反射，100% 兼容 GraalVM Native Image / AOT 编译；</li>
 *   <li>日志固定使用 {@code [TLS-PIN-AUDIT]} 前缀，与 {@code M0-S3} 业务口令加密公钥的 {@code [RSA-KEY-AUDIT]} 严格隔离，
 *       且全程仅读取证书公钥 DER 计算 SHA-256 指纹，绝不读取或打印任何私钥字节内容；</li>
 *   <li>同时校验原始 {@code fortuneboot.file-base-dir} 与静态附件目录 {@link FortuneBootConfig#getFileBaseDir()}，
 *       防止运维误将 TLS 私钥放入可经 Web 映射或附件导出访问的目录树内。</li>
 * </ul>
 */
@Slf4j
@Component
public class FortuneTlsPinningAuditor implements ApplicationRunner {

    public static final String PAIRING_URI_PREFIX = "fortuneboot-pin://pair?fp=";

    private static final Set<PosixFilePermission> FORBIDDEN_KEY_PERMISSIONS = EnumSet.of(
            PosixFilePermission.OWNER_EXECUTE,
            PosixFilePermission.GROUP_READ,
            PosixFilePermission.GROUP_WRITE,
            PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ,
            PosixFilePermission.OTHERS_WRITE,
            PosixFilePermission.OTHERS_EXECUTE
    );

    private final Environment environment;

    @Autowired
    public FortuneTlsPinningAuditor(Environment environment) {
        this.environment = environment;
    }

    /**
     * 供单元测试无 Spring 容器直接构造调用。
     */
    public FortuneTlsPinningAuditor() {
        this.environment = null;
    }

    public record TlsAuditResult(
            int port,
            String certDerSha256,
            String tlsOob8,
            String pairingUri,
            Path certificatePath,
            Path privateKeyPath
    ) {
    }

    @Override
    public void run(ApplicationArguments args) {
        if (environment == null) {
            return;
        }
        boolean sslEnabled = Boolean.parseBoolean(environment.getProperty("server.ssl.enabled", "false"));
        if (!sslEnabled) {
            return;
        }
        Integer localPort = environment.getProperty("local.server.port", Integer.class);
        int effectivePort = (localPort != null && localPort > 0)
                ? localPort
                : environment.getProperty("server.port", Integer.class, 8443);
        String certificateLocation = environment.getProperty("server.ssl.certificate");
        String privateKeyLocation = environment.getProperty("server.ssl.certificate-private-key");
        String configuredFileBaseDir = environment.getProperty("fortuneboot.file-base-dir");
        auditAndLog(true, effectivePort, certificateLocation, privateKeyLocation, configuredFileBaseDir);
    }

    /**
     * 核心校验与指纹审计入口（可直接供单测/集成测试调用）：
     * 1. 解析本地证书与私钥路径（兼容 {@code file:} 前缀与普通路径，拒绝软链私钥）；
     * 2. 校验私钥规范路径绝不落入 {@code fortuneboot.file-base-dir} 上传/静态目录内部；
     * 3. 在支持 POSIX 权限的文件系统上强制校验私钥权限为 {@code 0600}（或只读 {@code 0400}），含任何组/其他用户权限位立即抛 {@link IllegalStateException}；
     * 4. 提取叶子 {@link X509Certificate#getEncoded()}（纯 DER 二进制）计算 64 位小写十六进制 SHA-256 指纹并输出 {@code [TLS-PIN-AUDIT]} 日志。
     */
    public TlsAuditResult auditAndLog(
            boolean sslEnabled,
            int serverPort,
            String certificateLocation,
            String privateKeyLocation,
            String configuredFileBaseDir) {
        if (!sslEnabled) {
            return null;
        }
        if (serverPort <= 0 || serverPort > 65535) {
            throw new IllegalStateException("[TLS-PIN-AUDIT] Invalid HTTPS server port: " + serverPort);
        }

        Path rawCertPath = resolveLocalFilePath(certificateLocation, "server.ssl.certificate");
        Path rawKeyPath = resolveLocalFilePath(privateKeyLocation, "server.ssl.certificate-private-key");

        if (Files.isSymbolicLink(rawKeyPath)) {
            log.error("[TLS-PIN-AUDIT] Refusing symbolic link for TLS private key: {}", rawKeyPath);
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] Refusing symbolic link for TLS private key: " + rawKeyPath);
        }
        if (!Files.isRegularFile(rawKeyPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] TLS private key does not exist or is not a regular file: " + rawKeyPath);
        }
        if (!Files.isRegularFile(rawCertPath)) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] TLS certificate does not exist or is not a regular file: " + rawCertPath);
        }

        Path realCertPath;
        Path realKeyPath;
        try {
            realCertPath = rawCertPath.toRealPath();
            realKeyPath = rawKeyPath.toRealPath(LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            throw new IllegalStateException("[TLS-PIN-AUDIT] Failed to resolve canonical TLS paths", e);
        }

        verifyDirectoryIsolation(realKeyPath, configuredFileBaseDir);
        verifyPosixPrivateKeyPermissions(realKeyPath);

        String certDerSha256 = computeCertificateDerSha256Hex(realCertPath);
        String tlsOob8 = certDerSha256.substring(56);
        String pairingUri = buildPairingUri(certDerSha256, serverPort);

        log.info("[TLS-PIN-AUDIT] port={} certDerSha256={} tlsOob8={} pairingUri={}",
                serverPort, certDerSha256, tlsOob8, pairingUri);

        return new TlsAuditResult(serverPort, certDerSha256, tlsOob8, pairingUri, realCertPath, realKeyPath);
    }

    public static String computeCertificateDerSha256Hex(Path certificatePath) {
        try (InputStream in = Files.newInputStream(certificatePath)) {
            CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");
            Certificate certificate = certificateFactory.generateCertificate(in);
            if (!(certificate instanceof X509Certificate x509Certificate)) {
                throw new IllegalStateException(
                        "[TLS-PIN-AUDIT] Certificate is not an X.509 certificate: " + certificatePath);
            }
            return computeCertificateDerSha256Hex(x509Certificate);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] Failed to parse X.509 certificate and compute DER SHA-256: " + certificatePath, e);
        }
    }

    public static String computeCertificateDerSha256Hex(X509Certificate certificate) {
        try {
            byte[] derBytes = certificate.getEncoded();
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha256.digest(derBytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("[TLS-PIN-AUDIT] Failed to compute SHA-256 over X.509 DER bytes", e);
        }
    }

    public static String buildPairingUri(String certDerSha256, int port) {
        if (certDerSha256 == null || !certDerSha256.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException(
                    "[TLS-PIN-AUDIT] Fingerprint must be 64 lowercase hex characters");
        }
        return PAIRING_URI_PREFIX + certDerSha256 + "&port=" + port;
    }

    static Path resolveLocalFilePath(String location, String propertyName) {
        if (location == null || location.isBlank()) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] Missing required SSL file location for " + propertyName);
        }
        String trimmed = location.trim();
        if (trimmed.startsWith(ResourceUtils.CLASSPATH_URL_PREFIX)) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] SSL key/certificate must not be bundled in classpath (" + propertyName + "): "
                            + trimmed);
        }
        if (trimmed.startsWith(ResourceUtils.FILE_URL_PREFIX)) {
            try {
                return ResourceUtils.getFile(trimmed).toPath().toAbsolutePath().normalize();
            } catch (Exception ignored) {
                try {
                    return Paths.get(URI.create(trimmed)).toAbsolutePath().normalize();
                } catch (Exception e) {
                    String rawPart = trimmed.substring(ResourceUtils.FILE_URL_PREFIX.length());
                    return Paths.get(rawPart).toAbsolutePath().normalize();
                }
            }
        }
        return Paths.get(trimmed).toAbsolutePath().normalize();
    }

    private void verifyDirectoryIsolation(Path realKeyPath, String configuredFileBaseDir) {
        List<String> candidates = new ArrayList<>(2);
        if (configuredFileBaseDir != null && !configuredFileBaseDir.isBlank()) {
            candidates.add(configuredFileBaseDir.trim());
        }
        String staticFileBaseDir = FortuneBootConfig.getFileBaseDir();
        if (staticFileBaseDir != null && !staticFileBaseDir.isBlank()) {
            candidates.add(staticFileBaseDir.trim());
        }

        for (String candidate : candidates) {
            Path resolvedBase = resolveCanonicalOrNormalizedDir(candidate);
            if (resolvedBase != null && realKeyPath.startsWith(resolvedBase)) {
                log.error("[TLS-PIN-AUDIT] Refusing TLS private key inside file-base-dir: key={} fileBaseDir={}",
                        realKeyPath, resolvedBase);
                throw new IllegalStateException(
                        "[TLS-PIN-AUDIT] Refusing TLS private key inside fortuneboot.file-base-dir ("
                                + resolvedBase + "): " + realKeyPath);
            }
        }
    }

    private Path resolveCanonicalOrNormalizedDir(String rawDir) {
        try {
            Path abs = Paths.get(rawDir).toAbsolutePath().normalize();
            if (Files.exists(abs)) {
                return abs.toRealPath();
            }
            // 若附件目录尚未在磁盘创建，向上回溯到最近已存在祖先目录解析真实软链路径（兼容 macOS /var -> /private/var 等）
            Path cursor = abs;
            List<Path> tailSegments = new ArrayList<>();
            while (cursor != null && !Files.exists(cursor)) {
                if (cursor.getFileName() != null) {
                    tailSegments.add(cursor.getFileName());
                }
                cursor = cursor.getParent();
            }
            if (cursor != null) {
                Path baseReal = cursor.toRealPath();
                for (int i = tailSegments.size() - 1; i >= 0; i--) {
                    baseReal = baseReal.resolve(tailSegments.get(i));
                }
                return baseReal.normalize();
            }
            return abs;
        } catch (Exception e) {
            return null;
        }
    }

    private void verifyPosixPrivateKeyPermissions(Path realKeyPath) {
        boolean posixSupported = realKeyPath.getFileSystem().supportedFileAttributeViews().contains("posix");
        if (!posixSupported) {
            try {
                posixSupported = Files.getFileStore(realKeyPath)
                        .supportsFileAttributeView(PosixFileAttributeView.class);
            } catch (IOException ignored) {
                posixSupported = false;
            }
        }
        if (!posixSupported) {
            return;
        }

        final Set<PosixFilePermission> permissions;
        try {
            permissions = Files.getPosixFilePermissions(realKeyPath, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] Failed to inspect POSIX permissions on TLS private key: " + realKeyPath, e);
        }

        String permStr = PosixFilePermissions.toString(permissions);
        boolean hasOwnerRead = permissions.contains(PosixFilePermission.OWNER_READ);
        boolean hasForbiddenBit = permissions.stream().anyMatch(FORBIDDEN_KEY_PERMISSIONS::contains);
        if (!hasOwnerRead || hasForbiddenBit) {
            log.error("[TLS-PIN-AUDIT] Refusing insecure TLS private key permissions ({}) on {}; must be 0600",
                    permStr, realKeyPath);
            throw new IllegalStateException(
                    "[TLS-PIN-AUDIT] Refusing insecure TLS private key permissions ("
                            + permStr + ") on " + realKeyPath + "; must be 0600");
        }
    }
}
