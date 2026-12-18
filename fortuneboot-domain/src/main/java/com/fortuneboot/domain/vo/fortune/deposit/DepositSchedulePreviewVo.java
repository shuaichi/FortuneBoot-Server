package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 派息计划预览出参（不落库）。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class DepositSchedulePreviewVo {
    private LocalDate maturityDate;
    private Integer installmentCount;
    private BigDecimal totalInterest;
    private List<InstallmentVo> installments;

    @Data
    @Builder
    public static class InstallmentVo {
        private Integer seq;
        private LocalDate periodStart;
        private LocalDate dueDate;
        private Integer days;
        private BigDecimal interestAmount;
        private BigDecimal principalAmount;
    }
}
