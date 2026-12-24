package com.fortuneboot.service.fortune.migration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * M0-S5 双库升级前物理备份与恢复对账校验器。
 * <p>
 * 1. SQLite：通过 {@code VACUUM INTO} 生成在线一致性物理快照，随后打开备份库连接校验
 * {@code PRAGMA integrity_check}（首行严格为 {@code "ok"}）、{@code PRAGMA foreign_key_check}（0 行违规），
 * 并核对源库与备份库核心账务表（{@code fortune_book}、{@code fortune_account}、{@code fortune_bill}）行数、金额总和与确定性 SHA-256 摘要一致。
 * <p>
 * 2. MySQL / 通用 JDBC：在同一事务快照下采集核心账务表行数、金额总和、{@code book_converted_amount} 非空行数与行级确定性 SHA-256 摘要，
 * 支持升级前后或备份恢复演练的 {@link #verifyRestoredDigestEquals(LedgerSnapshotDigest, LedgerSnapshotDigest)} 精确对账断言。
 */
@Slf4j
@Component
public class FortuneDatabaseBackupVerifier {

    private final DataSource dataSource;

    @Autowired
    public FortuneDatabaseBackupVerifier(@Autowired(required = false) DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public FortuneDatabaseBackupVerifier() {
        this.dataSource = null;
    }

    /**
     * 核心账务快照对账摘要（双库通用）
     */
    public record LedgerSnapshotDigest(
            long activeBookCount,
            long activeAccountCount,
            BigDecimal totalAccountBalance,
            long activeBillCount,
            BigDecimal totalBillAmount,
            long nonNullBookConvertedCount,
            BigDecimal totalBookConvertedAmount,
            String sha256Hex
    ) {
    }

    /**
     * SQLite 在线快照备份与完整性对账回执
     */
    public record SqliteBackupVerificationResult(
            Path backupFile,
            String integrityCheckResult,
            int foreignKeyViolationCount,
            LedgerSnapshotDigest sourceDigest,
            LedgerSnapshotDigest backupDigest
    ) {
    }

    /**
     * 使用默认注入的数据源执行 SQLite 在线快照备份与完整性对账。
     */
    public SqliteBackupVerificationResult backupAndVerifySqlite(Path backupFile) throws SQLException, IOException {
        if (this.dataSource == null) {
            throw new IllegalStateException("FortuneDatabaseBackupVerifier 未注入 DataSource，请调用传入 DataSource 或 Connection 的重载方法");
        }
        return backupAndVerifySqlite(this.dataSource, backupFile);
    }

    /**
     * 使用指定数据源执行 SQLite 在线快照备份与完整性对账。
     */
    public SqliteBackupVerificationResult backupAndVerifySqlite(DataSource targetDataSource, Path backupFile)
            throws SQLException, IOException {
        Objects.requireNonNull(targetDataSource, "DataSource 不能为空");
        try (Connection conn = targetDataSource.getConnection()) {
            return backupAndVerifySqlite(conn, backupFile);
        }
    }

    /**
     * 在给定 SQLite 连接上执行在线一致性快照备份并校验完整性与账务数据对账。
     */
    public SqliteBackupVerificationResult backupAndVerifySqlite(Connection conn, Path backupFile)
            throws SQLException, IOException {
        Objects.requireNonNull(conn, "SQLite Connection 不能为空");
        Objects.requireNonNull(backupFile, "备份目标路径 backupFile 不能为空");

        Path normalizedTarget = backupFile.toAbsolutePath().normalize();
        Path parent = normalizedTarget.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        // VACUUM INTO 要求目标文件事先不存在，若存在残留旧临时文件则先安全清理
        Files.deleteIfExists(normalizedTarget);

        // 【工程约束 / 防误报】：VACUUM INTO 必须在非显式事务（autoCommit=true）下运行以生成一致性物理快照
        boolean previousAutoCommit = conn.getAutoCommit();
        if (!previousAutoCommit) {
            conn.commit();
            conn.setAutoCommit(true);
        }
        LedgerSnapshotDigest sourceDigest;
        try {
            sourceDigest = captureLedgerSnapshotDigestOnConnection(conn);
            String escapedPath = normalizedTarget.toString().replace("'", "''");
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("VACUUM INTO '" + escapedPath + "'");
            }
        } finally {
            if (!previousAutoCommit) {
                conn.setAutoCommit(false);
            }
        }

        if (!Files.exists(normalizedTarget) || Files.size(normalizedTarget) <= 0L) {
            throw new IllegalStateException("SQLite VACUUM INTO 执行后备份文件不存在或为空: " + normalizedTarget);
        }

        String backupJdbcUrl = "jdbc:sqlite:" + normalizedTarget;
        try (Connection backupConn = DriverManager.getConnection(backupJdbcUrl)) {
            String integrityStatus = verifySqliteIntegrityCheck(backupConn);
            int fkViolations = verifySqliteForeignKeyCheck(backupConn);
            LedgerSnapshotDigest backupDigest = captureLedgerSnapshotDigestOnConnection(backupConn);
            verifyRestoredDigestEquals(sourceDigest, backupDigest);
            log.info("[M0-S5 备份校验] SQLite 在线快照备份与对账通过, backupFile={}, books={}, accounts={}, bills={}, sha256={}",
                    normalizedTarget.getFileName(),
                    backupDigest.activeBookCount(),
                    backupDigest.activeAccountCount(),
                    backupDigest.activeBillCount(),
                    backupDigest.sha256Hex());
            return new SqliteBackupVerificationResult(normalizedTarget, integrityStatus, fkViolations, sourceDigest, backupDigest);
        }
    }

    /**
     * 使用默认注入数据源采集核心账务逻辑快照摘要（支持 MySQL / SQLite / 通用 JDBC）。
     */
    public LedgerSnapshotDigest captureLedgerSnapshotDigest() throws SQLException {
        if (this.dataSource == null) {
            throw new IllegalStateException("FortuneDatabaseBackupVerifier 未注入 DataSource");
        }
        return captureLedgerSnapshotDigest(this.dataSource);
    }

    /**
     * 在同一一致性事务快照下采集核心账务逻辑快照摘要（支持 MySQL / SQLite / 通用 JDBC）。
     */
    public LedgerSnapshotDigest captureLedgerSnapshotDigest(DataSource targetDataSource) throws SQLException {
        Objects.requireNonNull(targetDataSource, "DataSource 不能为空");
        try (Connection conn = targetDataSource.getConnection()) {
            boolean previousAutoCommit = conn.getAutoCommit();
            try {
                if (previousAutoCommit) {
                    conn.setAutoCommit(false);
                }
                LedgerSnapshotDigest digest = captureLedgerSnapshotDigestOnConnection(conn);
                if (previousAutoCommit) {
                    conn.commit();
                }
                return digest;
            } catch (SQLException e) {
                if (previousAutoCommit) {
                    try {
                        conn.rollback();
                    } catch (SQLException ignored) {
                    }
                }
                throw e;
            } finally {
                if (previousAutoCommit) {
                    try {
                        conn.setAutoCommit(true);
                    } catch (SQLException ignored) {
                    }
                }
            }
        }
    }

    /**
     * 校验备份恢复前后的账务快照摘要完全一致，任一指标或 SHA-256 漂移立即抛出异常阻断门禁。
     */
    public void verifyRestoredDigestEquals(LedgerSnapshotDigest expected, LedgerSnapshotDigest actual) {
        Objects.requireNonNull(expected, "基准账务快照摘要 expected 不能为空");
        Objects.requireNonNull(actual, "待核验账务快照摘要 actual 不能为空");

        List<String> mismatches = new ArrayList<>();
        if (expected.activeBookCount() != actual.activeBookCount()) {
            mismatches.add("activeBookCount(" + expected.activeBookCount() + " != " + actual.activeBookCount() + ")");
        }
        if (expected.activeAccountCount() != actual.activeAccountCount()) {
            mismatches.add("activeAccountCount(" + expected.activeAccountCount() + " != " + actual.activeAccountCount() + ")");
        }
        if (expected.totalAccountBalance().compareTo(actual.totalAccountBalance()) != 0) {
            mismatches.add("totalAccountBalance(" + expected.totalAccountBalance() + " != " + actual.totalAccountBalance() + ")");
        }
        if (expected.activeBillCount() != actual.activeBillCount()) {
            mismatches.add("activeBillCount(" + expected.activeBillCount() + " != " + actual.activeBillCount() + ")");
        }
        if (expected.totalBillAmount().compareTo(actual.totalBillAmount()) != 0) {
            mismatches.add("totalBillAmount(" + expected.totalBillAmount() + " != " + actual.totalBillAmount() + ")");
        }
        if (expected.nonNullBookConvertedCount() != actual.nonNullBookConvertedCount()) {
            mismatches.add("nonNullBookConvertedCount(" + expected.nonNullBookConvertedCount() + " != " + actual.nonNullBookConvertedCount() + ")");
        }
        if (expected.totalBookConvertedAmount().compareTo(actual.totalBookConvertedAmount()) != 0) {
            mismatches.add("totalBookConvertedAmount(" + expected.totalBookConvertedAmount() + " != " + actual.totalBookConvertedAmount() + ")");
        }
        if (!Objects.equals(expected.sha256Hex(), actual.sha256Hex())) {
            mismatches.add("sha256Hex(" + expected.sha256Hex() + " != " + actual.sha256Hex() + ")");
        }
        if (!mismatches.isEmpty()) {
            throw new IllegalStateException("M0-S5 账务备份恢复对账不一致: " + String.join(", ", mismatches));
        }
    }

    private String verifySqliteIntegrityCheck(Connection backupConn) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (Statement stmt = backupConn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA integrity_check")) {
            while (rs.next()) {
                String val = rs.getString(1);
                if (val != null) {
                    lines.add(val.trim());
                }
            }
        }
        if (lines.isEmpty() || !"ok".equalsIgnoreCase(lines.get(0)) || lines.size() > 1) {
            throw new IllegalStateException("SQLite 备份库 PRAGMA integrity_check 未通过: " + lines);
        }
        return lines.get(0);
    }

    private int verifySqliteForeignKeyCheck(Connection backupConn) throws SQLException {
        List<String> violations = new ArrayList<>();
        try (Statement stmt = backupConn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA foreign_key_check")) {
            while (rs.next()) {
                violations.add(rs.getString(1) + "#rowid=" + rs.getString(2) + "->" + rs.getString(3));
            }
        }
        if (!violations.isEmpty()) {
            throw new IllegalStateException("SQLite 备份库 PRAGMA foreign_key_check 检出外键违规: " + violations);
        }
        return 0;
    }

    private LedgerSnapshotDigest captureLedgerSnapshotDigestOnConnection(Connection conn) throws SQLException {
        long activeBookCount = 0L;
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM fortune_book WHERE deleted = 0");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                activeBookCount = rs.getLong(1);
            }
        }

        long activeAccountCount = 0L;
        BigDecimal totalAccountBalance = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*), COALESCE(SUM(balance), 0) FROM fortune_account WHERE deleted = 0");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                activeAccountCount = rs.getLong(1);
                totalAccountBalance = normalizeScale4(rs.getBigDecimal(2));
            }
        }

        long activeBillCount = 0L;
        BigDecimal totalBillAmount = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        long nonNullBookConvertedCount = 0L;
        BigDecimal totalBookConvertedAmount = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*), COALESCE(SUM(amount), 0), COUNT(book_converted_amount), COALESCE(SUM(book_converted_amount), 0) "
                        + "FROM fortune_bill WHERE deleted = 0");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                activeBillCount = rs.getLong(1);
                totalBillAmount = normalizeScale4(rs.getBigDecimal(2));
                nonNullBookConvertedCount = rs.getLong(3);
                totalBookConvertedAmount = normalizeScale4(rs.getBigDecimal(4));
            }
        }

        MessageDigest md = newSha256();
        feedLine(md, "SUMMARY|books=" + activeBookCount
                + "|accounts=" + activeAccountCount
                + "|balance=" + canonicalDecimal(totalAccountBalance)
                + "|bills=" + activeBillCount
                + "|amount=" + canonicalDecimal(totalBillAmount)
                + "|nonNullBookConv=" + nonNullBookConvertedCount
                + "|bookConv=" + canonicalDecimal(totalBookConvertedAmount));

        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT book_id, group_id, default_currency, enable, recycle_bin "
                        + "FROM fortune_book WHERE deleted = 0 ORDER BY book_id ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                feedLine(md, "BOOK|" + rs.getLong(1) + "|" + rs.getLong(2) + "|"
                        + safeTrimUpper(rs.getString(3)) + "|" + rs.getInt(4) + "|" + rs.getInt(5));
            }
        }

        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT account_id, group_id, currency_code, balance, initial_balance, enable, recycle_bin "
                        + "FROM fortune_account WHERE deleted = 0 ORDER BY account_id ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                feedLine(md, "ACCOUNT|" + rs.getLong(1) + "|" + rs.getLong(2) + "|"
                        + safeTrimUpper(rs.getString(3)) + "|"
                        + canonicalDecimal(rs.getBigDecimal(4)) + "|"
                        + canonicalDecimal(rs.getBigDecimal(5)) + "|"
                        + rs.getInt(6) + "|" + rs.getInt(7));
            }
        }

        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT bill_id, book_id, account_id, to_account_id, bill_type, amount, converted_amount, book_converted_amount, confirm, include, recycle_bin "
                        + "FROM fortune_bill WHERE deleted = 0 ORDER BY bill_id ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                feedLine(md, "BILL|" + rs.getLong(1) + "|" + rs.getLong(2) + "|"
                        + nullableLong(rs, 3) + "|" + nullableLong(rs, 4) + "|" + nullableInt(rs, 5) + "|"
                        + canonicalNullableDecimal(rs.getBigDecimal(6)) + "|"
                        + canonicalNullableDecimal(rs.getBigDecimal(7)) + "|"
                        + canonicalNullableDecimal(rs.getBigDecimal(8)) + "|"
                        + rs.getInt(9) + "|" + rs.getInt(10) + "|" + rs.getInt(11));
            }
        }

        String sha256Hex = HexFormat.of().formatHex(md.digest());
        return new LedgerSnapshotDigest(
                activeBookCount,
                activeAccountCount,
                totalAccountBalance,
                activeBillCount,
                totalBillAmount,
                nonNullBookConvertedCount,
                totalBookConvertedAmount,
                sha256Hex
        );
    }

    private static BigDecimal normalizeScale4(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    private static String canonicalDecimal(BigDecimal value) {
        BigDecimal scaled = normalizeScale4(value);
        if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return scaled.stripTrailingZeros().toPlainString();
    }

    private static String canonicalNullableDecimal(BigDecimal value) {
        return value == null ? "NULL" : canonicalDecimal(value);
    }

    private static String nullableLong(ResultSet rs, int idx) throws SQLException {
        long val = rs.getLong(idx);
        return rs.wasNull() ? "NULL" : Long.toString(val);
    }

    private static String nullableInt(ResultSet rs, int idx) throws SQLException {
        int val = rs.getInt(idx);
        return rs.wasNull() ? "NULL" : Integer.toString(val);
    }

    private static String safeTrimUpper(String val) {
        return val == null ? "" : val.trim().toUpperCase();
    }

    private static void feedLine(MessageDigest md, String line) {
        md.update(line.getBytes(StandardCharsets.UTF_8));
        md.update((byte) '\n');
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("初始化 SHA-256 失败", e);
        }
    }
}
