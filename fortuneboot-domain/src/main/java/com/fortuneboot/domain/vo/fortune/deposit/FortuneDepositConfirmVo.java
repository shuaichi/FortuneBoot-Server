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
public class FortuneDepositConfirmVo {
    private Long depositId;
    private Long installmentId;
    private Integer depositStatus;
    private Long interestBillId;
    private Long principalBillId;
    private Boolean matured;
    private BigDecimal rolloverPrincipal;
    private BigDecimal rolloverPrincipalAndInterest;
}
