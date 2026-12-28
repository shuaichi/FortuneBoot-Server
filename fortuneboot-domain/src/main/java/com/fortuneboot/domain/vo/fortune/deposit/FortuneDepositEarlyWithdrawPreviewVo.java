package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositEarlyWithdrawPreviewVo {
    private Long heldDays;
    private Long demandYearDays;
    private String currencyCode;
    private BigDecimal plannedTotalInterest;
    private BigDecimal demandInterest;
    private BigDecimal lossInterest;
    private BigDecimal paidInterest;
    private BigDecimal recoverAmount;
    private BigDecimal settlementInterestDelta;
    private BigDecimal actualReceipt;
}
