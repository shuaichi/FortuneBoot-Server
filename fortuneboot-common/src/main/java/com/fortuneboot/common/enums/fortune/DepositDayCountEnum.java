package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * 存单计息基准枚举（PRD §1 #2）：
 * 1 = 对年对月(30/360，国内银行整存整取默认，10万 2.40% 按月精确产出 200.00)
 * 2 = Actual/365（港币/英镑及互联网理财常用）
 * 3 = Actual/360（美元/欧元定存常用）
 */
@Getter
public enum DepositDayCountEnum implements BasicEnum<Integer> {
    THIRTY_360(1, "对年对月 (30/360)"),
    ACTUAL_365(2, "实际天数 (Actual/365)"),
    ACTUAL_360(3, "实际天数 (Actual/360)"),
    ;

    private final Integer value;
    private final String description;

    DepositDayCountEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositDayCountEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的计息基准: " + value));
    }

    public static DepositDayCountEnum resolveOrDefault(Integer explicitType, String currencyCode) {
        if (explicitType != null) {
            return getEnumByValue(explicitType);
        }
        return resolveDefaultForCurrency(currencyCode);
    }

    public static DepositDayCountEnum resolveDefaultForCurrency(String currencyCode) {
        if (currencyCode == null) {
            return THIRTY_360;
        }
        String code = currencyCode.trim().toUpperCase(Locale.ROOT);
        return switch (code) {
            case "USD", "EUR", "CHF" -> ACTUAL_360;
            case "HKD", "GBP", "SGD", "AUD", "CAD" -> ACTUAL_365;
            default -> THIRTY_360;
        };
    }
}
