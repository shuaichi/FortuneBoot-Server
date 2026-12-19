package com.fortuneboot.service.fortune.deposit;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T-01 迁移验收：SQLite 库从 V1.8.1 自动升级到 V1.9.0，
 * 新表/新列/索引齐备，历史账单数据不变，重复迁移 no-op。
 */
@DisplayName("存单V1.9.0迁移")
class DepositMigrationTest {

    private static final String TARGET_VERSION = "1.9.0";

    @Test
    @DisplayName("SQLite: V1.8.1→V1.9.0 只执行一个迁移，三表+列+索引齐备，重复迁移no-op")
    void sqliteMigration_addsDepositSchema_andKeepsHistory() throws Exception {
        Path dbFile = Files.createTempFile("deposit-v190-sqlite-", ".db");
        try {
            String url = "jdbc:sqlite:" + dbFile.toAbsolutePath();

            // 先迁移到 V1.8.1（本地库当前版本）
            MigrateResult base = flyway(url, "1.8.1").migrate();
            assertThat(base.migrationsExecuted).as("应先完整迁移到V1.8.1").isPositive();

            // 塞入一条历史流水，验证升级不改历史
            try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
                s.executeUpdate("insert into fortune_book (book_id, group_id, book_name, default_currency, enable, deleted)"
                        + " values (901, 901, '迁移测试账本', 'CNY', 1, 0)");
                s.executeUpdate("insert into fortune_bill (bill_id, book_id, title, trade_time, account_id, amount,"
                        + " converted_amount, bill_type, confirm, include, recycle_bin, remark, deleted)"
                        + " values (901, 901, '历史流水', '2026-09-01 10:00:00', 1, 800.0000, 800.0000, 2, 1, 1, 0, '', 0)");
            }

            // 升级到 V1.9.0
            MigrateResult result = flyway(url, TARGET_VERSION).migrate();
            assertThat(result.migrationsExecuted).as("V1.9.0应只执行一个迁移").isEqualTo(1);

            try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
                // 三张新表存在
                assertThat(tableExists(s, "fortune_deposit")).isTrue();
                assertThat(tableExists(s, "fortune_deposit_installment")).isTrue();
                assertThat(tableExists(s, "fortune_deposit_extra")).isTrue();
                // fortune_bill.deposit_id 列存在
                assertThat(columnExists(s, "fortune_bill", "deposit_id")).isTrue();
                // 历史流水金额不变
                try (ResultSet rs = s.executeQuery("select amount from fortune_bill where bill_id = 901")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBigDecimal("amount")).isEqualByComparingTo(new BigDecimal("800.0000"));
                }
                // 索引存在
                assertThat(indexExists(s, "idx_deposit_book_status")).isTrue();
                assertThat(indexExists(s, "idx_deposit_installment_deposit_seq")).isTrue();
                assertThat(indexExists(s, "idx_deposit_installment_status_due")).isTrue();
                assertThat(indexExists(s, "idx_fortune_bill_deposit")).isTrue();
            }

            // 重复迁移 no-op
            MigrateResult noop = flyway(url, TARGET_VERSION).migrate();
            assertThat(noop.migrationsExecuted).as("重复迁移应为no-op").isZero();
        } finally {
            Files.deleteIfExists(dbFile);
            Files.deleteIfExists(resolveSibling(dbFile, "-wal"));
            Files.deleteIfExists(resolveSibling(dbFile, "-shm"));
        }
    }

    @Test
    @DisplayName("SQLite: 全新空库一次 migrate 到 V1.9.0 成功")
    void freshSqliteMigratesToV190() throws Exception {
        Path dbFile = Files.createTempFile("deposit-fresh-sqlite-", ".db");
        try {
            String url = "jdbc:sqlite:" + dbFile.toAbsolutePath();
            MigrateResult result = flyway(url, null).migrate();
            assertThat(result.migrationsExecuted).isPositive();
            try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
                assertThat(tableExists(s, "fortune_deposit")).isTrue();
                assertThat(tableExists(s, "fortune_deposit_installment")).isTrue();
                assertThat(tableExists(s, "fortune_deposit_extra")).isTrue();
                // V1.9.1：存单管理菜单入口（menu_id=98, parent=66, path 对应页面文件）
                try (ResultSet rs = s.executeQuery("select menu_name, parent_id, path, router_name, deleted"
                        + " from sys_menu where menu_id = 98")) {
                    assertThat(rs.next()).as("V1.9.1 应插入存单管理菜单").isTrue();
                    assertThat(rs.getString("menu_name")).isEqualTo("存单管理");
                    assertThat(rs.getInt("parent_id")).isEqualTo(66);
                    assertThat(rs.getString("path")).isEqualTo("/fortune/deposit/index");
                    assertThat(rs.getString("router_name")).isEqualTo("FortuneDeposit");
                    assertThat(rs.getInt("deleted")).isZero();
                }
            }
        } finally {
            Files.deleteIfExists(dbFile);
            Files.deleteIfExists(resolveSibling(dbFile, "-wal"));
            Files.deleteIfExists(resolveSibling(dbFile, "-shm"));
        }
    }

    private Flyway flyway(String url, String target) {
        var config = Flyway.configure()
                .dataSource(url, "", "")
                .locations("classpath:db/migration/sqlite")
                .baselineOnMigrate(true)
                .validateOnMigrate(true)
                .outOfOrder(false);
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    private boolean tableExists(Statement s, String table) throws Exception {
        try (ResultSet rs = s.executeQuery("select count(*) from sqlite_master where type='table' and name='"
                + table.toLowerCase(Locale.ROOT) + "'")) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }

    private boolean columnExists(Statement s, String table, String column) throws Exception {
        try (ResultSet rs = s.executeQuery("pragma table_info(" + table + ")")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean indexExists(Statement s, String index) throws Exception {
        try (ResultSet rs = s.executeQuery("select count(*) from sqlite_master where type='index' and name='" + index + "'")) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }

    private Path resolveSibling(Path file, String suffix) {
        return file.resolveSibling(file.getFileName() + suffix);
    }
}
