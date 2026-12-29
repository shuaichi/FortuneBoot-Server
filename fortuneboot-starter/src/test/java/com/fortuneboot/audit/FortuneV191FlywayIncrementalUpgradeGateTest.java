package com.fortuneboot.audit;

import com.fortuneboot.infrastructure.config.FlywayConfiguration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.9.0 -> v1.9.1 Flyway CRC32 Checksum 零漂移与真实连续增量升级防炸门禁测试。
 * <p>
 * 【工程约束 / 防误报】：
 * v1.9.0 已正式对外发布并写入存量自托管用户数据库的 flyway_schema_history；
 * 任何对 V1.9.0__upgrade_v1_9_0.sql 的 1 字节改动都会引发存量库启动期 FlywayValidateException 崩溃。
 * 本测试硬锁定已发版 1.9.0 SQL 文件字节长度与 SHA-256 摘要，并在真实 SQLite 库上验证 V1.5.0..V1.9.0 -> V1.9.1 连续升级。
 */
@DisplayName("v1.9.1 Flyway 存量库 V1.9.0 Checksum 零漂移与 V1.9.0 -> V1.9.1 真实连续增量升级门禁")
class FortuneV191FlywayIncrementalUpgradeGateTest {

    private static final String V190_MYSQL_SHA256 =
            "881f69e149737137a4f370cbfacbeae68acebbc2278e69374d3b46ec4bbf5558";
    private static final long V190_MYSQL_BYTES = 15333L;

    private static final String V190_SQLITE_SHA256 =
            "9ed538cd6f75b09111c46368f0648aa32fa2e064d87854a773b19adafd391464";
    private static final long V190_SQLITE_BYTES = 11332L;

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("已发版 3 个 1.9.0 SQL 脚本字节长度与 SHA-256 100% 锁定零漂移，且 3 个 1.9.1 新增脚本严禁出现 -- 单行注释")
    void releasedV190ScriptsByteIdenticalAndV191ScriptsFreeOfLineComments() throws Exception {
        Path repoRoot = resolveRepoRoot();

        Path mysqlV190 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.0__upgrade_v1_9_0.sql");
        Path sqliteV190 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.0__upgrade_v1_9_0.sql");
        Path manualUpdateV190 = repoRoot.resolve("sql/fortune-update-v1.9.0.sql");

        assertFileBytesAndSha256(mysqlV190, V190_MYSQL_BYTES, V190_MYSQL_SHA256);
        assertFileBytesAndSha256(sqliteV190, V190_SQLITE_BYTES, V190_SQLITE_SHA256);
        assertFileBytesAndSha256(manualUpdateV190, V190_MYSQL_BYTES, V190_MYSQL_SHA256);

        Path mysqlV191 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.1__upgrade_v1_9_1.sql");
        Path sqliteV191 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.1__upgrade_v1_9_1.sql");
        Path manualUpdateV191 = repoRoot.resolve("sql/fortune-update-v1.9.1.sql");

        for (Path v191File : new Path[]{mysqlV191, sqliteV191, manualUpdateV191}) {
            assertThat(v191File).exists();
            String content = Files.readString(v191File, StandardCharsets.UTF_8);
            assertThat(content)
                    .as("%s 必须包含 sys_user_avatar 建表语句与两条 sys.avatar.* 参数且严禁出现 -- 单行注释（防 Druid WallFilter 拦截）",
                            v191File.getFileName())
                    .contains("sys_user_avatar")
                    .contains("sys.avatar.storageMode")
                    .contains("sys.avatar.diskSubDir")
                    .doesNotContain("--");
        }
    }

    @Test
    @DisplayName("真实 SQLite 存量库连续升级模拟：先迁移至 V1.9.0 锁定 Checksum，再升级至 V1.9.1 零校验报错且头像表与参数完整可用")
    void continuousUpgradeFromV190ToV191PreservesChecksumAndCreatesAvatarSchema() throws Exception {
        Path dbFile = tempDir.resolve("fortuneboot-v190-to-v191-upgrade.db");
        String jdbcUrl = "jdbc:sqlite:" + dbFile.toAbsolutePath();

        // 第一阶段：模拟已部署 v1.9.0 的存量生产数据库（仅执行 V1.5.0 .. V1.9.0）
        Flyway flywayV190 = Flyway.configure()
                .dataSource(jdbcUrl, "", "")
                .locations("classpath:db/migration/sqlite")
                .target("1.9.0")
                .validateOnMigrate(true)
                .table("flyway_schema_history")
                .load();
        MigrateResult v190Result = flywayV190.migrate();
        assertThat(v190Result.migrationsExecuted).isEqualTo(9);

        Integer lockedV190Checksum;
        try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
            lockedV190Checksum = queryChecksum(conn, "1.9.0");
            assertThat(lockedV190Checksum).isNotNull();
            assertThat(tableExists(conn, "fortune_deposit")).isTrue();
            assertThat(tableExists(conn, "sys_user_avatar"))
                    .as("纯 v1.9.0 存量库在升级前不应存在 sys_user_avatar 表")
                    .isFalse();
        }

