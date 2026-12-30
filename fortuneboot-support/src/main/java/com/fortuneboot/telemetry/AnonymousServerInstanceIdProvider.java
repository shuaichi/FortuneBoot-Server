package com.fortuneboot.telemetry;

import com.fortuneboot.common.config.FortuneBootConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 跨容器重建持久化的匿名服务端实例标识提供器（零 SQL 变更、零反射、GraalVM 25 Native Image 兼容）。
 * <p>
 * 【工程约束 / 防误报】：
 * 1. 优先复用现有文件/头像持久化根目录（{@code fortuneboot.profile} / {@code fortuneboot.file-base-dir} / 回退 {@code ./data}）
 *    读写隐藏文件 {@code .fortune-instance-id}，保证容器升级或重建挂载同一数据卷时 {@code installId} 恒定不变；
 * 2. 若容器根文件系统与挂载目录均完全只读，自动通过原生只读 JDBC 查询最早一条内置初始化记录特征（或实例盐值），
 *    经单向 SHA-256 派生符合 RFC 4122 规范的确定性 UUID 并缓存于内存：全程 0 建表、0 数据库写入、绝不经过 MyBatis-Plus，
 *    因此 100% 不会触发 {@code CustomMetaObjectHandler}；
 * 3. 严格遵守内网静默铁律：任何 IO 或探测异常仅在 {@code log.isTraceEnabled()} 下打 trace，严禁输出 INFO/WARN/ERROR/DEBUG。
 */
@Slf4j
@Component
public class AnonymousServerInstanceIdProvider {

    public static final String INSTANCE_ID_FILE_NAME = ".fortune-instance-id";

    private static final String FALLBACK_NAMESPACE_SALT = "fortuneboot:server:anonymous-instance-id:v1";

    private static final Pattern CANONICAL_UUID_PATTERN = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");

    private final Environment environment;
    private final DataSource dataSource;
    private final Path explicitStorageDir;

    private final Object lock = new Object();
    private volatile String cachedInstanceId;

    @Autowired
    public AnonymousServerInstanceIdProvider(
            @Autowired(required = false) Environment environment,
            @Autowired(required = false) DataSource dataSource) {
        this.environment = environment;
        this.dataSource = dataSource;
        this.explicitStorageDir = null;
    }

    public AnonymousServerInstanceIdProvider(Path explicitStorageDir, DataSource dataSource) {
        this.environment = null;
        this.dataSource = dataSource;
        this.explicitStorageDir = explicitStorageDir;
    }

    /**
     * 获取当前服务端实例的匿名小写 RFC 4122 UUID（线程安全且进程内幂等缓存）。
     */
    public String getInstanceId() {
        String current = this.cachedInstanceId;
        if (current != null) {
            return current;
        }
        synchronized (this.lock) {
            if (this.cachedInstanceId == null) {
                this.cachedInstanceId = resolveOrCreateInstanceId();
            }
            return this.cachedInstanceId;
        }
    }

    public static boolean isValidUuid(String candidate) {
        if (candidate == null || candidate.length() != 36) {
            return false;
        }
        return CANONICAL_UUID_PATTERN.matcher(candidate).matches();
    }

    Path resolveStorageDirectory() {
        if (this.explicitStorageDir != null) {
            return this.explicitStorageDir.toAbsolutePath().normalize();
        }
        if (this.environment != null) {
            String profileDir = trimToNull(this.environment.getProperty("fortuneboot.profile"));
            if (profileDir != null) {
                return Paths.get(profileDir).toAbsolutePath().normalize();
            }
            String fileBaseDirProp = trimToNull(this.environment.getProperty("fortuneboot.file-base-dir"));
            if (fileBaseDirProp != null) {
                return Paths.get(fileBaseDirProp).toAbsolutePath().normalize();
            }
        }
        String rawRoot = trimToNull(FortuneBootConfig.getRawRootBaseDir());
        if (rawRoot != null) {
            return Paths.get(rawRoot).toAbsolutePath().normalize();
        }
        String fileBaseDir = trimToNull(FortuneBootConfig.getFileBaseDir());
        if (fileBaseDir != null) {
            return Paths.get(fileBaseDir).toAbsolutePath().normalize();
        }
        if (this.environment != null) {
            String sqlitePath = trimToNull(this.environment.getProperty("db.sqlite.path"));
            if (sqlitePath != null) {
                Path parent = Paths.get(sqlitePath).toAbsolutePath().normalize().getParent();
                if (parent != null) {
                    return parent;
                }
            }
        }
        return Paths.get("./data").toAbsolutePath().normalize();
    }

