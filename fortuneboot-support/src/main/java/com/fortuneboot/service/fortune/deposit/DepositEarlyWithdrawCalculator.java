package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.domain.dto.fortune.deposit.EarlyWithdrawCalculation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 提前支取试算内核（纯函数，无 Spring/DB）。preview 与 confirm 共用此计算。
 *
 * @author fortuneboot
 */
public class DepositEarlyWithdrawCalculator {

    /**
     * @param principal           本金
     * @param startDate           起存日
     * @param withdrawDate        支取日
     * @param demandAnnualRate    活期年利率（百分数）
     * @param plannedTotalInterest 计划全期总利息
     * @param paidInterest        已收利息 C（含额外利息）
     * @param recoverPaidInterest 是否扣回已发利息
     */
    public EarlyWithdrawCalculation calculate(BigDecimal principal, LocalDate startDate, LocalDate withdrawDate,
                                              BigDecimal demandAnnualRate, BigDecimal plannedTotalInterest,
                                              BigDecimal paidInterest, boolean recoverPaidInterest) {
        long heldDays = Math.max(0, ChronoUnit.DAYS.between(startDate, withdrawDate));
        BigDecimal divisor = DepositConstants.PERCENT_BASE
                .multiply(BigDecimal.valueOf(DepositConstants.DAYS_PER_YEAR));
        BigDecimal demandInterest = principal.multiply(demandAnnualRate)
                .multiply(BigDecimal.valueOf(heldDays))
                .divide(divisor, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);

        BigDecimal planned = nvl(plannedTotalInterest);
        BigDecimal paid = nvl(paidInterest);
        BigDecimal loss = planned.subtract(demandInterest).max(BigDecimal.ZERO)
                .setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        BigDecimal recover = recoverPaidInterest
                ? paid.subtract(demandInterest).max(BigDecimal.ZERO)
                    .setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING)
                : BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE);
        BigDecimal positiveIncome = recoverPaidInterest ? BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE)
                : demandInterest;
        BigDecimal actualReceipt = recoverPaidInterest
                ? principal.subtract(recover)
                : principal.add(demandInterest);

        return EarlyWithdrawCalculation.builder()
                .heldDays(heldDays)
                .plannedTotalInterest(planned)
                .demandInterest(demandInterest)
                .lossInterest(loss)
                .paidInterest(paid)
                .recoverAmount(recover)
                .positiveIncome(positiveIncome)
                .actualReceipt(actualReceipt.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING))
                .build();
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
