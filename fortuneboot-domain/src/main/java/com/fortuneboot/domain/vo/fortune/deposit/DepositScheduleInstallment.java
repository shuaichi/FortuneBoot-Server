package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 计息计划中的一期。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class DepositScheduleInstallment {
    private Integer seq;
    /** 计息区间起日。 */
    private LocalDate periodStart;
    /** 本期付息日（末期截到到期日）。 */
    private LocalDate dueDate;
    /** 本期天数。 */
    private Integer days;
    /** 本期利息（HALF_UP 2位）。 */
    private BigDecimal interestAmount;
    /** 本期本金（仅最后一期 > 0）。 */
    private BigDecimal principalAmount;
}
