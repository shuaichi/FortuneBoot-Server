package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单付息频率枚举：以起存月为锚，stepMonths 为付息步长（月）。
 *
 * @author fortuneboot
 */
@Getter
public enum DepositPayFrequencyEnum implements BasicEnum<Integer> {
    MONTHLY(1, "按月", 1),
    QUARTERLY(2, "按季", 3),
    YEARLY(3, "按年", 12),
    ;

    private final Integer value;
    private final String description;
    /** 付息步长（月）：候选期从起存月 + stepMonths 开始，之后每 stepMonths 一个月。 */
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
                .orElseThrow(() -> new IllegalArgumentException("无效的存单付息频率"));
    }
}
