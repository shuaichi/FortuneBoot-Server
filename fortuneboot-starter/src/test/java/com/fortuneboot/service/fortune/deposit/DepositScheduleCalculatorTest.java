package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T-02 计息内核单测：§2.2 计息公式 + §2.3 付息日历全部口径。
 */
class DepositScheduleCalculatorTest {

    private final DepositScheduleCalculator calculator = new DepositScheduleCalculator();

    @Test
    @DisplayName("golden 薛单：170000/9%/2026-12-07/6个月/月付/10号 6期一字不差")
    void golden_xueDeposit() {
        DepositScheduleCommand cmd = periodic("170000", "9.00", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 10);
        DepositSchedulePlan plan = calculator.calculate(cmd);

        assertThat(plan.getMaturityDate()).isEqualTo(LocalDate.of(2027, 6, 7));
        assertThat(plan.getInstallments()).hasSize(6);
        assertThat(plan.getInstallments().stream().map(DepositScheduleInstallment::getDays))
                .containsExactly(34, 31, 28, 31, 30, 28);
        assertThat(plan.getInstallments().stream().map(i -> i.getInterestAmount().toPlainString()))
                .containsExactly("1425.21", "1299.45", "1173.70", "1299.45", "1257.53", "1173.70");
        assertThat(plan.getInstallments().stream().map(DepositScheduleInstallment::getDueDate))
                .containsExactly(
                        LocalDate.of(2027, 1, 10), LocalDate.of(2027, 2, 10), LocalDate.of(2027, 3, 10),
                        LocalDate.of(2027, 4, 10), LocalDate.of(2027, 5, 10), LocalDate.of(2027, 6, 7));
        // 只有最后一期带本金
        assertThat(plan.getInstallments().subList(0, 5).stream()
                .allMatch(i -> i.getPrincipalAmount().compareTo(BigDecimal.ZERO) == 0)).isTrue();
        assertThat(plan.getInstallments().get(5).getPrincipalAmount())
                .isEqualByComparingTo(new BigDecimal("170000"));
        assertThat(plan.getTotalInterest()).isEqualByComparingTo(new BigDecimal("7629.04"));
    }

