package com.fortuneboot.common.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Properties;
import java.util.Set;

/**
 * 本地化自托管密钥引导器（GraalVM Native Image / AOT 零反射兼容）。
 * <p>
 * 优先级：
 * 1. 显式环境变量 / 配置文件注入（TOKEN_SECRET / RSA_PRIVATE_KEY / RSA_PUBLIC_KEY）最高优先；
 * 2. 一键零配置启动（如 docker run -v fortuneboot-data:/data）时，首次启动自动生成高强度随机密钥，
 *    并持久化到数据卷目录下的 .fortuneboot-secrets.properties（权限 0600），保证每台自托管实例密钥唯一且容器重启/升级后会话不失效；
 * 3. 若文件系统只读或显式关闭持久化（如单元测试），自动降级为本次进程内随机密钥，绝不阻塞启动。
 */
@Slf4j
public final class LocalSecretBootstrap {

    private static final String KEY_TOKEN_SECRET = "token.secret";
    private static final String KEY_RSA_PRIVATE = "rsa.privateKey";
    private static final String KEY_RSA_PUBLIC = "rsa.publicKey";
    private static final String DEFAULT_SECRET_FILENAME = ".fortuneboot-secrets.properties";
    private static final Object LOCK = new Object();

    private static SecretBundle cachedBundle;

    public record SecretBundle(String tokenSecret, String rsaPrivateKey, String rsaPublicKey, boolean persisted) {
    }

    private LocalSecretBootstrap() {
    }

    public static SecretBundle resolveOrGenerate(String configuredSecretFile,
                                                 String sqliteDbPath,
                                                 boolean persistEnabled) {
        synchronized (LOCK) {
            if (!persistEnabled) {
                if (cachedBundle == null || cachedBundle.persisted()) {
                    cachedBundle = generateInMemoryBundle();
                }
                return cachedBundle;
            }

            Path secretPath = resolveSecretFilePath(configuredSecretFile, sqliteDbPath);
            Properties props = new Properties();
            boolean loadedFromFile = false;
            if (Files.isRegularFile(secretPath)) {
                try (InputStream in = Files.newInputStream(secretPath)) {
                    props.load(in);
                    loadedFromFile = true;
                } catch (IOException e) {
                    log.warn("读取本地密钥文件 {} 失败，将重新生成密钥: {}", secretPath, e.getMessage());
                }
            }

            String tokenSecret = trimToNull(props.getProperty(KEY_TOKEN_SECRET));
            String rsaPrivate = trimToNull(props.getProperty(KEY_RSA_PRIVATE));
            String rsaPublic = trimToNull(props.getProperty(KEY_RSA_PUBLIC));
            boolean mutated = false;

            if (tokenSecret == null) {
                tokenSecret = generateRandomTokenSecret();
                props.setProperty(KEY_TOKEN_SECRET, tokenSecret);
                mutated = true;
            }
            if (rsaPrivate == null || rsaPublic == null) {
                String[] rsaPair = generateRsaKeyPair();
                rsaPrivate = rsaPair[0];
                rsaPublic = rsaPair[1];
                props.setProperty(KEY_RSA_PRIVATE, rsaPrivate);
                props.setProperty(KEY_RSA_PUBLIC, rsaPublic);
                mutated = true;
            }

            boolean persisted = loadedFromFile && !mutated;
            if (mutated) {
                persisted = persistAtomically(secretPath, props);
            }
            cachedBundle = new SecretBundle(tokenSecret, rsaPrivate, rsaPublic, persisted);
            return cachedBundle;
        }
    }

    /**
     * 计算 X.509 RSA 公钥 DER Base64 的 64 位小写十六进制 SHA-256 摘要（支持清理空白与可选 PEM 头尾；严禁传入或打印任何私钥内容）。
     */
    public static String computeRsaPublicKeySha256Hex(String base64PublicKey) {
        if (base64PublicKey == null || base64PublicKey.isBlank()) {
            throw new IllegalArgumentException("RSA 公钥内容不能为空");
        }
        String cleaned = stripPemArmorAndWhitespace(base64PublicKey);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("清理 PEM 头尾后的 RSA 公钥内容为空");
        }
        byte[] derBytes = Base64.getDecoder().decode(cleaned);
        if (derBytes.length == 0) {
            throw new IllegalArgumentException("RSA 公钥 DER Base64 解码结果为空");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(derBytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("初始化 SHA-256 MessageDigest 失败", e);
        }
    }

    private static String stripPemArmorAndWhitespace(String input) {
        String s = input;
        while (true) {
            int start = s.indexOf("-----BEGIN ");
            if (start < 0) {
                break;
            }
            int end = s.indexOf("-----", start + 11);
            if (end < 0) {
                break;
            }
            s = s.substring(0, start) + s.substring(end + 5);
        }
        while (true) {
            int start = s.indexOf("-----END ");
            if (start < 0) {
                break;
            }
            int end = s.indexOf("-----", start + 9);
            if (end < 0) {
                break;
            }
            s = s.substring(0, start) + s.substring(end + 5);
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Path resolveSecretFilePath(String configuredSecretFile, String sqliteDbPath) {
        String custom = trimToNull(configuredSecretFile);
        if (custom != null) {
            return Path.of(custom).toAbsolutePath().normalize();
        }
        String dbPath = trimToNull(sqliteDbPath);
        if (dbPath != null) {
            Path parent = Path.of(dbPath).toAbsolutePath().normalize().getParent();
            if (parent != null) {
                return parent.resolve(DEFAULT_SECRET_FILENAME);
            }
        }
        return Path.of("./data", DEFAULT_SECRET_FILENAME).toAbsolutePath().normalize();
    }

    private static boolean persistAtomically(Path secretPath, Properties props) {
        try {
            Path parent = secretPath.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            Path tempFile = Files.createTempFile(
                    parent != null ? parent : Path.of("."),
                    ".fortuneboot-secrets-",
                    ".tmp");
            tightenOwnerOnlyPermissions(tempFile);
            try (OutputStream out = Files.newOutputStream(tempFile)) {
                props.store(out, "Auto-generated by FortuneBoot for zero-config self-hosted deployment. Keep private.");
            }
            try {
                Files.move(tempFile, secretPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tempFile, secretPath, StandardCopyOption.REPLACE_EXISTING);
            }
            tightenOwnerOnlyPermissions(secretPath);
            log.info("已自动初始化并持久化本地实例专属密钥文件: {}", secretPath);
            return true;
        } catch (IOException e) {
            log.warn("无法写入本地密钥文件 {}（已自动降级为进程内临时随机密钥，容器重启后旧会话将失效）: {}",
                    secretPath, e.getMessage());
            return false;
        }
    }

    private static void tightenOwnerOnlyPermissions(Path path) {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows 或非 POSIX 文件系统忽略权限位设置
        }
    }

    private static SecretBundle generateInMemoryBundle() {
        String[] rsa = generateRsaKeyPair();
        return new SecretBundle(generateRandomTokenSecret(), rsa[0], rsa[1], false);
    }

    private static final class SecureRandomHolder {
        private static final SecureRandom INSTANCE = new SecureRandom();
    }

    private static String generateRandomTokenSecret() {
        byte[] randomBytes = new byte[64];
        SecureRandomHolder.INSTANCE.nextBytes(randomBytes);
        return Base64.getEncoder().encodeToString(randomBytes);
    }

    private static String[] generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return new String[]{
                    Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()),
                    Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())
            };
        } catch (Exception e) {
            throw new IllegalStateException("初始化 2048 位 RSA 密钥对失败", e);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
