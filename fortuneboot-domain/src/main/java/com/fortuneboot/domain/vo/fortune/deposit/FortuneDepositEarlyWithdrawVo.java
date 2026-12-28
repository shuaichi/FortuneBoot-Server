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
public class FortuneDepositEarlyWithdrawVo {
    private Long depositId;
    private Integer status;
    private Long principalBillId;
    private Long interestBillId;
    private BigDecimal earlyInterest;
    private BigDecimal recoveredInterest;
    private BigDecimal settlementInterestDelta;
    private BigDecimal actualReceipt;
}
