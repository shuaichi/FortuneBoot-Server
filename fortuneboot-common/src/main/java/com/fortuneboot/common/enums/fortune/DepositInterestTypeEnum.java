package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单付息方式枚举（1=到期一次还本付息，2=按期付息到期还本）。
 */
@Getter
public enum DepositInterestTypeEnum implements BasicEnum<Integer> {
    MATURITY_ONCE(1, "到期一次还本付息"),
    PERIODIC(2, "按期付息，到期还本"),
    ;

    private final Integer value;
    private final String description;

    DepositInterestTypeEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositInterestTypeEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的付息方式: " + value));
    }
}
