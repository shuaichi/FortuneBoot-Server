package com.fortuneboot.infrastructure.handler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * SQLite 日期类型处理器。
 * <p>
 * 使用不可变且线程安全的 {@link DateTimeFormatter} 替代实例级 {@code ThreadLocal<SimpleDateFormat>}，
 * 彻底消除连接池/线程池复用下的 ThreadLocal 驻留泄漏风险，并统一使用 'yyyy-MM-dd HH:mm:ss' 字符串格式读写。
 *
 * @author fortuneboot
 */
public class SqliteDateTypeHandler extends BaseTypeHandler<Date> {

    private static final DateTimeFormatter DATETIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_ONLY_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Date parameter, JdbcType jdbcType)
            throws SQLException {
        LocalDateTime ldt = LocalDateTime.ofInstant(parameter.toInstant(), ZoneId.systemDefault());
        ps.setString(i, DATETIME_FORMATTER.format(ldt));
    }

    @Override
    public Date getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parseDate(rs.getString(columnName));
    }

    @Override
    public Date getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parseDate(rs.getString(columnIndex));
    }

    @Override
    public Date getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parseDate(cs.getString(columnIndex));
    }

    private Date parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        try {
            LocalDateTime ldt = LocalDateTime.parse(trimmed, DATETIME_FORMATTER);
            return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
        } catch (Exception ignored) {
            // 继续尝试纯日期或历史 epoch 毫秒
        }
        try {
            LocalDate ld = LocalDate.parse(trimmed, DATE_ONLY_FORMATTER);
            return Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (Exception ignored) {
            // 继续尝试历史 epoch 毫秒
        }
        try {
            return Date.from(Instant.ofEpochMilli(Long.parseLong(trimmed)));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
