package com.fortuneboot.domain.dto.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 提前支取试算结果（preview 与 confirm 共用，禁止两处各算一遍）。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class EarlyWithdrawCalculation {
    /** 已持有天数。 */
    private long heldDays;
    /** 计划全期总利息。 */
    private BigDecimal plannedTotalInterest;
    /** 应得利息 I = 本金 × 活期利率 ÷ 365 × 持有天数。 */
    private BigDecimal demandInterest;
    /** 少拿 = max(0, 计划总利息 − 应得利息)。 */
    private BigDecimal lossInterest;
    /** 已收 C（含额外利息）。 */
    private BigDecimal paidInterest;
    /** 勾选扣回时的冲回金额 = max(0, C − I)。 */
    private BigDecimal recoverAmount;
    /** 不勾选时记入的正收入 = I。 */
    private BigDecimal positiveIncome;
    /** 实到手。 */
    private BigDecimal actualReceipt;
}
