package com.fortuneboot.domain.dto.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class EarlyWithdrawCalculation {
    private long heldDays;
    private long demandYearDays;
    private BigDecimal plannedTotalInterest;
    private BigDecimal demandInterest;
    private BigDecimal lossInterest;
    private BigDecimal paidInterest;
    private BigDecimal recoverAmount;
    /** 提前支取利息结算净额 Δ（正数记正利息收入，负数记负收入冲回，0 不生成利息单） */
    private BigDecimal settlementInterestDelta;
    private BigDecimal actualReceipt;
}