        // 第二阶段：使用生产同款 FlywayConfiguration 执行 v1.9.1 启动迁移（validateOnMigrate=true 强校验历史 CRC32）
        FlywayConfiguration flywayConfiguration = new FlywayConfiguration();
        try (Connection rawConn = DriverManager.getConnection(jdbcUrl)) {
            SingleConnectionDataSource ds = new SingleConnectionDataSource(rawConn, true);
            Flyway upgradedFlyway = flywayConfiguration.flyway(ds, "sqlite", true);
            upgradedFlyway.validate();

            // 1. V1.9.0 Checksum 保持恒定零报错，且 V1.9.1 已成功记录到 flyway_schema_history
            assertThat(queryChecksum(rawConn, "1.9.0")).isEqualTo(lockedV190Checksum);
            assertThat(queryMigrationSuccess(rawConn, "1.9.1")).isTrue();

            // 2. sys_user_avatar 表真实建表成功且可正常读写 BLOB
            assertThat(tableExists(rawConn, "sys_user_avatar")).isTrue();
            byte[] avatarBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
            try (PreparedStatement ps = rawConn.prepareStatement(
                    "INSERT INTO sys_user_avatar (file_name, user_id, content_type, file_size, sha256, file_data, create_time) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, "u1_upgrade_probe.png");
                ps.setLong(2, 1L);
                ps.setString(3, "image/png");
                ps.setLong(4, avatarBytes.length);
                ps.setString(5, "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
                ps.setBytes(6, avatarBytes);
                ps.setString(7, "2026-12-29 12:00:00");
                assertThat(ps.executeUpdate()).isEqualTo(1);
            }
            try (PreparedStatement ps = rawConn.prepareStatement(
                    "SELECT file_data, content_type FROM sys_user_avatar WHERE file_name = ?")) {
                ps.setString(1, "u1_upgrade_probe.png");
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBytes(1)).isEqualTo(avatarBytes);
                    assertThat(rs.getString(2)).isEqualTo("image/png");
                }
            }

            // 3. 两条 sys.avatar.* 默认配置项已准确幂等写入 sys_config
            assertThat(querySysConfigValue(rawConn, "sys.avatar.storageMode")).isEqualTo("DATABASE");
            assertThat(querySysConfigValue(rawConn, "sys.avatar.diskSubDir")).isEqualTo("attachment/avatar");
        }

        // 第三阶段：无 flyway_schema_history 的手工建库基线探测门禁（V1.9.0 手工库必须识别为 1.9.0 并继续执行 V1.9.1）
        Path manualDbFile = tempDir.resolve("fortuneboot-manual-v190-baseline.db");
        String manualJdbcUrl = "jdbc:sqlite:" + manualDbFile.toAbsolutePath();
        Flyway.configure()
                .dataSource(manualJdbcUrl, "", "")
                .locations("classpath:db/migration/sqlite")
                .target("1.9.0")
                .table("flyway_schema_history")
                .load()
                .migrate();
        try (Connection conn = DriverManager.getConnection(manualJdbcUrl);
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE flyway_schema_history");
            SingleConnectionDataSource ds = new SingleConnectionDataSource(conn, true);
            flywayConfiguration.flyway(ds, "sqlite", true);
            assertThat(tableExists(conn, "sys_user_avatar"))
                    .as("无 flyway_schema_history 的手工 v1.9.0 库应自动 baseline 至 1.9.0 并补齐 V1.9.1 sys_user_avatar 表")
                    .isTrue();
            assertThat(queryMigrationSuccess(conn, "1.9.1")).isTrue();
        }
    }

    private static Path resolveRepoRoot() {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && (!Files.exists(root.resolve("pom.xml")) || !Files.exists(root.resolve("sql")))) {
            root = root.getParent();
        }
        assertThat(root).as("未能定位 FortuneBoot-Server 仓库根目录").isNotNull();
        return root;
    }

    private static void assertFileBytesAndSha256(Path file, long expectedBytes, String expectedSha256) throws Exception {
        assertThat(file).exists();
        byte[] raw = Files.readAllBytes(file);
        assertThat((long) raw.length)
                .as("%s 字节长度严禁发生任何偏移", file)
                .isEqualTo(expectedBytes);
        String actualSha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        assertThat(actualSha256)
                .as("%s SHA-256 必须与 v1.9.0 正式发版基线 100%% 一致", file)
                .isEqualTo(expectedSha256);
    }

    private static Integer queryChecksum(Connection conn, String version) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT checksum FROM flyway_schema_history WHERE version = ? AND success = 1")) {
            ps.setString(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    private static boolean queryMigrationSuccess(Connection conn, String version) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT success FROM flyway_schema_history WHERE version = ?")) {
            ps.setString(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }

    private static boolean tableExists(Connection conn, String tableName) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            ps.setString(1, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static String querySysConfigValue(Connection conn, String configKey) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT config_value FROM sys_config WHERE config_key = ? AND deleted = 0")) {
            ps.setString(1, configKey);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}
