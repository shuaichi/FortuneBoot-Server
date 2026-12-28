package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.DepositDayCountEnum;
import com.fortuneboot.common.enums.fortune.DepositFundingModeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 存单计息与分期计划计算引擎（PRD v2.1 §1 #2 & §2.2）。
 * <p>
 * 支持三大标准计息基准：
 * 1. 对年对月（30/360，国内银行整存整取默认）：整期精确采用 本金 × 年利率 × 月数 / 12；
 *    非对齐付息日产生的零头破期采用国内商业银行标准（整月×30 + 零头实算天数）/ 360；
 * 2. Actual/365：本金 × 年利率 × 实际相隔天数 / 365；
 * 3. Actual/360：本金 × 年利率 × 实际相隔天数 / 360。
 */
@Component
public class DepositScheduleCalculator {

    private static final BigDecimal DIVISOR_36000 = BigDecimal.valueOf(36000L);
    private static final BigDecimal DIVISOR_36500 = BigDecimal.valueOf(36500L);

    public DepositSchedulePlan calculate(DepositScheduleCommand cmd) {
        validateParameters(cmd);

        BigDecimal principal = cmd.getPrincipal().setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        BigDecimal annualRate = cmd.getAnnualRate();
        LocalDate startDate = cmd.getStartDate();
        int termMonths = cmd.getTermMonths();
        LocalDate maturityDate = startDate.plusMonths(termMonths);

        DepositDayCountEnum dayCountEnum;
        try {
            dayCountEnum = DepositDayCountEnum.resolveOrDefault(cmd.getDayCountType(), cmd.getCurrencyCode());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "不支持的计息基准");
        }

