package com.fortuneboot.service.fortune.migration;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.service.fortune.FortuneCurrencyValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * M0-S5 历史账务数据自愈迁移与多币种/时间归一化对账服务（幂等、可重入）。
 * <p>
 * 核心职责：
 * 1. 任务 A（T1~T8 历史时间格式归一化）：按服务端标准时区将文本态历史日期时间统一归一化为 {@code yyyy-MM-dd HH:mm:ss}，
 *    无法解析的脏字符串保留原值不抛异常，并幂等登记至 {@code fortune_migration_quarantine(UNPARSEABLE_DATETIME)}。
 * 2. 任务 B（策略对齐多币种回填与自愈）：严格对齐 {@code AbstractBillStrategy} 与 {@code TransferBillStrategy} 口径，
 *    修复缺失折算列及历史 V1.8.1 跨币种盲拷贝脏值；缺汇率有效流水置 {@code book_converted_amount = NULL} 并登记
 *    {@code MISSING_FX_RATE} 隔离，汇率补齐后重跑自动折算回填并翻转 {@code resolved = 1}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneM0S5LedgerMigrationService {

    private static final int MAX_RAW_VALUE_LEN = 512;

    private static final DateTimeFormatter CANONICAL_DT_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_MINUTE_DT_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_ISO_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private static final Pattern T1_EXACT_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$");
    private static final Pattern T2_MINUTE_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}$");
    private static final Pattern T3_ISO_LOCAL_PATTERN =
            Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})[Tt](\\d{2}:\\d{2})(?::(\\d{2})(?:\\.\\d{1,9})?)?$");
    private static final Pattern T4_ISO_OFFSET_PATTERN =
            Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})[Tt ](\\d{2}:\\d{2})(?::(\\d{2})(?:\\.\\d{1,9})?)?([Zz]|[+-]\\d{2}:\\d{2}|[+-]\\d{4}|[+-]\\d{2})$");
    private static final Pattern T5_FLEX_DATETIME_PATTERN =
            Pattern.compile("^(\\d{4})[/-](\\d{1,2})[/-](\\d{1,2})\\s+(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2})(?:\\.\\d{1,9})?)?$");
    private static final Pattern T6_PURE_DATE_PATTERN =
            Pattern.compile("^(\\d{4})[/-](\\d{1,2})[/-](\\d{1,2})$");
    private static final Pattern T7_EPOCH_SECONDS_PATTERN =
            Pattern.compile("^[1-9]\\d{9}$");
    private static final Pattern T7_EPOCH_MILLIS_PATTERN =
            Pattern.compile("^[1-9]\\d{12}$");
    private static final Pattern T8_FRACTIONAL_SPACE_DT_PATTERN =
            Pattern.compile("^(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})\\.\\d{1,9}$");

    private static final List<TableTimeSpec> TIME_NORMALIZATION_SPECS = List.of(
            new TableTimeSpec("fortune_bill", "bill_id", true, List.of("trade_time", "create_time", "update_time")),
            new TableTimeSpec("fortune_book", "book_id", true, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_account", "account_id", false, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_group", "group_id", false, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_category", "category_id", true, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_tag", "tag_id", true, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_payee", "payee_id", true, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_member", "member_id", true, List.of("create_time", "update_time")),
            new TableTimeSpec("fortune_finance_order", "order_id", true, List.of("submit_time", "close_time", "create_time", "update_time"))
    );

    private final DataSource dataSource;
    private final ApplicationScopeBo applicationScopeBo;
    private final BookMigrationQuarantineRegistry quarantineRegistry;

    /**
     * 【工程约束 / 防误报】使用可选注入兼容未扫描 common.config 包的轻量切片测试上下文（为空时安全回退默认时区 Asia/Shanghai）。
     */
    @Autowired(required = false)
    private FortuneBootConfig fortuneBootConfig;

    private final Object reconcileLock = new Object();

    public record ReconciliationSummary(
            int normalizedDateTimeCells,
            int quarantinedDateTimeCells,
            int backfilledFxBills,
            int quarantinedFxBills,
            int resolvedFxQuarantines
    ) {
    }

    public enum DateTimeParseStatus {
        SKIP_NULL,
        UNCHANGED_CANONICAL,
        NORMALIZED,
        UNPARSEABLE
    }

    public record DateTimeParseOutcome(DateTimeParseStatus status, String normalizedValue) {
    }

    private record TableTimeSpec(String tableName, String pkColumn, boolean hasBookId, List<String> timeColumns) {
    }

    private record CandidateBillRow(
            long billId,
            Long bookId,
            Integer billType,
            Long accountId,
            Long toAccountId,
            BigDecimal amount,
            BigDecimal convertedAmount,
            BigDecimal bookConvertedAmount,
            int deleted,
            String bookCurrency,
            boolean fromAccountExists,
            String fromAccountCurrency,
            boolean toAccountExists,
            String toAccountCurrency,
            boolean hasOpenFxQuarantine
    ) {
    }

    /**
     * 执行完整 M0-S5 迁移对账：T1~T8 历史时间归一化 + 策略对齐多币种回填 + 刷新内存隔离区注册表。
     */
    public ReconciliationSummary reconcileAll() {
        synchronized (reconcileLock) {
            try (Connection conn = dataSource.getConnection()) {
                if (!hasRequiredTables(conn)) {
                    return new ReconciliationSummary(0, 0, 0, 0, 0);
                }
                boolean prevAutoCommit = conn.getAutoCommit();
                try {
                    if (prevAutoCommit) {
                        conn.setAutoCommit(false);
                    }
                    ZoneId serverZone = resolveServerZone();
                    int[] timeStats = runDateTimeNormalization(conn, serverZone);
                    int[] fxStats = runMultiCurrencyBackfill(conn);
                    quarantineRegistry.refreshAllOnConnection(conn);
                    if (prevAutoCommit) {
                        conn.commit();
                    }
                    ReconciliationSummary summary = new ReconciliationSummary(
                            timeStats[0], timeStats[1], fxStats[0], fxStats[1], fxStats[2]);
                    log.info("[M0-S5 迁移对账] 完成全量幂等对账: normalizedTimeCells={}, quarantinedTimeCells={}, backfilledFxBills={}, openQuarantinedFxBills={}, resolvedFxQuarantines={}",
                            summary.normalizedDateTimeCells(),
                            summary.quarantinedDateTimeCells(),
                            summary.backfilledFxBills(),
                            summary.quarantinedFxBills(),
                            summary.resolvedFxQuarantines());
                    return summary;
                } catch (Exception e) {
                    if (prevAutoCommit) {
                        try {
                            conn.rollback();
                        } catch (SQLException ignored) {
                        }
                    }
                    throw e;
                } finally {
                    if (prevAutoCommit) {
                        try {
                            conn.setAutoCommit(true);
                        } catch (SQLException ignored) {
                        }
                    }
                }
            } catch (Exception e) {
                log.error("[M0-S5 迁移对账] 执行对账异常（已安全保护不中断主流程）: {}", e.getMessage(), e);
                return new ReconciliationSummary(0, 0, 0, 0, 0);
            }
        }
    }

    /**
     * 汇率刷新后触发的多币种对账自愈入口：当缺失汇率被补齐后自动回填折算金额并解除隔离。
     */
    public ReconciliationSummary reconcileQuarantinedFxBills() {
        synchronized (reconcileLock) {
            try (Connection conn = dataSource.getConnection()) {
                if (!hasRequiredTables(conn)) {
                    return new ReconciliationSummary(0, 0, 0, 0, 0);
                }
                boolean prevAutoCommit = conn.getAutoCommit();
                try {
                    if (prevAutoCommit) {
                        conn.setAutoCommit(false);
                    }
                    int[] fxStats = runMultiCurrencyBackfill(conn);
                    quarantineRegistry.refreshAllOnConnection(conn);
                    if (prevAutoCommit) {
                        conn.commit();
                    }
                    return new ReconciliationSummary(0, 0, fxStats[0], fxStats[1], fxStats[2]);
                } catch (Exception e) {
                    if (prevAutoCommit) {
                        try {
                            conn.rollback();
                        } catch (SQLException ignored) {
                        }
                    }
                    throw e;
                } finally {
                    if (prevAutoCommit) {
                        try {
                            conn.setAutoCommit(true);
                        } catch (SQLException ignored) {
                        }
                    }
                }
            } catch (Exception e) {
                log.error("[M0-S5 迁移对账] 汇率刷新后回填隔离流水异常: {}", e.getMessage(), e);
                return new ReconciliationSummary(0, 0, 0, 0, 0);
            }
        }
    }

    /**
     * 按冻结规范 T1~T8 顺序确定性归一化日期时间文本至服务端标准时区 {@code yyyy-MM-dd HH:mm:ss}。
     */
    public static DateTimeParseOutcome normalizeHistoricalDateTime(String raw, ZoneId serverZone) {
        if (raw == null) {
            return new DateTimeParseOutcome(DateTimeParseStatus.SKIP_NULL, null);
        }
        ZoneId effectiveZone = serverZone != null ? serverZone : ZoneId.of(FortuneBootConfig.DEFAULT_SERVER_TIMEZONE);

        // T1: 已是标准 yyyy-MM-dd HH:mm:ss（无首尾空白）且日历日期严格合法 -> 原样保留，不写库
        if (T1_EXACT_PATTERN.matcher(raw).matches()) {
            LocalDateTime strictT1 = tryParseStrictCanonical(raw);
            if (strictT1 != null) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNCHANGED_CANONICAL, raw);
            }
            return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
        }

        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
        }

        // T8（纯首尾空白包裹的标准格式，如 "  2026-03-15 09:05:03  "）
        if (T1_EXACT_PATTERN.matcher(trimmed).matches()) {
            LocalDateTime strictTrimmed = tryParseStrictCanonical(trimmed);
            if (strictTrimmed != null) {
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(strictTrimmed));
            }
            return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
        }

        // T2: yyyy-MM-dd HH:mm -> 补 :00
        if (T2_MINUTE_PATTERN.matcher(trimmed).matches()) {
            try {
                LocalDateTime ldt = LocalDateTime.parse(trimmed, STRICT_MINUTE_DT_FORMATTER);
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            } catch (DateTimeException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }

        // T3: 无时区偏移 ISO 本地时间 yyyy-MM-dd'T'HH:mm:ss[.SSS...] 或 yyyy-MM-dd'T'HH:mm
        Matcher m3 = T3_ISO_LOCAL_PATTERN.matcher(trimmed);
        if (m3.matches()) {
            String secPart = m3.group(3) != null ? m3.group(3) : "00";
            String candidate = m3.group(1) + " " + m3.group(2) + ":" + secPart;
            LocalDateTime ldt = tryParseStrictCanonical(candidate);
            if (ldt != null) {
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            }
            return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
        }

        // T4: 带 Z 或 +HH:mm / -HH:mm / +HHmm / +HH 偏移量的 ISO-8601 时间 -> 转至服务端有效时区
        Matcher m4 = T4_ISO_OFFSET_PATTERN.matcher(trimmed);
        if (m4.matches()) {
            try {
                LocalDate datePart = LocalDate.parse(m4.group(1), STRICT_ISO_DATE_FORMATTER);
                String hm = m4.group(2);
                String sec = m4.group(3) != null ? m4.group(3) : "00";
                LocalTime timePart = LocalTime.parse(hm + ":" + sec,
                        DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT));
                ZoneOffset offset = ZoneOffset.of(m4.group(4).toUpperCase(Locale.ROOT));
                LocalDateTime converted = OffsetDateTime.of(datePart, timePart, offset)
                        .atZoneSameInstant(effectiveZone)
                        .toLocalDateTime()
                        .withNano(0);
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(converted));
            } catch (DateTimeException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }

        // T8: 携带尾随小数秒/微秒（如 2026-03-15 09:05:03.123456）-> 截断小数秒规范为整秒
        Matcher m8 = T8_FRACTIONAL_SPACE_DT_PATTERN.matcher(trimmed);
        if (m8.matches()) {
            LocalDateTime ldt = tryParseStrictCanonical(m8.group(1));
            if (ldt != null) {
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            }
            return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
        }

        // T5: 斜杠或短横分隔的单双位月日时分秒 yyyy/M/d H:m[:s[.SSS]]
        Matcher m5 = T5_FLEX_DATETIME_PATTERN.matcher(trimmed);
        if (m5.matches()) {
            try {
                int year = Integer.parseInt(m5.group(1));
                int month = Integer.parseInt(m5.group(2));
                int day = Integer.parseInt(m5.group(3));
                int hour = Integer.parseInt(m5.group(4));
                int minute = Integer.parseInt(m5.group(5));
                int second = m5.group(6) != null ? Integer.parseInt(m5.group(6)) : 0;
                LocalDateTime ldt = LocalDateTime.of(LocalDate.of(year, month, day), LocalTime.of(hour, minute, second));
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }

        // T6: 纯日期 yyyy-MM-dd 或 yyyy/M/d -> 补 00:00:00
        Matcher m6 = T6_PURE_DATE_PATTERN.matcher(trimmed);
        if (m6.matches()) {
            try {
                int year = Integer.parseInt(m6.group(1));
                int month = Integer.parseInt(m6.group(2));
                int day = Integer.parseInt(m6.group(3));
                LocalDateTime ldt = LocalDate.of(year, month, day).atStartOfDay();
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }

        // T7: 纯数字 10 位 Epoch 秒或 13 位 Epoch 毫秒 -> 按服务端有效时区转 yyyy-MM-dd HH:mm:ss
        if (T7_EPOCH_SECONDS_PATTERN.matcher(trimmed).matches()) {
            try {
                long epochSec = Long.parseLong(trimmed);
                LocalDateTime ldt = Instant.ofEpochSecond(epochSec).atZone(effectiveZone).toLocalDateTime().withNano(0);
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }
        if (T7_EPOCH_MILLIS_PATTERN.matcher(trimmed).matches()) {
            try {
                long epochMs = Long.parseLong(trimmed);
                LocalDateTime ldt = Instant.ofEpochMilli(epochMs).atZone(effectiveZone).toLocalDateTime().withNano(0);
                return new DateTimeParseOutcome(DateTimeParseStatus.NORMALIZED, CANONICAL_DT_FORMATTER.format(ldt));
            } catch (DateTimeException | NumberFormatException e) {
                return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
            }
        }

        return new DateTimeParseOutcome(DateTimeParseStatus.UNPARSEABLE, null);
    }

    private static LocalDateTime tryParseStrictCanonical(String candidate) {
        try {
            return LocalDateTime.parse(candidate, CANONICAL_DT_FORMATTER);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private int[] runDateTimeNormalization(Connection conn, ZoneId serverZone) throws SQLException {
        boolean isMysql = isMysqlConnection(conn);
        DatabaseMetaData dbMeta = conn.getMetaData();
        String catalog = conn.getCatalog();

        int normalizedCount = 0;
        int quarantinedCount = 0;

        for (TableTimeSpec spec : TIME_NORMALIZATION_SPECS) {
            if (!tableExists(dbMeta, catalog, spec.tableName())) {
                continue;
            }
            List<String> presentCols = new ArrayList<>();
            for (String col : spec.timeColumns()) {
                if (columnExists(dbMeta, catalog, spec.tableName(), col)) {
                    presentCols.add(col);
                }
            }
            if (presentCols.isEmpty()) {
                continue;
            }

            String selectCols = spec.pkColumn() + ", "
                    + (spec.hasBookId() ? "book_id" : "NULL AS book_id") + ", "
                    + String.join(", ", presentCols);
            String selectSql = "SELECT " + selectCols + " FROM " + spec.tableName();

            record CellUpdate(long pk, String column, String newValue) {
            }
            record CellQuarantine(long pk, Long bookId, String column, String rawValue) {
            }
            record CellResolve(long pk, String column) {
            }

            List<CellUpdate> updates = new ArrayList<>();
            List<CellQuarantine> quarantines = new ArrayList<>();
            List<CellResolve> potentialResolves = new ArrayList<>();

            try (PreparedStatement ps = conn.prepareStatement(selectSql);
                 ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData rsMeta = rs.getMetaData();
                boolean[] skipBinaryMysqlCol = new boolean[presentCols.size()];
                if (isMysql) {
                    for (int i = 0; i < presentCols.size(); i++) {
                        String colTypeName = rsMeta.getColumnTypeName(i + 3);
                        if (colTypeName != null) {
                            String upperType = colTypeName.toUpperCase(Locale.ROOT);
                            // MySQL 原生二进制 DATETIME/TIMESTAMP 已由存储引擎保证格式，幂等跳过
                            if (upperType.contains("DATETIME") || upperType.contains("TIMESTAMP")) {
                                skipBinaryMysqlCol[i] = true;
                            }
                        }
                    }
                }

                while (rs.next()) {
                    long pk = rs.getLong(1);
                    long rawBookId = rs.getLong(2);
                    Long bookId = rs.wasNull() ? null : rawBookId;

                    for (int i = 0; i < presentCols.size(); i++) {
                        if (skipBinaryMysqlCol[i]) {
                            continue;
                        }
                        String colName = presentCols.get(i);
                        String rawVal = rs.getString(i + 3);
                        DateTimeParseOutcome outcome = normalizeHistoricalDateTime(rawVal, serverZone);
                        switch (outcome.status()) {
                            case NORMALIZED -> {
                                updates.add(new CellUpdate(pk, colName, outcome.normalizedValue()));
                                potentialResolves.add(new CellResolve(pk, colName));
                            }
                            case UNCHANGED_CANONICAL -> potentialResolves.add(new CellResolve(pk, colName));
                            case UNPARSEABLE -> quarantines.add(new CellQuarantine(pk, bookId, colName, rawVal));
                            case SKIP_NULL -> {
                                // NULL 时间列无需处理
                            }
                        }
                    }
                }
            }

            for (CellUpdate u : updates) {
                String updateSql = "UPDATE " + spec.tableName() + " SET " + u.column() + " = ? WHERE " + spec.pkColumn() + " = ?";
                try (PreparedStatement ups = conn.prepareStatement(updateSql)) {
                    ups.setString(1, u.newValue());
                    ups.setLong(2, u.pk());
                    normalizedCount += ups.executeUpdate();
                }
            }

            for (CellQuarantine q : quarantines) {
                upsertQuarantine(conn, spec.tableName(), q.pk(), q.bookId(), q.column(),
                        q.rawValue(), BookMigrationQuarantineRegistry.REASON_UNPARSEABLE_DATETIME);
                quarantinedCount++;
            }

            for (CellResolve r : potentialResolves) {
                resolveQuarantineIfOpen(conn, spec.tableName(), r.pk(), r.column(),
                        BookMigrationQuarantineRegistry.REASON_UNPARSEABLE_DATETIME);
            }
        }

        int[] missingTradeTimeStats = backfillOrQuarantineMissingBillTradeTime(conn);
        normalizedCount += missingTradeTimeStats[0];
        quarantinedCount += missingTradeTimeStats[1];
        return new int[]{normalizedCount, quarantinedCount};
    }

    /**
     * 【工程约束 / 防误报】M0-S4 历史空 trade_time 安全回填与双空隔离：
     * 1. 若 create_time 或 update_time 非空，用 COALESCE(create_time, update_time) 回填；
     * 2. 若回填后仍存在 deleted = 0 AND trade_time IS NULL 的双空记录，严禁伪造当前时间，幂等登记 MISSING_TRADE_TIME 隔离，
     *    供时间排序键集分页判定自动安全降级至 OFFSET 模式防止漏行。
     */
    private int[] backfillOrQuarantineMissingBillTradeTime(Connection conn) throws SQLException {
        int backfilled = 0;
        String backfillSql = """
                UPDATE fortune_bill
                SET trade_time = COALESCE(create_time, update_time)
                WHERE trade_time IS NULL
                  AND (create_time IS NOT NULL OR update_time IS NOT NULL)
                """;
        try (PreparedStatement ps = conn.prepareStatement(backfillSql)) {
            backfilled = ps.executeUpdate();
        }

        String scanSql = """
                SELECT b.bill_id, b.book_id, b.deleted, b.trade_time
                FROM fortune_bill b
                WHERE b.trade_time IS NULL
                   OR EXISTS (
                       SELECT 1 FROM fortune_migration_quarantine q
                       WHERE q.source_table = 'fortune_bill'
                         AND q.record_pk = b.bill_id
                         AND q.column_name = 'trade_time'
                         AND q.reason_code = 'MISSING_TRADE_TIME'
                         AND q.resolved = 0
                   )
                """;
        record MissingTimeRow(long billId, Long bookId, int deleted, boolean tradeTimeNull) {
        }
        List<MissingTimeRow> candidates = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(scanSql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long billId = rs.getLong(1);
                long rawBookId = rs.getLong(2);
                Long bookId = rs.wasNull() ? null : rawBookId;
                int deleted = rs.getInt(3);
                String tradeTime = rs.getString(4);
                candidates.add(new MissingTimeRow(billId, bookId, deleted, tradeTime == null || tradeTime.isBlank()));
            }
        }

        int quarantined = 0;
        for (MissingTimeRow row : candidates) {
            if (row.deleted() == 0 && row.tradeTimeNull()) {
                upsertQuarantine(conn, BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                        row.billId(), row.bookId(), "trade_time", null,
                        BookMigrationQuarantineRegistry.REASON_MISSING_TRADE_TIME);
                quarantined++;
            } else {
                resolveQuarantineIfOpen(conn, BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                        row.billId(), "trade_time",
                        BookMigrationQuarantineRegistry.REASON_MISSING_TRADE_TIME);
            }
        }
        return new int[]{backfilled, quarantined};
    }

    private int[] runMultiCurrencyBackfill(Connection conn) throws SQLException {
        List<CurrencyTemplateBo> effectiveRates = resolveEffectiveRateList(conn);

        String candidateSql = """
                SELECT
                    b.bill_id,
                    b.book_id,
                    b.bill_type,
                    b.account_id,
                    b.to_account_id,
                    b.amount,
                    b.converted_amount,
                    b.book_converted_amount,
                    b.deleted,
                    bk.default_currency,
                    af.account_id AS from_acc_pk,
                    af.currency_code AS from_cur,
                    at_acc.account_id AS to_acc_pk,
                    at_acc.currency_code AS to_cur,
                    CASE WHEN EXISTS (
                        SELECT 1 FROM fortune_migration_quarantine q
                        WHERE q.source_table = 'fortune_bill'
                          AND q.record_pk = b.bill_id
                          AND q.reason_code = 'MISSING_FX_RATE'
                          AND q.resolved = 0
                    ) THEN 1 ELSE 0 END AS has_open_q
                FROM fortune_bill b
                LEFT JOIN fortune_book bk ON bk.book_id = b.book_id
                LEFT JOIN fortune_account af ON af.account_id = b.account_id
                LEFT JOIN fortune_account at_acc ON at_acc.account_id = b.to_account_id
                WHERE b.book_converted_amount IS NULL
                   OR b.converted_amount IS NULL
                   OR EXISTS (
                        SELECT 1 FROM fortune_migration_quarantine q
                        WHERE q.source_table = 'fortune_bill'
                          AND q.record_pk = b.bill_id
                          AND q.reason_code = 'MISSING_FX_RATE'
                          AND q.resolved = 0
                   )
                ORDER BY b.bill_id ASC
                """;

        List<CandidateBillRow> candidates = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(candidateSql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long billId = rs.getLong(1);
                long rawBookId = rs.getLong(2);
                Long bookId = rs.wasNull() ? null : rawBookId;
                int rawBillType = rs.getInt(3);
                Integer billType = rs.wasNull() ? null : rawBillType;
                long rawAccId = rs.getLong(4);
                Long accountId = rs.wasNull() ? null : rawAccId;
                long rawToAccId = rs.getLong(5);
                Long toAccountId = rs.wasNull() ? null : rawToAccId;
                BigDecimal amount = readNullableDecimal(rs, 6);
                BigDecimal convertedAmount = readNullableDecimal(rs, 7);
                BigDecimal bookConvertedAmount = readNullableDecimal(rs, 8);
                int deleted = rs.getInt(9);
                String bookCur = rs.getString(10);
                rs.getLong(11);
                boolean fromAccExists = !rs.wasNull();
                String fromCur = rs.getString(12);
                rs.getLong(13);
                boolean toAccExists = !rs.wasNull();
                String toCur = rs.getString(14);
                boolean hasOpenQ = rs.getInt(15) == 1;

                candidates.add(new CandidateBillRow(
                        billId, bookId, billType, accountId, toAccountId,
                        amount, convertedAmount, bookConvertedAmount, deleted,
                        bookCur, fromAccExists, fromCur, toAccExists, toCur, hasOpenQ
                ));
            }
        }

        int backfilledCount = 0;
        int openQuarantinedCount = 0;
        int resolvedQuarantineCount = 0;

        for (CandidateBillRow row : candidates) {
            if (row.amount() == null) {
                if (row.deleted() != 0 && row.hasOpenFxQuarantine()) {
                    resolvedQuarantineCount += resolveQuarantineIfOpen(conn,
                            BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                            row.billId(),
                            "book_converted_amount",
                            BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE);
                }
                continue;
            }

            String bookCur = normalizeCurrencyCode(row.bookCurrency());
            String fromCur = row.fromAccountExists() ? normalizeCurrencyCode(row.fromAccountCurrency()) : null;
            String toCur = row.toAccountExists() ? normalizeCurrencyCode(row.toAccountCurrency()) : null;
            boolean isTransfer = (row.billType() != null && row.billType() == 3);

            BigDecimal targetConverted = row.convertedAmount();
            BigDecimal targetBookConverted = row.bookConvertedAmount();
            boolean missingFxForBook = false;
            String quarantineRawSnapshot = null;

            if (!isTransfer) {
                // 【工程约束 / 防误报】严格对齐 AbstractBillStrategy:61-74：无账户或同币种流水直接回填 amount
                if (row.accountId() == null || !row.fromAccountExists() || bookCur == null || fromCur == null
                        || fromCur.equals(bookCur)) {
                    if (targetConverted == null) {
                        targetConverted = row.amount();
                    }
                    if (targetBookConverted == null) {
                        targetBookConverted = row.amount();
                    }
                } else {
                    // 跨币种非转账流水
                    if (row.convertedAmount() != null && row.bookConvertedAmount() == null) {
                        // 非转账历史 converted_amount 本身即为折算至账本本位币的锁定金额
                        targetBookConverted = row.convertedAmount();
                    } else if (row.convertedAmount() != null && row.bookConvertedAmount() != null) {
                        // 两者均非空的历史成交汇率快照，严禁覆盖
                        targetConverted = row.convertedAmount();
                        targetBookConverted = row.bookConvertedAmount();
                    } else if (row.bookConvertedAmount() != null && row.convertedAmount() == null) {
                        // 识别 V1.8.1 升级脚本 COALESCE(converted_amount, amount) 留下的跨币种原币盲拷贝脏值
                        if (row.bookConvertedAmount().compareTo(row.amount()) == 0) {
                            BigDecimal fx = tryConvertScale2(row.amount(), fromCur, bookCur, effectiveRates);
                            if (fx != null) {
                                targetConverted = fx;
                                targetBookConverted = fx;
                            } else {
                                targetConverted = null;
                                targetBookConverted = null;
                                missingFxForBook = true;
                                quarantineRawSnapshot = fromCur + "->" + bookCur + ":" + row.amount().toPlainString();
                            }
                        } else {
                            targetConverted = row.bookConvertedAmount();
                        }
                    } else {
                        // converted_amount 与 book_converted_amount 均为空
                        BigDecimal fx = tryConvertScale2(row.amount(), fromCur, bookCur, effectiveRates);
                        if (fx != null) {
                            targetConverted = fx;
                            targetBookConverted = fx;
                        } else {
                            targetConverted = null;
                            targetBookConverted = null;
                            missingFxForBook = true;
                            quarantineRawSnapshot = fromCur + "->" + bookCur + ":" + row.amount().toPlainString();
                        }
                    }
                }
            } else {
                // 【工程约束 / 防误报】严格对齐 TransferBillStrategy:115-140：单边/无账户转账直接回填 amount
                if (row.accountId() == null || row.toAccountId() == null
                        || !row.fromAccountExists() || !row.toAccountExists()) {
                    if (targetConverted == null) {
                        targetConverted = row.amount();
                    }
                    if (targetBookConverted == null) {
                        targetBookConverted = row.amount();
                    }
                } else {
                    if (targetConverted == null) {
                        if (fromCur == null || toCur == null || fromCur.equals(toCur)) {
                            targetConverted = row.amount();
                        } else {
                            targetConverted = tryConvertScale2(row.amount(), fromCur, toCur, effectiveRates);
                        }
                    }
                    if (row.convertedAmount() == null
                            && row.bookConvertedAmount() != null
                            && row.bookConvertedAmount().compareTo(row.amount()) == 0
                            && bookCur != null && fromCur != null && !fromCur.equals(bookCur)) {
                        targetBookConverted = null;
                    }
                    if (targetBookConverted == null) {
                        if (bookCur == null || fromCur == null || fromCur.equals(bookCur)) {
                            targetBookConverted = row.amount();
                        } else if (bookCur.equals(toCur) && targetConverted != null) {
                            targetBookConverted = targetConverted;
                        } else {
                            BigDecimal fxBook = tryConvertScale2(row.amount(), fromCur, bookCur, effectiveRates);
                            if (fxBook != null) {
                                targetBookConverted = fxBook;
                            } else {
                                missingFxForBook = true;
                                quarantineRawSnapshot = fromCur + "->" + bookCur + ":" + row.amount().toPlainString();
                            }
                        }
                    }
                }
            }

            boolean changed = !sameDecimal(row.convertedAmount(), targetConverted)
                    || !sameDecimal(row.bookConvertedAmount(), targetBookConverted);
            if (changed) {
                updateBillConvertedColumns(conn, row.billId(), targetConverted, targetBookConverted);
                if (targetBookConverted != null) {
                    backfilledCount++;
                }
            }

            if (missingFxForBook) {
                if (row.deleted() == 0) {
                    upsertQuarantine(conn,
                            BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                            row.billId(),
                            row.bookId(),
                            "book_converted_amount",
                            quarantineRawSnapshot,
                            BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE);
                    openQuarantinedCount++;
                } else if (row.hasOpenFxQuarantine()) {
                    resolvedQuarantineCount += resolveQuarantineIfOpen(conn,
                            BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                            row.billId(),
                            "book_converted_amount",
                            BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE);
                }
            } else if (row.hasOpenFxQuarantine()) {
                resolvedQuarantineCount += resolveQuarantineIfOpen(conn,
                        BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL,
                        row.billId(),
                        "book_converted_amount",
                        BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE);
            }
        }

        return new int[]{backfilledCount, openQuarantinedCount, resolvedQuarantineCount};
    }

    private void updateBillConvertedColumns(Connection conn,
                                            long billId,
                                            BigDecimal convertedAmount,
                                            BigDecimal bookConvertedAmount) throws SQLException {
        String sql = "UPDATE fortune_bill SET converted_amount = ?, book_converted_amount = ? WHERE bill_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (convertedAmount != null) {
                ps.setBigDecimal(1, convertedAmount);
            } else {
                ps.setNull(1, Types.DECIMAL);
            }
            if (bookConvertedAmount != null) {
                ps.setBigDecimal(2, bookConvertedAmount);
            } else {
                ps.setNull(2, Types.DECIMAL);
            }
            ps.setLong(3, billId);
            ps.executeUpdate();
        }
    }

    private void upsertQuarantine(Connection conn,
                                  String sourceTable,
                                  long recordPk,
                                  Long bookId,
                                  String columnName,
                                  String rawValue,
                                  String reasonCode) throws SQLException {
        String nowStr = CANONICAL_DT_FORMATTER.format(LocalDateTime.now(resolveServerZone()));
        String truncatedRaw = truncateRaw(rawValue);

        String updateSql = """
                UPDATE fortune_migration_quarantine
                SET book_id = ?, raw_value = ?, resolved = 0, update_time = ?
                WHERE source_table = ? AND record_pk = ? AND column_name = ? AND reason_code = ?
                """;
        int updated;
        try (PreparedStatement ups = conn.prepareStatement(updateSql)) {
            if (bookId != null) {
                ups.setLong(1, bookId);
            } else {
                ups.setNull(1, Types.BIGINT);
            }
            if (truncatedRaw != null) {
                ups.setString(2, truncatedRaw);
            } else {
                ups.setNull(2, Types.VARCHAR);
            }
            ups.setString(3, nowStr);
            ups.setString(4, sourceTable);
            ups.setLong(5, recordPk);
            ups.setString(6, columnName);
            ups.setString(7, reasonCode);
            updated = ups.executeUpdate();
        }
        if (updated > 0) {
            return;
        }

        String insertSql = """
                INSERT INTO fortune_migration_quarantine
                    (source_table, record_pk, book_id, column_name, raw_value, reason_code, resolved, create_time, update_time)
                VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;
        try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
            ins.setString(1, sourceTable);
            ins.setLong(2, recordPk);
            if (bookId != null) {
                ins.setLong(3, bookId);
            } else {
                ins.setNull(3, Types.BIGINT);
            }
            ins.setString(4, columnName);
            if (truncatedRaw != null) {
                ins.setString(5, truncatedRaw);
            } else {
                ins.setNull(5, Types.VARCHAR);
            }
            ins.setString(6, reasonCode);
            ins.setString(7, nowStr);
            ins.setString(8, nowStr);
            ins.executeUpdate();
        }
    }

    private int resolveQuarantineIfOpen(Connection conn,
                                        String sourceTable,
                                        long recordPk,
                                        String columnName,
                                        String reasonCode) throws SQLException {
        String nowStr = CANONICAL_DT_FORMATTER.format(LocalDateTime.now(resolveServerZone()));
        String sql = """
                UPDATE fortune_migration_quarantine
                SET resolved = 1, update_time = ?
                WHERE source_table = ? AND record_pk = ? AND column_name = ? AND reason_code = ? AND resolved = 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, nowStr);
            ps.setString(2, sourceTable);
            ps.setLong(3, recordPk);
            ps.setString(4, columnName);
            ps.setString(5, reasonCode);
            return ps.executeUpdate();
        }
    }

    private List<CurrencyTemplateBo> resolveEffectiveRateList(Connection conn) {
        Map<String, CurrencyTemplateBo> merged = new LinkedHashMap<>();
        List<CurrencyTemplateBo> inMemory = applicationScopeBo != null
                ? applicationScopeBo.getCurrencyTemplateBoList()
                : null;
        if (CollectionUtils.isNotEmpty(inMemory)) {
            for (CurrencyTemplateBo item : inMemory) {
                if (item != null && StringUtils.isNotBlank(item.getCurrencyName())
                        && item.getRate() != null && item.getRate().compareTo(BigDecimal.ZERO) > 0) {
                    String code = item.getCurrencyName().trim().toUpperCase(Locale.ROOT);
                    merged.put(code, new CurrencyTemplateBo(item.getCurrencyId(), code, item.getRate()));
                }
            }
        }
        try {
            DatabaseMetaData meta = conn.getMetaData();
            if (tableExists(meta, conn.getCatalog(), "fortune_currency")) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT currency_id, currency_name, rate FROM fortune_currency WHERE deleted = 0 ORDER BY currency_id ASC");
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long cid = rs.getLong(1);
                        String cname = rs.getString(2);
                        BigDecimal rate = readNullableDecimal(rs, 3);
                        if (StringUtils.isNotBlank(cname) && rate != null && rate.compareTo(BigDecimal.ZERO) > 0) {
                            String code = cname.trim().toUpperCase(Locale.ROOT);
                            merged.put(code, new CurrencyTemplateBo(cid, code, rate));
                        }
                    }
                }
            }
        } catch (SQLException e) {
            log.debug("[M0-S5 迁移对账] 读取 fortune_currency 表汇率补充项跳过: {}", e.getMessage());
        }
        return new ArrayList<>(merged.values());
    }

    private BigDecimal tryConvertScale2(BigDecimal amount,
                                        String sourceCurrency,
                                        String targetCurrency,
                                        List<CurrencyTemplateBo> rateList) {
        if (amount == null || StringUtils.isBlank(sourceCurrency) || StringUtils.isBlank(targetCurrency)) {
            return null;
        }
        if (sourceCurrency.trim().equalsIgnoreCase(targetCurrency.trim())) {
            return amount;
        }
        try {
            BigDecimal converted = FortuneCurrencyValidator.convertCurrency(amount, sourceCurrency, targetCurrency, rateList);
            return converted == null ? null : converted.setScale(2, RoundingMode.HALF_UP);
        } catch (ApiException e) {
            return null;
        }
    }

    private ZoneId resolveServerZone() {
        String zoneId = fortuneBootConfig != null
                ? fortuneBootConfig.resolveEffectiveTimezone()
                : FortuneBootConfig.DEFAULT_SERVER_TIMEZONE;
        return ZoneId.of(zoneId);
    }

    private static BigDecimal readNullableDecimal(ResultSet rs, int idx) throws SQLException {
        String raw = rs.getString(idx);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return new BigDecimal(raw.trim());
    }

    private static boolean sameDecimal(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.compareTo(b) == 0;
    }

    private static String normalizeCurrencyCode(String raw) {
        return StringUtils.isBlank(raw) ? null : raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String truncateRaw(String raw) {
        if (raw == null) {
            return null;
        }
        return raw.length() <= MAX_RAW_VALUE_LEN ? raw : raw.substring(0, MAX_RAW_VALUE_LEN);
    }

    private boolean hasRequiredTables(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        String catalog = conn.getCatalog();
        return tableExists(meta, catalog, BookMigrationQuarantineRegistry.TABLE_QUARANTINE)
                && tableExists(meta, catalog, BookMigrationQuarantineRegistry.SOURCE_TABLE_BILL);
    }

    private static boolean isMysqlConnection(Connection conn) {
        try {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(Locale.ROOT).contains("mysql");
        } catch (SQLException e) {
            return false;
        }
    }

    private static boolean tableExists(DatabaseMetaData meta, String catalog, String tableName) throws SQLException {
        try (ResultSet rs = meta.getTables(catalog, null, tableName, new String[]{"TABLE"})) {
            if (rs.next()) {
                return true;
            }
        }
        try (ResultSet rs = meta.getTables(catalog, null, tableName.toUpperCase(Locale.ROOT), new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private static boolean columnExists(DatabaseMetaData meta, String catalog, String tableName, String colName)
            throws SQLException {
        try (ResultSet rs = meta.getColumns(catalog, null, tableName, colName)) {
            if (rs.next()) {
                return true;
            }
        }
        try (ResultSet rs = meta.getColumns(catalog, null, tableName.toUpperCase(Locale.ROOT), colName.toUpperCase(Locale.ROOT))) {
            return rs.next();
        }
    }
}
