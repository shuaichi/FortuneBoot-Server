package com.fortuneboot.domain.command.fortune;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 周期记账规则Modify类
 *
 * @author zhangchi118
 * @date 2025/6/30 20:58
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneRecurringBillRuleModifyCommand extends FortuneRecurringBillRuleAddCommand {

    /**
     * 规则id
     */
    @NotNull(message = "规则id不能为空")
    @Positive(message = "规则id必须是正整数")
    private Long ruleId;

}
