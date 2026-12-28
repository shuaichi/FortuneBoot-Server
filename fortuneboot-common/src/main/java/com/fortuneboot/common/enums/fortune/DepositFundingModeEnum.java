package com.fortuneboot.common.enums.fortune;

import com.fortuneboot.common.enums.BasicEnum;
import lombok.Getter;

import java.util.Arrays;
import java.util.Objects;

/**
 * 存单建单入账方式枚举（PRD §2.1.2）：
 * 1 = 从储蓄卡划转新购（生成 PRINCIPAL_TRANSFER_IN 转账流水，扣减储蓄卡、调增固定存款总账）
 * 2 = 历史存量存单初始化补录（生成 PRINCIPAL_INIT 单边调整流水，仅调增固定存款总账，不扣减储蓄卡当前余额）
 */
@Getter
public enum DepositFundingModeEnum implements BasicEnum<Integer> {
    TRANSFER_FROM_CARD(1, "从储蓄卡划转新购"),
    HISTORICAL_INIT(2, "历史存量存单初始化补录"),
    ;

    private final Integer value;
    private final String description;

    DepositFundingModeEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    public static DepositFundingModeEnum resolveOrDefault(Integer value) {
        if (value == null) {
            return TRANSFER_FROM_CARD;
        }
        return Arrays.stream(values())
                .filter(e -> Objects.equals(e.value, value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("无效的存单入账方式: " + value));
    }
}
