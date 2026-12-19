package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 存单列表项。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositListVo {
    private Long depositId;
    private String depositName;
    private Integer status;
    private String statusDesc;
    private BigDecimal principal;
    private BigDecimal annualRate;
    private LocalDate startDate;
    private LocalDate maturityDate;
    private Integer termMonths;
    private Integer installmentCount;
    private BigDecimal totalInterest;
    private BigDecimal receivedInterest;
    private Integer remainingInstallmentCount;
    private LocalDate nextDueDate;
}