    @Test
    @DisplayName("到期一次还本付息：100000/3%/12个月 → 1期 利息3000 到期日=2027-01-01 本金100000")
    void maturityOneTime() {
        DepositScheduleCommand cmd = DepositScheduleCommand.builder()
                .principal(new BigDecimal("100000"))
                .annualRate(new BigDecimal("3"))
                .startDate(LocalDate.of(2026, 1, 1))
                .termMonths(12)
                .interestType(DepositInterestTypeEnum.MATURITY.getValue())
                .build();
        DepositSchedulePlan plan = calculator.calculate(cmd);

        assertThat(plan.getMaturityDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(plan.getInstallments()).hasSize(1);
        DepositScheduleInstallment only = plan.getInstallments().get(0);
        assertThat(only.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(only.getDays()).isEqualTo(365);
        assertThat(only.getInterestAmount()).isEqualByComparingTo(new BigDecimal("3000.00"));
        assertThat(only.getPrincipalAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(plan.getTotalInterest()).isEqualByComparingTo(new BigDecimal("3000.00"));
    }

    @Test
    @DisplayName("按季：2026-12-07起/9%/12个月/季付/10号 → 4期 03-10/06-10/09-10/12-07")
    void quarterly() {
        DepositScheduleCommand cmd = periodic("170000", "9.00", "2026-12-07", 12,
                DepositPayFrequencyEnum.QUARTERLY, 10);
        DepositSchedulePlan plan = calculator.calculate(cmd);

        assertThat(plan.getInstallments()).hasSize(4);
        assertThat(plan.getInstallments().stream().map(DepositScheduleInstallment::getDueDate))
                .containsExactly(
                        LocalDate.of(2027, 3, 10), LocalDate.of(2027, 6, 10),
                        LocalDate.of(2027, 9, 10), LocalDate.of(2027, 12, 7));
        assertThat(plan.getInstallments().get(3).getPrincipalAmount())
                .isEqualByComparingTo(new BigDecimal("170000"));
    }

    @Test
    @DisplayName("按年：2026-12-07起/9%/12个月/年付/10号 → 1期（候选12-10晚于到期12-07被舍）")
    void yearlyCandidateAfterMaturity() {
        DepositScheduleCommand cmd = periodic("170000", "9.00", "2026-12-07", 12,
                DepositPayFrequencyEnum.YEARLY, 10);
        DepositSchedulePlan plan = calculator.calculate(cmd);

        assertThat(plan.getInstallments()).hasSize(1);
        DepositScheduleInstallment only = plan.getInstallments().get(0);
        assertThat(only.getDueDate()).isEqualTo(LocalDate.of(2027, 12, 7));
        assertThat(only.getDays()).isEqualTo(365);
        assertThat(only.getPrincipalAmount()).isEqualByComparingTo(new BigDecimal("170000"));
    }

    @Test
    @DisplayName("月末钳制：2027-01-31 + 1个月 → 到期2027-02-28；payDay=31在2月→02-28")
    void monthEndClamp() {
        DepositScheduleCommand maturityCmd = DepositScheduleCommand.builder()
                .principal(new BigDecimal("10000")).annualRate(new BigDecimal("3"))
                .startDate(LocalDate.of(2027, 1, 31)).termMonths(1)
                .interestType(DepositInterestTypeEnum.MATURITY.getValue()).build();
        assertThat(calculator.calculate(maturityCmd).getMaturityDate()).isEqualTo(LocalDate.of(2027, 2, 28));

        DepositScheduleCommand payCmd = periodic("10000", "3.00", "2026-12-31", 3,
                DepositPayFrequencyEnum.MONTHLY, 31);
        DepositSchedulePlan plan = calculator.calculate(payCmd);
        assertThat(plan.getInstallments().stream().map(DepositScheduleInstallment::getDueDate))
                .contains(LocalDate.of(2027, 2, 28));
    }

    @Test
    @DisplayName("首期边界（次月付息日付）：12-20→01-10(21天) / 12-01→01-10(40天) / 12-30→01-10(11天)")
    void firstPeriodBoundary() {
        String[] starts = {"2026-12-20", "2026-12-01", "2026-12-30"};
        int[] days = {21, 40, 11};
        for (int k = 0; k < starts.length; k++) {
            DepositSchedulePlan plan = calculator.calculate(
                    periodic("170000", "9.00", starts[k], 6, DepositPayFrequencyEnum.MONTHLY, 10));
            DepositScheduleInstallment first = plan.getInstallments().get(0);
            assertThat(first.getDueDate()).as("起存日 %s 首期付息日", starts[k])
                    .isEqualTo(LocalDate.of(2027, 1, 10));
            assertThat(first.getDays()).as("起存日 %s 首期天数", starts[k]).isEqualTo(days[k]);
        }
    }

    @Test
    @DisplayName("末期正好是付息日：2026-12-10存/月付/10号/12个月 → 12期 最后dueDate=到期日且带本金")
    void lastPeriodEqualsPayDay() {
        DepositSchedulePlan plan = calculator.calculate(
                periodic("120000", "3.00", "2026-12-10", 12, DepositPayFrequencyEnum.MONTHLY, 10));
        assertThat(plan.getInstallments()).hasSize(12);
        DepositScheduleInstallment last = plan.getInstallments().get(11);
        assertThat(last.getDueDate()).isEqualTo(LocalDate.of(2027, 12, 10));
        assertThat(last.getDueDate()).isEqualTo(plan.getMaturityDate());
        assertThat(last.getPrincipalAmount()).isEqualByComparingTo(new BigDecimal("120000"));
    }

    @Test
    @DisplayName("四舍五入边界：利息恰好 .005 → HALF_UP 进位")
    void roundingHalfUp() {
        // 365 × 0.50% × 1天 / 365 = 0.005 → 0.01
        DepositSchedulePlan plan = calculator.calculate(
                periodic("365", "0.50", "2026-01-31", 1, DepositPayFrequencyEnum.MONTHLY, 1));
        DepositScheduleInstallment first = plan.getInstallments().get(0);
        assertThat(first.getDays()).isEqualTo(1);
        assertThat(first.getInterestAmount()).isEqualByComparingTo(new BigDecimal("0.01"));
    }

    @Test
    @DisplayName("非法入参：本金≤0 / 利率≤0或>100 / 期限<1 / 按期付息缺频率 / payDay不在1~31 → 业务异常")
    void invalidInputs() {
        assertThatThrownBy(() -> calculator.calculate(periodic("0", "9", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("-1", "9", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "0", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "101", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "9", "2026-12-07", 0,
                DepositPayFrequencyEnum.MONTHLY, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "9", "2026-12-07", 6,
                null, 10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "9", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 32))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> calculator.calculate(periodic("1000", "9", "2026-12-07", 6,
                DepositPayFrequencyEnum.MONTHLY, 0))).isInstanceOf(ApiException.class);
    }

    private static DepositScheduleCommand periodic(String principal, String rate, String start,
                                                   int termMonths, DepositPayFrequencyEnum freq, Integer payDay) {
        return DepositScheduleCommand.builder()
                .principal(new BigDecimal(principal))
                .annualRate(new BigDecimal(rate))
                .startDate(LocalDate.parse(start))
                .termMonths(termMonths)
                .interestType(DepositInterestTypeEnum.PERIODIC.getValue())
                .payFrequency(freq == null ? null : freq.getValue())
                .payDay(payDay)
                .build();
    }
}
