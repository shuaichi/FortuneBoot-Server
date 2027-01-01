package com.fortuneboot.audit;

import com.fortuneboot.infrastructure.config.FlywayConfiguration;
import org.flywaydb.core.Flyway;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.lang.reflect.Method;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.9.2 Flyway 历史已发版脚本 0 字节漂移、Druid WallFilter 零单行注释、
 * 存量库升级（含 menu_id=98 被占用冲突场景）自动补挂「存单管理」菜单与角色授权及二次幂等门禁测试。
 */
@DisplayName("v1.9.2 Flyway 历史脚本 0 漂移与存量升级存单菜单/角色授权幂等补挂门禁")
class FortuneV192FlywayMenuAndChecksumGateTest {

    private static final String V190_MYSQL_SHA256 =
            "881f69e149737137a4f370cbfacbeae68acebbc2278e69374d3b46ec4bbf5558";
    private static final long V190_MYSQL_BYTES = 15333L;

    private static final String V190_SQLITE_SHA256 =
            "9ed538cd6f75b09111c46368f0648aa32fa2e064d87854a773b19adafd391464";
    private static final long V190_SQLITE_BYTES = 11332L;

    private static final String V191_MYSQL_SHA256 =
            "82ecbe486e8b501696523e6a156f764d95badb6271db9e305c86172079569b21";
    private static final long V191_MYSQL_BYTES = 1568L;

    private static final String V191_SQLITE_SHA256 =
            "64900a9c618312bd8939d316dc0cdcb9275bb3cd34305eb73e42a11f0c418f1a";
    private static final long V191_SQLITE_BYTES = 1410L;

