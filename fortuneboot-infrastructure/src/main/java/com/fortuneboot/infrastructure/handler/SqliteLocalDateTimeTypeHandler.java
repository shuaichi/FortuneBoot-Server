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
import java.time.format.DateTimeParseException;

/**
 * SQLite LocalDateTime 类型处理器
 * <p>
 * 默认 LocalDateTimeTypeHandler 通过 sqlite-jdbc 会写入带 'T' 分隔符的 ISO-8601 字符串
 * （如 '2026-12-17T10:30'），与空格分隔的时间范围比较（如 '2026-12-17 23:59:59'）按字典序比较会出错。
 * 本处理器写入时统一格式化为 'yyyy-MM-dd HH:mm:ss'，读取时兼容 ' ' 与 'T' 两种格式及毫秒时间戳。
 * </p>
 */
public class SqliteLocalDateTimeTypeHandler extends BaseTypeHandler<LocalDateTime> {

    private static final DateTimeFormatter SPACE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SPACE_MILLIS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, LocalDateTime parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, parameter.format(SPACE_FORMATTER));
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public LocalDateTime getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private LocalDateTime parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            if (value.contains("T")) {
                return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            if (value.length() == 10) {
                return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay();
            }
            if (value.contains(".")) {
                return LocalDateTime.parse(value, SPACE_MILLIS_FORMATTER);
            }
            if (value.length() == 16) {
                return LocalDateTime.parse(value + ":00", SPACE_FORMATTER);
            }
            return LocalDateTime.parse(value, SPACE_FORMATTER);
        } catch (DateTimeParseException e) {
            try {
                long epochMillis = Long.parseLong(value);
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }
}
