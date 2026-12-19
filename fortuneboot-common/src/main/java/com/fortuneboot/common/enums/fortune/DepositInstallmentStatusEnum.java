package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单付息期次状态枚举
 *
 * @author fortuneboot
 */
@Getter
public enum DepositInstallmentStatusEnum implements BasicEnum<Integer> {
    PENDING(1, "待收"),
    CONFIRMED(2, "已确认"),
    VOIDED(3, "已作废"),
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
                .orElseThrow(() -> new IllegalArgumentException("无效的付息期次状态"));
    }
}
