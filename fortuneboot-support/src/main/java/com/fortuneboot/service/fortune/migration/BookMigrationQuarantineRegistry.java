package com.fortuneboot.service.fortune.migration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * M0-S5 账本迁移隔离区内存注册表。
 * <p>
 * 线程安全缓存各 {@code bookId} 当前未解决（{@code resolved = 0}）且源账单未逻辑删除（{@code fortune_bill.deleted = 0}）、
 * {@code book_converted_amount IS NULL} 的 {@code MISSING_FX_RATE} 隔离笔数，供 {@code BillStatisticsVo} 与 {@code DashboardVo} 高频零额外锁开销读取。
 */
@Slf4j
@Component
public class BookMigrationQuarantineRegistry {

    public static final String TABLE_QUARANTINE = "fortune_migration_quarantine";
    public static final String SOURCE_TABLE_BILL = "fortune_bill";
    public static final String REASON_MISSING_FX_RATE = "MISSING_FX_RATE";
    public static final String REASON_UNPARSEABLE_DATETIME = "UNPARSEABLE_DATETIME";

    private final ConcurrentHashMap<Long, Integer> fxQuarantinedCountByBookId = new ConcurrentHashMap<>();

    private final DataSource dataSource;

    @Autowired
    public BookMigrationQuarantineRegistry(@Autowired(required = false) DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public BookMigrationQuarantineRegistry() {
        this.dataSource = null;
    }

    /**
     * 获取指定账本当前未解决的跨币种缺汇率隔离流水笔数。
     */
    public int getFxQuarantinedCount(Long bookId) {
        if (bookId == null) {
            return 0;
        }
        return Math.max(0, fxQuarantinedCountByBookId.getOrDefault(bookId, 0));
    }

    /**
     * 直接更新内存中指定账本的缺汇率隔离计数。
     */
    public void updateBookCount(Long bookId, int count) {
        if (bookId == null) {
            return;
        }
        if (count <= 0) {
            fxQuarantinedCountByBookId.remove(bookId);
        } else {
            fxQuarantinedCountByBookId.put(bookId, count);
        }
    }

    /**
     * 从数据库全量刷新各账本未解决且未删除的 MISSING_FX_RATE 隔离笔数。
     */
    public void refreshAll() {
        if (this.dataSource == null) {
            return;
        }
        refreshAll(this.dataSource);
    }

    /**
     * 从指定数据源全量刷新各账本未解决且未删除的 MISSING_FX_RATE 隔离笔数。
     */
    public void refreshAll(DataSource targetDataSource) {
        if (targetDataSource == null) {
            return;
        }
        try (Connection conn = targetDataSource.getConnection()) {
            refreshAllOnConnection(conn);
        } catch (SQLException e) {
            log.debug("[M0-S5 隔离注册表] 刷新全量隔离计数跳过或失败: {}", e.getMessage());
        }
    }

    /**
     * 在既有数据库连接上全量刷新各账本未解决且未删除的 MISSING_FX_RATE 隔离笔数。
     */
    public void refreshAllOnConnection(Connection conn) throws SQLException {
        if (!hasQuarantineAndBillTables(conn)) {
            fxQuarantinedCountByBookId.clear();
            return;
        }
        String sql = """
                SELECT b.book_id, COUNT(*) AS cnt
                FROM fortune_migration_quarantine q
                INNER JOIN fortune_bill b ON b.bill_id = q.record_pk
                WHERE q.source_table = 'fortune_bill'
                  AND q.reason_code = 'MISSING_FX_RATE'
                  AND q.resolved = 0
                  AND b.deleted = 0
                  AND b.book_converted_amount IS NULL
                  AND b.book_id IS NOT NULL
                GROUP BY b.book_id
                """;
        Map<Long, Integer> latest = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long bookId = rs.getLong(1);
                int cnt = rs.getInt(2);
                if (!rs.wasNull() && cnt > 0) {
                    latest.put(bookId, cnt);
                }
            }
        }
        latest.forEach(fxQuarantinedCountByBookId::put);
        Set<Long> staleKeys = Set.copyOf(fxQuarantinedCountByBookId.keySet());
        for (Long existingKey : staleKeys) {
            if (!latest.containsKey(existingKey)) {
                fxQuarantinedCountByBookId.remove(existingKey);
            }
        }
    }

    /**
     * 从数据库收敛并刷新单个账本未解决且未删除的 MISSING_FX_RATE 隔离笔数（支持流水改账户或删除后的即时自愈）。
     */
    public int refreshBook(Long bookId) {
        if (bookId == null || this.dataSource == null) {
            return 0;
        }
        try (Connection conn = this.dataSource.getConnection()) {
            if (!hasQuarantineAndBillTables(conn)) {
                fxQuarantinedCountByBookId.remove(bookId);
                return 0;
            }
            String resolveHealedSql = """
                    UPDATE fortune_migration_quarantine
                    SET resolved = 1
                    WHERE source_table = 'fortune_bill'
                      AND reason_code = 'MISSING_FX_RATE'
                      AND resolved = 0
                      AND book_id = ?
                      AND EXISTS (
                          SELECT 1 FROM fortune_bill b
                          WHERE b.bill_id = fortune_migration_quarantine.record_pk
                            AND (b.deleted <> 0 OR b.book_converted_amount IS NOT NULL)
                      )
                    """;
            try (PreparedStatement healPs = conn.prepareStatement(resolveHealedSql)) {
                healPs.setLong(1, bookId);
                healPs.executeUpdate();
            }
            String sql = """
                    SELECT COUNT(*)
                    FROM fortune_migration_quarantine q
                    INNER JOIN fortune_bill b ON b.bill_id = q.record_pk
                    WHERE q.source_table = 'fortune_bill'
                      AND q.reason_code = 'MISSING_FX_RATE'
                      AND q.resolved = 0
                      AND b.deleted = 0
                      AND b.book_converted_amount IS NULL
                      AND b.book_id = ?
                    """;
            int count = 0;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, bookId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        count = rs.getInt(1);
                    }
                }
            }
            updateBookCount(bookId, count);
            return Math.max(0, count);
        } catch (SQLException e) {
            log.debug("[M0-S5 隔离注册表] 刷新单账本隔离计数失败, bookId={}: {}", bookId, e.getMessage());
            return getFxQuarantinedCount(bookId);
        }
    }

    private boolean hasQuarantineAndBillTables(Connection conn) {
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String catalog = conn.getCatalog();
            return tableExists(meta, catalog, TABLE_QUARANTINE) && tableExists(meta, catalog, SOURCE_TABLE_BILL);
        } catch (SQLException e) {
            return false;
        }
    }

    private boolean tableExists(DatabaseMetaData meta, String catalog, String tableName) throws SQLException {
        try (ResultSet rs = meta.getTables(catalog, null, tableName, new String[]{"TABLE"})) {
            if (rs.next()) {
                return true;
            }
        }
        try (ResultSet rs = meta.getTables(catalog, null, tableName.toUpperCase(), new String[]{"TABLE"})) {
            return rs.next();
        }
    }
}
