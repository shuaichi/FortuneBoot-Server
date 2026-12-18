package com.fortuneboot.service.fortune.deposit;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

/** 存单集成测试库与数据辅助。 */
public final class DepositTestSupport {

    /** 所有存单集成测试共享同一 SQLite 库，避免 Spring 上下文缓存与多库冲突。 */
    public static final Path SHARED_DATABASE = createDatabase("deposit-shared-");
    public static final String SHARED_URL = "jdbc:sqlite:" + SHARED_DATABASE.toAbsolutePath();

    private DepositTestSupport() {
    }

    public static Path createDatabase(String prefix) {
        try {
            Path database = Files.createTempFile(prefix, ".db");
            String url = "jdbc:sqlite:" + database.toAbsolutePath();
            Flyway.configure().dataSource(url, "", "")
                    .locations("classpath:db/migration/sqlite").load().migrate();
            return database;
        } catch (IOException e) {
            throw new IllegalStateException("无法创建SQLite测试库", e);
        }
    }

    public static void deleteDatabase(Path database) {
        try {
            Files.deleteIfExists(database);
            Files.deleteIfExists(Path.of(database + "-wal"));
            Files.deleteIfExists(Path.of(database + "-shm"));
        } catch (IOException ignored) {
        }
    }

    public static void cleanAllTables(JdbcTemplate jdbc) {
        jdbc.update("delete from fortune_deposit_installment");
        jdbc.update("delete from fortune_deposit_extra");
        jdbc.update("delete from fortune_deposit");
        jdbc.update("delete from fortune_bill_extra");
        jdbc.update("delete from fortune_category_relation");
        jdbc.update("delete from fortune_bill");
        jdbc.update("delete from fortune_balance_snapshot");
        jdbc.update("delete from fortune_category");
        jdbc.update("delete from fortune_book");
        jdbc.update("delete from fortune_account");
        jdbc.update("delete from fortune_group");
    }

    /** 建基础数据：分组900 / 账本901 / 银行卡1001(余额200000,可转出) / 卡1002。 */
    public static void insertFixture(JdbcTemplate jdbc) {
        jdbc.update("insert into fortune_group(group_id, group_name, default_currency, enable, default_book_id, remark, deleted)"
                + " values (900, '存单测试分组', 'CNY', 1, 901, '', 0)");
        jdbc.update("insert into fortune_book(book_id, group_id, book_name, default_currency, enable, deleted)"
                + " values (901, 900, '存单测试账本', 'CNY', 1, 0)");
        jdbc.update("insert into fortune_account(account_id, group_id, account_name, account_type, balance,"
                + " initial_balance, currency_code, enable, include, can_expense, can_income, can_transfer_in, can_transfer_out, deleted)"
                + " values (1001, 900, '银行卡A', 1, 200000.00, 200000.00, 'CNY', 1, 1, 1, 1, 1, 1, 0)");
        jdbc.update("insert into fortune_account(account_id, group_id, account_name, account_type, balance,"
                + " initial_balance, currency_code, enable, include, can_expense, can_income, can_transfer_in, can_transfer_out, deleted)"
                + " values (1002, 900, '银行卡B', 1, 50000.00, 50000.00, 'CNY', 1, 1, 1, 1, 1, 1, 0)");
    }

    public static BigDecimal balance(JdbcTemplate jdbc, Long accountId) {
        return jdbc.queryForObject("select balance from fortune_account where account_id = ?", BigDecimal.class, accountId);
    }

    public static Integer count(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