    private String resolveOrCreateInstanceId() {
        Path storageDir = resolveStorageDirectory();
        Path idFile = storageDir.resolve(INSTANCE_ID_FILE_NAME);

        // 1. 优先读取已持久化的 .fortune-instance-id
        String existing = readExistingUuidSafely(idFile);
        if (existing != null) {
            return existing;
        }

        // 2. 首次生成标准小写随机 UUID 并尝试持久化写入
        String generated = UUID.randomUUID().toString().toLowerCase(Locale.ROOT);
        String persisted = tryPersistUuid(storageDir, idFile, generated);
        if (persisted != null) {
            return persisted;
        }

        // 3. 文件系统完全只读时，基于数据库最早内置初始化记录特征（或固定实例盐值）单向 SHA-256 派生确定性 RFC 4122 UUID
        return deriveDeterministicFallbackUuid(storageDir);
    }

    private String readExistingUuidSafely(Path idFile) {
        try {
            if (Files.isRegularFile(idFile, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(idFile)) {
                String content = Files.readString(idFile, StandardCharsets.UTF_8)
                        .trim()
                        .toLowerCase(Locale.ROOT);
                if (isValidUuid(content)) {
                    if (log.isTraceEnabled()) {
                        log.trace("Loaded persisted anonymous server instance id from {}", idFile);
                    }
                    return content;
                }
            }
        } catch (Throwable t) {
            if (log.isTraceEnabled()) {
                log.trace("Unable to read anonymous server instance id file {}: {}", idFile, t.getMessage());
            }
        }
        return null;
    }

    private String tryPersistUuid(Path storageDir, Path idFile, String generatedUuid) {
        try {
            if (Files.exists(storageDir, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(storageDir)) {
                return null;
            }
            if (!Files.exists(storageDir, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectories(storageDir);
            }
            if (Files.exists(idFile, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(idFile)) {
                return null;
            }

            byte[] payload = (generatedUuid + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
            try {
                Files.write(idFile, payload, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                tightenOwnerPermissionsQuietly(idFile);
                return generatedUuid;
            } catch (FileAlreadyExistsException alreadyExists) {
                // 并发创建或历史损坏文件：若已存在合法 UUID 则直接复用以保持幂等，否则原子覆盖修复
                String concurrentValid = readExistingUuidSafely(idFile);
                if (concurrentValid != null) {
                    return concurrentValid;
                }
                overwriteAtomically(storageDir, idFile, payload);
                tightenOwnerPermissionsQuietly(idFile);
                return generatedUuid;
            }
        } catch (Throwable t) {
            if (log.isTraceEnabled()) {
                log.trace("Read-only or unwritable directory {}, falling back to deterministic in-memory UUID: {}",
                        storageDir, t.getMessage());
            }
            return null;
        }
    }

    private void overwriteAtomically(Path storageDir, Path idFile, byte[] payload) throws IOException {
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile(storageDir, ".fortune-instance-id-", ".tmp");
            Files.write(tempFile, payload, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            tightenOwnerPermissionsQuietly(tempFile);
            try {
                Files.move(tempFile, idFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tempFile, idFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException tempFailed) {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // ignore cleanup failure
                }
            }
            Files.write(idFile, payload,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        }
    }

    private void tightenOwnerPermissionsQuietly(Path path) {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, perms);
        } catch (Throwable ignored) {
            // 非 POSIX 或受限文件系统静默忽略
        }
    }

    private String deriveDeterministicFallbackUuid(Path storageDir) {
        String dbSeed = probeEarliestDatabaseSeedFeature();
        String seedMaterial;
        if (dbSeed != null) {
            seedMaterial = FALLBACK_NAMESPACE_SALT + "|db|" + dbSeed;
        } else {
            String sqlitePath = this.environment != null
                    ? trimToNull(this.environment.getProperty("db.sqlite.path"))
                    : null;
            String rsaPub = trimToNull(FortuneBootConfig.getRsaPublicKey());
            seedMaterial = FALLBACK_NAMESPACE_SALT
                    + "|salt|" + storageDir
                    + "|" + (sqlitePath != null ? sqlitePath : "")
                    + "|" + (rsaPub != null ? rsaPub : "");
        }
        return deriveRfc4122UuidFromSha256(seedMaterial);
    }

    /**
     * 通过原生只读 JDBC 提取数据库最早一条初始化特征，绝对不写库、不建表、不触发 MyBatis-Plus 拦截器。
     */
    private String probeEarliestDatabaseSeedFeature() {
        if (this.dataSource == null) {
            return null;
        }
        String[] candidateQueries = new String[]{
                "SELECT version, script, installed_on FROM flyway_schema_history ORDER BY installed_rank ASC LIMIT 1",
                "SELECT user_id, create_time FROM sys_user ORDER BY user_id ASC LIMIT 1",
                "SELECT config_id, config_key, create_time FROM sys_config ORDER BY config_id ASC LIMIT 1"
        };
        try (Connection conn = this.dataSource.getConnection()) {
            for (int i = 0; i < candidateQueries.length; i++) {
                String feature = executeSingleRowSeedQueryQuietly(conn, i, candidateQueries[i]);
                if (feature != null) {
                    return feature;
                }
            }
        } catch (Throwable t) {
            if (log.isTraceEnabled()) {
                log.trace("Skip DB seed probing for deterministic instance id: {}", t.getMessage());
            }
        }
        return null;
    }

    private String executeSingleRowSeedQueryQuietly(Connection conn, int queryIndex, String sql) {
        try (Statement stmt = conn.createStatement()) {
            try {
                stmt.setQueryTimeout(2);
            } catch (Throwable ignored) {
                // 部分驱动不支持 queryTimeout，静默忽略
            }
            try (ResultSet rs = stmt.executeQuery(sql)) {
                if (!rs.next()) {
                    return null;
                }
                int colCount = rs.getMetaData().getColumnCount();
                StringBuilder sb = new StringBuilder("q").append(queryIndex);
                for (int col = 1; col <= colCount; col++) {
                    String val = rs.getString(col);
                    sb.append('|').append(val != null ? val.trim() : "");
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 基于 SHA-256 摘要前 128 bit 构造符合 RFC 4122 规范的确定性小写 UUID 字符串。
     * <p>
     * 【工程约束 / 防误报】将 version 位置为 0x40（UUID v4 格式兼容位）且 variant 位置为 RFC 4122 IETF 0x80（10xx），
     * 既满足确定性哈希派生要求，又能 100% 兼容 FortuneBoot-Hub 端严格 UUID v4 / RFC 4122 格式校验器。
     */
    static String deriveRfc4122UuidFromSha256(String seed) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(seed.getBytes(StandardCharsets.UTF_8));
            hash[6] = (byte) ((hash[6] & 0x0f) | 0x40);
            hash[8] = (byte) ((hash[8] & 0x3f) | 0x80);

            long msb = 0L;
            long lsb = 0L;
            for (int i = 0; i < 8; i++) {
                msb = (msb << 8) | (hash[i] & 0xffL);
            }
            for (int i = 8; i < 16; i++) {
                lsb = (lsb << 8) | (hash[i] & 0xffL);
            }
            return new UUID(msb, lsb).toString().toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            // SHA-256 为所有标准 JVM / GraalVM 必选算法；极端理论兜底仍不抛异常
            return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8))
                    .toString()
                    .toLowerCase(Locale.ROOT);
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
