package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 存单计息内核（纯函数，无 Spring / DB）。
 * <p>
 * 计息口径见任务清单 §2.2 / §2.3：
 * 年基 365 天，按实际天数逐段计息，HALF_UP 保留 2 位；
 * 全期总利息 = Σ 每期（四舍五入后的）利息。
 *
 * @author fortuneboot
 */
public class DepositScheduleCalculator {

    /**
     * 计算付息计划。不依赖"今天"，只做日期加减与金额计算。
     */
    public DepositSchedulePlan calculate(DepositScheduleCommand command) {
        validate(command);

        LocalDate startDate = command.getStartDate();
        LocalDate maturityDate = startDate.plusMonths(command.getTermMonths());
        BigDecimal principal = command.getPrincipal();
        BigDecimal annualRate = command.getAnnualRate();
        BigDecimal zero = BigDecimal.ZERO.setScale(DepositConstants.AMOUNT_SCALE);

        List<DepositScheduleInstallment> installments = new ArrayList<>();
        DepositInterestTypeEnum interestType = DepositInterestTypeEnum.getEnumByValue(command.getInterestType());

        if (interestType == DepositInterestTypeEnum.MATURITY) {
            // 到期一次还本付息：只有 1 期，到期日一次给「本金 + 利息」
            int days = daysBetween(startDate, maturityDate);
            installments.add(installment(1, startDate, maturityDate, days,
                    calcInterest(principal, annualRate, days), principal));
        } else {
            buildPeriodicInstallments(command, startDate, maturityDate, principal, annualRate, zero, installments);
        }

        BigDecimal totalInterest = BigDecimal.ZERO;
        for (DepositScheduleInstallment item : installments) {
            totalInterest = totalInterest.add(item.getInterestAmount());
        }
        return DepositSchedulePlan.builder()
                .maturityDate(maturityDate)
                .installments(List.copyOf(installments))
                .totalInterest(totalInterest.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING))
                .build();
    }

    /**
     * 按期付息：候选期从「起存月 + 步长 N 个月」开始，之后每 N 个月一个。
     * <ul>
     *   <li>候选付息日 &lt; 到期日：普通付息期（只付息）；</li>
     *   <li>候选付息日 = 到期日：该期即最后一期，含本金；</li>
     *   <li>候选付息日 &gt; 到期日：把本期 due 截到到期日，含本金并结束；</li>
     *   <li>第一个候选就 &gt;= 到期日（如按年1年期）：只生成 1 期，到期日一次给。</li>
     * </ul>
     */
    private void buildPeriodicInstallments(DepositScheduleCommand command, LocalDate startDate,
                                           LocalDate maturityDate, BigDecimal principal, BigDecimal annualRate,
                                           BigDecimal zero, List<DepositScheduleInstallment> installments) {
        int step = DepositPayFrequencyEnum.getEnumByValue(command.getPayFrequency()).getStepMonths();
        int payDay = command.getPayDay();
        LocalDate periodStart = startDate;
        int seq = 1;
        int monthOffset = step;

        while (true) {
            LocalDate candidate = payDateOf(startDate, monthOffset, payDay);
            if (candidate.isBefore(maturityDate)) {
                int days = daysBetween(periodStart, candidate);
                installments.add(installment(seq++, periodStart, candidate, days,
                        calcInterest(principal, annualRate, days), zero));
                periodStart = candidate;
                monthOffset += step;
                continue;
            }
            // 候选 >= 到期日：本期截到到期日并含本金，结束
            int days = daysBetween(periodStart, maturityDate);
            installments.add(installment(seq, periodStart, maturityDate, days,
                    calcInterest(principal, annualRate, days), principal));
            return;
        }
    }

    /** 起存月 + offset 个月的 payDay（当月无该日则取月末）。 */
    private LocalDate payDateOf(LocalDate startDate, int monthOffset, int payDay) {
        YearMonth month = YearMonth.from(startDate).plusMonths(monthOffset);
        int day = Math.min(payDay, month.lengthOfMonth());
        return month.atDay(day);
    }

    private int daysBetween(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        return days < 0 ? 0 : (int) days;
    }

    /** 每期利息 = 本金 × 年利率(%) ÷ 100 ÷ 365 × 实际天数，HALF_UP 2位。 */
    private BigDecimal calcInterest(BigDecimal principal, BigDecimal annualRate, int days) {
        BigDecimal divisor = DepositConstants.PERCENT_BASE
                .multiply(BigDecimal.valueOf(DepositConstants.DAYS_PER_YEAR));
        return principal.multiply(annualRate)
                .multiply(BigDecimal.valueOf(days))
                .divide(divisor, DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
    }

    private DepositScheduleInstallment installment(int seq, LocalDate periodStart, LocalDate dueDate,
                                                   int days, BigDecimal interest, BigDecimal principalAmount) {
        return DepositScheduleInstallment.builder()
                .seq(seq)
                .periodStart(periodStart)
                .dueDate(dueDate)
                .days(days)
                .interestAmount(interest)
                .principalAmount(principalAmount)
                .build();
    }

    private void validate(DepositScheduleCommand command) {
        if (command == null || Objects.isNull(command.getPrincipal())
                || command.getPrincipal().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "本金必须大于0");
        }
        if (Objects.isNull(command.getAnnualRate())
                || command.getAnnualRate().compareTo(BigDecimal.ZERO) <= 0
                || command.getAnnualRate().compareTo(DepositConstants.MAX_ANNUAL_RATE) > 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "年利率必须在 (0,100] 之间");
        }
        if (Objects.isNull(command.getStartDate())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "起存日不能为空");
        }
        if (Objects.isNull(command.getTermMonths())
                || command.getTermMonths() < DepositConstants.MIN_TERM_MONTHS
                || command.getTermMonths() > DepositConstants.MAX_TERM_MONTHS) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "期限必须在 1~360 个月之间");
        }
        if (Objects.isNull(command.getInterestType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "付息方式不能为空");
        }
        DepositInterestTypeEnum.getEnumByValue(command.getInterestType());
        if (command.getInterestType().equals(DepositInterestTypeEnum.PERIODIC.getValue())) {
            if (Objects.isNull(command.getPayFrequency())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "按期付息必须指定付息频率");
            }
            DepositPayFrequencyEnum.getEnumByValue(command.getPayFrequency());
            if (Objects.isNull(command.getPayDay())
                    || command.getPayDay() < DepositConstants.MIN_PAY_DAY
                    || command.getPayDay() > DepositConstants.MAX_PAY_DAY) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "付息日必须在 1~31 之间");
            }
        }
    }
}
