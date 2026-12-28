package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 按期付息频率枚举（严格对齐数据库注释与前端契约：1=按月 1个月，2=按季 3个月，3=按半年 6个月，4=按年 12个月）。
 */
@Getter
public enum DepositPayFrequencyEnum implements BasicEnum<Integer> {
    MONTHLY(1, "按月", 1),
    QUARTERLY(2, "按季", 3),
    SEMI_ANNUALLY(3, "按半年", 6),
    YEARLY(4, "按年", 12),
    ;

    private final Integer value;
    private final String description;
    private final int stepMonths;

    DepositPayFrequencyEnum(Integer value, String description, int stepMonths) {
        this.value = value;
        this.description = description;
        this.stepMonths = stepMonths;
    }

    public static DepositPayFrequencyEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的付息频率: " + value));
    }
}
