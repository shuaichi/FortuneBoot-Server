package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.domain.dto.fortune.deposit.EarlyWithdrawCalculation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** T-07 提前支取试算 golden 数字核对（纯函数）。 */
class DepositEarlyWithdrawCalculatorTest {

    private final DepositEarlyWithdrawCalculator calculator = new DepositEarlyWithdrawCalculator();

    private EarlyWithdrawCalculation calc(boolean recover) {
        return calculator.calculate(
                new BigDecimal("170000"), LocalDate.of(2026, 12, 7), LocalDate.of(2027, 3, 20),
                new BigDecimal("0.35"), new BigDecimal("7629.04"), new BigDecimal("2724.66"), recover);
    }

    @Test
    @DisplayName("金先生单：held103/I167.90/loss7461.14/paid2724.66/recover2556.76/actual167443.24")
    void goldenWithRecover() {
        EarlyWithdrawCalculation r = calc(true);
        assertThat(r.getHeldDays()).isEqualTo(103);
        assertThat(r.getDemandInterest()).isEqualByComparingTo("167.90");
        assertThat(r.getPlannedTotalInterest()).isEqualByComparingTo("7629.04");
        assertThat(r.getLossInterest()).isEqualByComparingTo("7461.14");
        assertThat(r.getPaidInterest()).isEqualByComparingTo("2724.66");
        assertThat(r.getRecoverAmount()).isEqualByComparingTo("2556.76");
        assertThat(r.getActualReceipt()).isEqualByComparingTo("167443.24");
    }

    @Test
    @DisplayName("不勾选：recover=0/actual=170167.90/positiveIncome=I")
    void goldenWithoutRecover() {
        EarlyWithdrawCalculation r = calc(false);
        assertThat(r.getRecoverAmount()).isEqualByComparingTo("0");
        assertThat(r.getActualReceipt()).isEqualByComparingTo("170167.90");
        assertThat(r.getPositiveIncome()).isEqualByComparingTo("167.90");
    }
}
