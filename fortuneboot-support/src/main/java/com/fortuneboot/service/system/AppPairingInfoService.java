package com.fortuneboot.service.system;

import cn.hutool.core.util.StrUtil;
import com.fortuneboot.domain.dto.user.AppPairingInfoDTO;
import com.fortuneboot.infrastructure.config.FortuneTlsPinningAuditor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.util.ResourceUtils;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Enumeration;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 已登录用户移动端 App 配对信息与服务端 TLS 证书 64 位 SHA-256 指纹提取服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppPairingInfoService {

    public static final String ENV_TLS_CERT_SHA256 = "FORTUNEBOOT_TLS_CERT_SHA256";
    private static final Pattern HEX_64_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    private final Environment environment;

    public AppPairingInfoDTO getAppPairingInfo() {
        boolean sslEnabled = Boolean.parseBoolean(environment.getProperty("server.ssl.enabled", "false"));
        Integer localPort = environment.getProperty("local.server.port", Integer.class);
        int effectivePort = (localPort != null && localPort > 0)
                ? localPort
                : environment.getProperty("server.port", Integer.class, sslEnabled ? 8443 : 8080);

        String fingerprint = null;
        String source = "NONE";

        if (sslEnabled) {
            String keyStoreLocation = environment.getProperty("server.ssl.key-store");
            if (StrUtil.isNotBlank(keyStoreLocation)) {
                fingerprint = tryExtractFromKeyStore(
                        keyStoreLocation.trim(),
                        environment.getProperty("server.ssl.key-store-type", KeyStore.getDefaultType()),
                        environment.getProperty("server.ssl.key-store-password", ""),
                        environment.getProperty("server.ssl.key-alias")
                );
                if (fingerprint != null) {
                    source = "JVM_KEYSTORE";
                }
            }

            if (fingerprint == null) {
                String pemCertLocation = environment.getProperty("server.ssl.certificate");
                if (StrUtil.isNotBlank(pemCertLocation)) {
                    fingerprint = tryExtractFromPemCertificate(pemCertLocation.trim());
                    if (fingerprint != null) {
                        source = "JVM_PEM_CERT";
                    }
                }
            }
        }

        if (fingerprint == null) {
            String envFp = environment.getProperty(ENV_TLS_CERT_SHA256);
            if (StrUtil.isBlank(envFp)) {
                envFp = System.getenv(ENV_TLS_CERT_SHA256);
            }
            String normalizedEnvFp = normalizeAndValidate64Hex(envFp);
            if (normalizedEnvFp != null) {
                fingerprint = normalizedEnvFp;
                source = "ENV_SHA256";
            }
        }

        boolean tlsActive = sslEnabled || fingerprint != null;
        String oob8 = fingerprint != null ? fingerprint.substring(56).toUpperCase(Locale.ROOT) : null;
        String pairingUri = fingerprint != null
                ? FortuneTlsPinningAuditor.buildPairingUri(fingerprint, effectivePort)
                : null;

        return AppPairingInfoDTO.builder()
                .tlsActive(tlsActive)
                .serverPort(effectivePort)
                .fingerprintSource(source)
                .certSha256Fingerprint(fingerprint)
                .oob8(oob8)
                .pairingUri(pairingUri)
                .build();
    }

    public String tryExtractFromKeyStore(String keyStoreLocation,
                                         String keyStoreType,
                                         String keyStorePassword,
                                         String keyAlias) {
        try {
            KeyStore ks = KeyStore.getInstance(StrUtil.isBlank(keyStoreType) ? "PKCS12" : keyStoreType.trim());
            char[] pwdChars = keyStorePassword != null ? keyStorePassword.toCharArray() : new char[0];
            try (InputStream in = openResourceStream(keyStoreLocation)) {
                ks.load(in, pwdChars);
            }

            Certificate cert = null;
            if (StrUtil.isNotBlank(keyAlias) && ks.containsAlias(keyAlias.trim())) {
                cert = ks.getCertificate(keyAlias.trim());
            }
            if (cert == null) {
                Enumeration<String> aliases = ks.aliases();
                while (aliases.hasMoreElements()) {
                    String alias = aliases.nextElement();
                    Certificate candidate = ks.getCertificate(alias);
                    if (candidate instanceof X509Certificate) {
                        cert = candidate;
                        break;
                    }
                }
            }
            if (cert instanceof X509Certificate x509) {
                return FortuneTlsPinningAuditor.computeCertificateDerSha256Hex(x509);
            }
        } catch (Exception e) {
            log.warn("[TLS-PAIRING] 从 server.ssl.key-store 提取 X.509 证书指纹失败: {}", e.getMessage());
        }
        return null;
    }

    public String tryExtractFromPemCertificate(String pemLocation) {
        try {
            Path path = resolveFilePath(pemLocation);
            if (path != null && Files.isRegularFile(path)) {
                return FortuneTlsPinningAuditor.computeCertificateDerSha256Hex(path);
            }
        } catch (Exception e) {
            log.warn("[TLS-PAIRING] 从 server.ssl.certificate 提取 X.509 证书指纹失败: {}", e.getMessage());
        }
        return null;
    }

    public static String normalizeAndValidate64Hex(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        String cleaned = raw.trim()
                .replace(":", "")
                .replace("-", "")
                .replace(" ", "")
                .toLowerCase(Locale.ROOT);
        return HEX_64_PATTERN.matcher(cleaned).matches() ? cleaned : null;
    }

    private InputStream openResourceStream(String location) throws Exception {
        if (location.startsWith(ResourceUtils.CLASSPATH_URL_PREFIX)) {
            return ResourceUtils.getURL(location).openStream();
        }
        Path path = resolveFilePath(location);
        return Files.newInputStream(path);
    }

    private Path resolveFilePath(String location) throws Exception {
        if (location.startsWith(ResourceUtils.FILE_URL_PREFIX)) {
            try {
                return ResourceUtils.getFile(location).toPath().toAbsolutePath().normalize();
            } catch (Exception ignored) {
                return Paths.get(location.substring(ResourceUtils.FILE_URL_PREFIX.length())).toAbsolutePath().normalize();
            }
        }
        return Paths.get(location).toAbsolutePath().normalize();
    }
}
