package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.dto.fortune.deposit.EarlyWithdrawCalculation;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 存单提前支取全分支精算引擎（PRD v2.1 §2.3）。
 * <p>
 * 完整闭合所有提前支取结算分支：
 * 1. 开启扣回已发利息（recoverPaidInterest = true）：令 Δ = I - C
 *    - Δ < 0（已发 C > 活期应得 I）：recoverAmount = C - I，settlementInterestDelta = -(C - I)（生成负收入冲回单），实到手 = P + I - C；
 *    - Δ > 0（活期应得 I > 已发 C，如到期一次还本付息存单 C=0 或按期付息尚余正差额）：recoverAmount = 0，settlementInterestDelta = +(I - C)（生成正利息补差单），实到手 = P + I - C；
 *    - Δ == 0：recoverAmount = 0，settlementInterestDelta = 0（不生成利息单），实到手 = P。
 * 2. 不扣回已发利息（recoverPaidInterest = false）：
 *    - recoverAmount = 0，settlementInterestDelta = +I，实到手 = P + I。
 */
@Component
public class DepositEarlyWithdrawCalculator {

    public EarlyWithdrawCalculation calculate(BigDecimal principal,
                                              String currencyCode,
                                              LocalDate startDate,
                                              LocalDate withdrawDate,
                                              BigDecimal demandAnnualRate,
                                              BigDecimal plannedTotalInterest,
                                              BigDecimal paidInterest,
                                              boolean recoverPaidInterest) {
        if (principal == null || principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
        }
        if (startDate == null || withdrawDate == null || withdrawDate.isBefore(startDate)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "提前支取日期不能早于起存日");
        }
        if (demandAnnualRate == null
                || demandAnnualRate.compareTo(BigDecimal.ZERO) < 0
                || demandAnnualRate.compareTo(DepositConstants.MAX_ANNUAL_RATE) > 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "活期年利率必须在 0% ~ 100% 之间");
        }

        long heldDays = Math.max(0L, ChronoUnit.DAYS.between(startDate, withdrawDate));
        long demandYearDays = resolveDemandYearDays(currencyCode);

        BigDecimal divisor = DepositConstants.PERCENT_BASE.multiply(BigDecimal.valueOf(demandYearDays));
        BigDecimal demandInterest = principal.multiply(demandAnnualRate)
                .multiply(BigDecimal.valueOf(heldDays))
                .divide(divisor, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);

        BigDecimal scaledPrincipal = principal.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        BigDecimal planned = nvl(plannedTotalInterest).setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        BigDecimal paid = nvl(paidInterest).setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        BigDecimal loss = planned.subtract(demandInterest).max(BigDecimal.ZERO)
                .setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);

        BigDecimal recoverAmount;
        BigDecimal settlementDelta;
        BigDecimal actualReceipt;

        if (recoverPaidInterest) {
            BigDecimal delta = demandInterest.subtract(paid).setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            if (delta.compareTo(BigDecimal.ZERO) < 0) {
                recoverAmount = delta.negate().setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            } else {
                recoverAmount = BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            }
            settlementDelta = delta;
            actualReceipt = scaledPrincipal.add(delta).setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        } else {
            recoverAmount = BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            settlementDelta = demandInterest.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            actualReceipt = scaledPrincipal.add(demandInterest).setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        }

        return EarlyWithdrawCalculation.builder()
                .heldDays(heldDays)
                .demandYearDays(demandYearDays)
                .plannedTotalInterest(planned)
                .demandInterest(demandInterest)
                .lossInterest(loss)
                .paidInterest(paid)
                .recoverAmount(recoverAmount)
                .settlementInterestDelta(settlementDelta)
                .actualReceipt(actualReceipt)
                .build();
    }

    public static long resolveDemandYearDays(String currencyCode) {
        if (currencyCode == null) {
            return 365L;
        }
        String normalized = currencyCode.trim().toUpperCase();
        return ("USD".equals(normalized) || "EUR".equals(normalized)) ? 360L : 365L;
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
