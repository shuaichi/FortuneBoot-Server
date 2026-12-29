package com.fortuneboot.common.enums.common;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Locale;

/**
 * 用户头像存储介质模式枚举
 */
@Getter
@AllArgsConstructor
public enum AvatarStorageModeEnum implements BasicEnum<String> {

    DATABASE("DATABASE", "数据库存储 (BLOB)"),
    LOCAL_DISK("LOCAL_DISK", "本地容器磁盘存储");

    private final String value;
    private final String description;

    public static AvatarStorageModeEnum resolveOrDefault(String raw) {
        if (raw == null || raw.isBlank()) {
            return DATABASE;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (AvatarStorageModeEnum mode : values()) {
            if (mode.value.equals(normalized)) {
                return mode;
            }
        }
        return DATABASE;
    }

    public static AvatarStorageModeEnum parseStrict(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("头像存储模式不能为空");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (AvatarStorageModeEnum mode : values()) {
            if (mode.value.equals(normalized)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("不支持的头像存储模式: " + raw);
    }
}
