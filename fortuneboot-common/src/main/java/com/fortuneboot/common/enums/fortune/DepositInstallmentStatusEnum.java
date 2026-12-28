package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单分期计划状态枚举（1=待确认，2=已确认，3=已作废，4=既往已结）。
 */
@Getter
public enum DepositInstallmentStatusEnum implements BasicEnum<Integer> {
    PENDING(1, "待确认"),
    CONFIRMED(2, "已确认"),
    VOIDED(3, "已作废"),
    HISTORICAL_SETTLED(4, "既往已结"),
    ;

    private final Integer value;
    private final String description;

    DepositInstallmentStatusEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositInstallmentStatusEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的存单分期状态: " + value));
    }
}
