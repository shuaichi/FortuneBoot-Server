package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单生命周期状态枚举（1=存续中，2=已到期结清，3=已提前支取）。
 */
@Getter
public enum DepositStatusEnum implements BasicEnum<Integer> {
    ACTIVE(1, "存续中"),
    MATURED(2, "已到期结清"),
    EARLY_WITHDRAWN(3, "已提前支取"),
    ;

    private final Integer value;
    private final String description;

    DepositStatusEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositStatusEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的存单状态: " + value));
    }
}