    private static final List<String> EXPECTED_DEPOSIT_PERMISSIONS = List.of(
            "fortune:deposit:query",
            "fortune:deposit:add",
            "fortune:deposit:edit",
            "fortune:deposit:remove",
            "fortune:deposit:confirm",
            "fortune:deposit:withdraw",
            "fortune:deposit:export"
    );

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("已发版 6 个 V1.9.0 / V1.9.1 SQL 脚本字节长度与 SHA-256 100% 零漂移，且 V1.9.2 与 fortune-all.sql 严禁任何 -- 或 /* 注释")
    void sixReleasedSqlFilesZeroByteDriftAndV192ScriptsZeroComments() throws Exception {
        Path repoRoot = resolveRepoRoot();

        assertFileBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.0__upgrade_v1_9_0.sql"),
                V190_MYSQL_BYTES, V190_MYSQL_SHA256);
        assertFileBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.0__upgrade_v1_9_0.sql"),
                V190_SQLITE_BYTES, V190_SQLITE_SHA256);
        assertFileBytesAndSha256(
                repoRoot.resolve("sql/fortune-update-v1.9.0.sql"),
                V190_MYSQL_BYTES, V190_MYSQL_SHA256);

        assertFileBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.1__upgrade_v1_9_1.sql"),
                V191_MYSQL_BYTES, V191_MYSQL_SHA256);
        assertFileBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.1__upgrade_v1_9_1.sql"),
                V191_SQLITE_BYTES, V191_SQLITE_SHA256);
        assertFileBytesAndSha256(
                repoRoot.resolve("sql/fortune-update-v1.9.1.sql"),
                V191_MYSQL_BYTES, V191_MYSQL_SHA256);

        Path mysqlV192 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.2__upgrade_v1_9_2.sql");
        Path sqliteV192 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.2__upgrade_v1_9_2.sql");
        Path manualUpdateV192 = repoRoot.resolve("sql/fortune-update-v1.9.2.sql");
        Path fortuneAllSql = repoRoot.resolve("sql/fortune-all.sql");

        for (Path sqlFile : List.of(mysqlV192, sqliteV192, manualUpdateV192, fortuneAllSql)) {
            assertThat(sqlFile).exists();
            String content = Files.readString(sqlFile, StandardCharsets.UTF_8);
            assertThat(content)
                    .as("%s 必须适配 Druid WallFilter (commentAllow=false)，严禁出现任何 -- 单行注释或 /* 块注释", sqlFile)
                    .doesNotContain("--")
                    .doesNotContain("/*")
                    .doesNotContain("*/");
        }

        assertThat(Files.readString(manualUpdateV192, StandardCharsets.UTF_8))
                .as("sql/fortune-update-v1.9.2.sql 必须与 MySQL V1.9.2 Flyway 增量脚本保持 1:1 完全一致")
                .isEqualTo(Files.readString(mysqlV192, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("真实存量库升级（含 menu_id=98 被自定义菜单占用 + 存量自定义角色）：自动防冲突补挂存单管理菜单、7 项子按钮及角色授权，且二次执行 100% 幂等")
    void legacyDatabaseMissingDepositMenuWithOccupiedId98UpgradesIdempotentlyAndGrantsRoles() throws Exception {
        Path dbFile = tempDir.resolve("fortuneboot-v191-to-v192-legacy.db");
        String jdbcUrl = "jdbc:sqlite:" + dbFile.toAbsolutePath();

        // 1. 先模拟存量库迁移至 V1.9.1
        Flyway.configure()
                .dataSource(jdbcUrl, "", "")
                .locations("classpath:db/migration/sqlite")
                .target("1.9.1")
                .table("flyway_schema_history")
                .load()
                .migrate();

        // 2. 构造生产环境问题 2 复现现场：
        //    - menu_id = 98 已被用户自定义菜单占用，「存单管理」菜单完全缺失；
        //    - 新增一个拥有「账户管理 (menu_id=81)」但无「记账管理 (66)」与「存单管理」授权的自定义家庭成员角色 (role_id=10)
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM sys_role_menu WHERE menu_id = 98");
            stmt.execute("DELETE FROM sys_menu WHERE menu_id = 98 OR router_name = 'FortuneDeposit'");
            stmt.execute("INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, "
                    + "permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) "
                    + "VALUES (98, '家庭自定义外链', 1, 'CustomLink98', 0, '/custom/link98', 0, '', "
                    + "'{\"title\":\"家庭自定义外链\"}', 1, '', 1, '2026-12-01 00:00:00', 1, '2026-12-01 00:00:00', 0)");
            stmt.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope, status, "
                    + "allow_register, is_admin, deleted) VALUES (10, '家庭记账员', 'family_actor', 5, 5, 1, 0, 0, 0)");
            stmt.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, 81)");
        }

        // 3. 启动生产同款 FlywayConfiguration 执行 v1.9.2 增量迁移
        FlywayConfiguration flywayConfiguration = new FlywayConfiguration();
        try (Connection rawConn = DriverManager.getConnection(jdbcUrl)) {
            SingleConnectionDataSource ds = new SingleConnectionDataSource(rawConn, true);
            flywayConfiguration.flyway(ds, "sqlite", true);

            assertThat(queryMigrationSuccess(rawConn, "1.9.0")).isTrue();
            assertThat(queryMigrationSuccess(rawConn, "1.9.1")).isTrue();
            assertThat(queryMigrationSuccess(rawConn, "1.9.2")).isTrue();

            // 用户原先占用 menu_id=98 的自定义菜单完好无损
            assertThat(querySingleString(rawConn, "SELECT router_name FROM sys_menu WHERE menu_id = 98"))
                    .isEqualTo("CustomLink98");

            // 「存单管理」已自动避开冲突分配新主键并挂载在「记账管理 (66)」下
            Long depositMenuId = querySingleLong(rawConn,
                    "SELECT menu_id FROM sys_menu WHERE router_name = 'FortuneDeposit' AND path = '/fortune/deposit/index' AND deleted = 0 AND status = 1");
            assertThat(depositMenuId).isNotNull().isGreaterThan(98L);
            assertThat(querySingleLong(rawConn,
                    "SELECT parent_id FROM sys_menu WHERE menu_id = " + depositMenuId)).isEqualTo(66L);

            // 7 项子按钮权限全部创建且挂载在真实 depositMenuId 下
            for (String perm : EXPECTED_DEPOSIT_PERMISSIONS) {
                Long btnMenuId = querySingleLong(rawConn,
                        "SELECT menu_id FROM sys_menu WHERE permission = '" + perm + "' AND is_button = 1 AND deleted = 0 AND parent_id = " + depositMenuId);
                assertThat(btnMenuId)
                        .as("子按钮权限 %s 应成功挂载到存单管理菜单下", perm)
                        .isNotNull();
            }

            // admin(1)、common(2) 以及拥有「账户管理」的自定义角色(10) 均自动获得父目录(66)、存单主菜单与全部 7 项子按钮授权
            for (long roleId : List.of(1L, 2L, 10L)) {
                assertThat(hasRoleMenu(rawConn, roleId, 66L))
                        .as("角色 %s 应具备父目录『记账管理』授权", roleId).isTrue();
                assertThat(hasRoleMenu(rawConn, roleId, depositMenuId))
                        .as("角色 %s 应自动获得『存单管理』菜单授权", roleId).isTrue();
                long grantedBtnCount = querySingleLong(rawConn,
                        "SELECT COUNT(1) FROM sys_role_menu rm INNER JOIN sys_menu m ON m.menu_id = rm.menu_id "
                                + "WHERE rm.role_id = " + roleId + " AND m.parent_id = " + depositMenuId + " AND m.is_button = 1");
                assertThat(grantedBtnCount)
                        .as("角色 %s 应自动获得全部 7 项存单子按钮授权", roleId)
                        .isEqualTo(7L);
            }

            // 4. 在同一数据库上完整重放第 2 次 V1.9.2 脚本，验证 100% 幂等、零重复插入、零主键冲突
            long menuCountBeforeReplay = querySingleLong(rawConn, "SELECT COUNT(1) FROM sys_menu");
            long roleMenuCountBeforeReplay = querySingleLong(rawConn, "SELECT COUNT(1) FROM sys_role_menu");
            replaySqliteV192Script(rawConn);
            assertThat(querySingleLong(rawConn, "SELECT COUNT(1) FROM sys_menu")).isEqualTo(menuCountBeforeReplay);
            assertThat(querySingleLong(rawConn, "SELECT COUNT(1) FROM sys_role_menu")).isEqualTo(roleMenuCountBeforeReplay);
        }

        // 5. 验证无 flyway_schema_history 手工老库的基线自动探测（缺授权 -> "1.9.1" 自动补执行 V1.9.2；完整 -> "1.9.2"）
        Method detectBaseline = FlywayConfiguration.class.getDeclaredMethod(
                "detectBaselineVersion", javax.sql.DataSource.class, String.class);
        detectBaseline.setAccessible(true);

        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             Statement stmt = conn.createStatement()) {
            SingleConnectionDataSource ds = new SingleConnectionDataSource(conn, true);

            // 5a. 完整包含 V1.9.3 退款列的手工库 -> 识别为 "1.9.3"；移除 V1.9.3 列后的纯 V1.9.2 手工库 -> 识别为 "1.9.2"
            stmt.execute("DROP TABLE flyway_schema_history");
            assertThat(detectBaseline.invoke(flywayConfiguration, ds, "sqlite")).isEqualTo("1.9.3");
            stmt.execute("DROP INDEX IF EXISTS idx_fortune_bill_refund_of");
            stmt.execute("ALTER TABLE fortune_bill DROP COLUMN refund_of_bill_id");
            stmt.execute("ALTER TABLE fortune_bill DROP COLUMN refunded_amount");
            assertThat(detectBaseline.invoke(flywayConfiguration, ds, "sqlite")).isEqualTo("1.9.2");

            // 5b. 含有 sys_user_avatar 但缺失 common 角色存单菜单授权的手工 v1.9.1 库 -> 识别为 "1.9.1" 并自动执行 V1.9.2 修复
            stmt.execute("DELETE FROM sys_role_menu WHERE role_id = 2 AND menu_id IN "
                    + "(SELECT menu_id FROM sys_menu WHERE router_name = 'FortuneDeposit')");
            assertThat(detectBaseline.invoke(flywayConfiguration, ds, "sqlite")).isEqualTo("1.9.1");

            flywayConfiguration.flyway(ds, "sqlite", true);
            assertThat(queryMigrationSuccess(conn, "1.9.2")).isTrue();
            Long repairedDepositId = querySingleLong(conn,
                    "SELECT menu_id FROM sys_menu WHERE router_name = 'FortuneDeposit' AND deleted = 0");
            assertThat(hasRoleMenu(conn, 2L, repairedDepositId)).isTrue();
        }
    }

    private static void replaySqliteV192Script(Connection conn) {
        ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/migration/sqlite/V1.9.2__upgrade_v1_9_2.sql"));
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
                .as("%s 字节长度严禁发生哪怕 1 字节漂移", file)
                .isEqualTo(expectedBytes);
        String actualSha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        assertThat(actualSha256)
                .as("%s SHA-256 必须与已发版基线 100%% 一致", file)
                .isEqualTo(expectedSha256);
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

    private static boolean hasRoleMenu(Connection conn, long roleId, long menuId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM sys_role_menu WHERE role_id = ? AND menu_id = ?")) {
            ps.setLong(1, roleId);
            ps.setLong(2, menuId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static Long querySingleLong(Connection conn, String sql) throws Exception {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : null;
        }
    }

    private static String querySingleString(Connection conn, String sql) throws Exception {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }
}
