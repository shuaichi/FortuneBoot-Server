package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单待确认提醒类型枚举（1=分期利息，2=按期付息末期本息，3=到期一次还本付息）。
 */
@Getter
public enum DepositReminderTypeEnum implements BasicEnum<Integer> {
    INTEREST_ONLY(1, "分期利息"),
    PERIODIC_MATURITY(2, "到期还本及末期利息"),
    ONE_TIME_MATURITY(3, "到期一次还本付息"),
    ;

    private final Integer value;
    private final String description;

    DepositReminderTypeEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositReminderTypeEnum getEnumByValue(Integer value) {
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的存单提醒类型: " + value));
    }
}