        DepositFundingModeEnum fundingMode;
        try {
            fundingMode = DepositFundingModeEnum.resolveOrDefault(cmd.getFundingMode());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "不支持的入账方式");
        }

        boolean markHistorical = fundingMode == DepositFundingModeEnum.HISTORICAL_INIT
                && (cmd.getMarkHistoricalInstallmentsSettled() == null
                || Boolean.TRUE.equals(cmd.getMarkHistoricalInstallmentsSettled()));
        LocalDate today = cmd.getValuationToday() != null ? cmd.getValuationToday() : LocalDate.now();

        List<PeriodSlice> slices = buildSlices(startDate, maturityDate, termMonths,
                cmd.getInterestType(), cmd.getPayFrequency(), cmd.getPayDay());

        List<DepositScheduleInstallment> installments = new ArrayList<>(slices.size());
        BigDecimal totalInterest = BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);

        for (int i = 0; i < slices.size(); i++) {
            PeriodSlice slice = slices.get(i);
            boolean isFinal = (i == slices.size() - 1);
            int actualDays = (int) ChronoUnit.DAYS.between(slice.start(), slice.end());
            BigDecimal interest = computePeriodInterest(principal, annualRate, dayCountEnum, slice, actualDays);
            BigDecimal principalDue = isFinal ? principal : BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);

            // 【工程约束 / 防误报】历史存量存单补录（fundingMode=2）时：
            // 仅将起存日至今日前的纯利息历史期次（!isFinal && dueDate < today）标为 HISTORICAL_SETTLED(4)，
            // 末期含本金期次始终保留为 PENDING(1)，确保存续中存单在固定存款总账上的本金恒有标准到期回卡出口。
            DepositInstallmentStatusEnum initStatus = (!isFinal && markHistorical && slice.end().isBefore(today))
                    ? DepositInstallmentStatusEnum.HISTORICAL_SETTLED
                    : DepositInstallmentStatusEnum.PENDING;

            installments.add(DepositScheduleInstallment.builder()
                    .seq(i + 1)
                    .periodStart(slice.start())
                    .dueDate(slice.end())
                    .days(actualDays)
                    .interestAmount(interest)
                    .principalAmount(principalDue)
                    .initialStatus(initStatus.getValue())
                    .initialStatusDesc(initStatus.getDescription())
                    .build());
            totalInterest = totalInterest.add(interest);
        }

        return DepositSchedulePlan.builder()
                .maturityDate(maturityDate)
                .dayCountType(dayCountEnum.getValue())
                .dayCountTypeDesc(dayCountEnum.getDescription())
                .totalInterest(totalInterest.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING))
                .installmentCount(installments.size())
                .installments(installments)
                .build();
    }

    private void validateParameters(DepositScheduleCommand cmd) {
        if (cmd == null) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "计息参数不能为空");
        }
        if (cmd.getPrincipal() == null || cmd.getPrincipal().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
        }
        if (cmd.getAnnualRate() == null
                || cmd.getAnnualRate().compareTo(BigDecimal.ZERO) < 0
                || cmd.getAnnualRate().compareTo(DepositConstants.MAX_ANNUAL_RATE) > 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "年利率必须在 0% ~ 100% 之间");
        }
        if (cmd.getStartDate() == null) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "起存日不能为空");
        }
        if (cmd.getTermMonths() == null
                || cmd.getTermMonths() < DepositConstants.MIN_TERM_MONTHS
                || cmd.getTermMonths() > DepositConstants.MAX_TERM_MONTHS) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID,
                    "存期月数须在 " + DepositConstants.MIN_TERM_MONTHS + " ~ " + DepositConstants.MAX_TERM_MONTHS + " 之间");
        }
        DepositInterestTypeEnum interestType;
        try {
            interestType = DepositInterestTypeEnum.getEnumByValue(cmd.getInterestType());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "不支持的付息方式");
        }
        if (interestType == DepositInterestTypeEnum.PERIODIC) {
            try {
                DepositPayFrequencyEnum.getEnumByValue(cmd.getPayFrequency());
            } catch (IllegalArgumentException ex) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "按期付息必须指定合法的付息频率");
            }
            if (cmd.getPayDay() != null
                    && (cmd.getPayDay() < DepositConstants.MIN_PAY_DAY || cmd.getPayDay() > DepositConstants.MAX_PAY_DAY)) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "付息日必须在 1 ~ 31 之间");
            }
        }
    }

    private List<PeriodSlice> buildSlices(LocalDate startDate,
                                          LocalDate maturityDate,
                                          int termMonths,
                                          Integer interestTypeVal,
                                          Integer payFrequencyVal,
                                          Integer payDayVal) {
        DepositInterestTypeEnum interestType = DepositInterestTypeEnum.getEnumByValue(interestTypeVal);
        if (interestType == DepositInterestTypeEnum.MATURITY_ONCE) {
            return List.of(new PeriodSlice(startDate, maturityDate, termMonths));
        }

        DepositPayFrequencyEnum freq = DepositPayFrequencyEnum.getEnumByValue(payFrequencyVal);
        int stepMonths = freq.getStepMonths();
        int startDay = startDate.getDayOfMonth();
        boolean startIsMonthEnd = startDay == YearMonth.from(startDate).lengthOfMonth();
        int targetPayDay = payDayVal == null ? startDay : payDayVal;

        // 标准对年对月对齐路径（未改付息日，或月末起存配 >=startDay 的月末付息日）
        boolean alignedWithStart = Objects.equals(targetPayDay, startDay)
                || (startIsMonthEnd && targetPayDay >= startDay);

        List<PeriodSlice> slices = new ArrayList<>();
        if (alignedWithStart) {
            int consumedMonths = 0;
            LocalDate prev = startDate;
            while (consumedMonths < termMonths) {
                int step = Math.min(stepMonths, termMonths - consumedMonths);
                consumedMonths += step;
                LocalDate next = withClampedDay(YearMonth.from(startDate).plusMonths(consumedMonths), targetPayDay);
                if (consumedMonths == termMonths || next.isAfter(maturityDate)) {
                    next = maturityDate;
                }
                slices.add(new PeriodSlice(prev, next, step));
                prev = next;
            }
            return slices;
        }

        // 自定义异日付息路径（首尾可能存在破月零头期）
        LocalDate cursor = startDate;
        YearMonth firstYm = YearMonth.from(startDate);
        LocalDate firstCandidate;
        if (stepMonths == 1 && targetPayDay > startDay) {
            firstCandidate = withClampedDay(firstYm, targetPayDay);
        } else {
            firstCandidate = withClampedDay(firstYm.plusMonths(stepMonths), targetPayDay);
        }

        YearMonth anchorYm = YearMonth.from(firstCandidate);
        LocalDate nextDue = firstCandidate;
        while (nextDue.isBefore(maturityDate)) {
            slices.add(new PeriodSlice(cursor, nextDue, null));
            cursor = nextDue;
            anchorYm = anchorYm.plusMonths(stepMonths);
            nextDue = withClampedDay(anchorYm, targetPayDay);
        }
        if (cursor.isBefore(maturityDate)) {
            slices.add(new PeriodSlice(cursor, maturityDate, null));
        }
        return slices;
    }

    private BigDecimal computePeriodInterest(BigDecimal principal,
                                             BigDecimal annualRate,
                                             DepositDayCountEnum dayCountEnum,
                                             PeriodSlice slice,
                                             int actualDays) {
        if (annualRate.compareTo(BigDecimal.ZERO) == 0 || actualDays <= 0) {
            return BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        }
        return switch (dayCountEnum) {
            case THIRTY_360 -> {
                long interestDays360;
                if (slice.exactWholeMonths() != null) {
                    interestDays360 = slice.exactWholeMonths() * 30L;
                } else {
                    int wholeMonths = 0;
                    while (!slice.start().plusMonths(wholeMonths + 1L).isAfter(slice.end())) {
                        wholeMonths++;
                    }
                    long oddDays = ChronoUnit.DAYS.between(slice.start().plusMonths(wholeMonths), slice.end());
                    interestDays360 = wholeMonths * 30L + oddDays;
                }
                yield principal.multiply(annualRate)
                        .multiply(BigDecimal.valueOf(interestDays360))
                        .divide(DIVISOR_36000, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            }
            case ACTUAL_365 -> principal.multiply(annualRate)
                    .multiply(BigDecimal.valueOf(actualDays))
                    .divide(DIVISOR_36500, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            case ACTUAL_360 -> principal.multiply(annualRate)
                    .multiply(BigDecimal.valueOf(actualDays))
                    .divide(DIVISOR_36000, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
        };
    }

    private static LocalDate withClampedDay(YearMonth ym, int targetDay) {
        int clamped = Math.min(targetDay, ym.lengthOfMonth());
        return ym.atDay(clamped);
    }

    private record PeriodSlice(LocalDate start, LocalDate end, Integer exactWholeMonths) {
    }
}
