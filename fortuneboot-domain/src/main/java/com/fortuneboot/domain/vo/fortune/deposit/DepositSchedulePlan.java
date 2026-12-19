package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 计息内核出参。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class DepositSchedulePlan {
    private LocalDate maturityDate;
    private List<DepositScheduleInstallment> installments;
    /** 全期总利息 = Σ 每期（四舍五入后的）利息。 */
    private BigDecimal totalInterest;
}
