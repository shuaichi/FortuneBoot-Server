package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0-2 派息预览：预览结果 == 建单后详情；且预览零落库副作用。
 */
class DepositPreviewScheduleTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired FortuneDepositInstallmentRepo installmentRepo;

    private DepositPreviewScheduleCommand xuePreview() {
        DepositPreviewScheduleCommand c = new DepositPreviewScheduleCommand();
        c.setBookId(901L);
        c.setPrincipal(new BigDecimal("170000"));
        c.setAnnualRate(new BigDecimal("9.00"));
        c.setStartDate(LocalDate.of(2026, 12, 7));
        c.setTermMonths(6);
        c.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        c.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        c.setPayDay(10);
        return c;
    }

    private FortuneDepositAddCommand xueAdd() {
        FortuneDepositAddCommand c = new FortuneDepositAddCommand();
        c.setBookId(901L);
        c.setDepositName("薛的6月期9%存单");
        c.setBankAccountId(1001L);
        c.setPrincipal(new BigDecimal("170000"));
        c.setAnnualRate(new BigDecimal("9.00"));
        c.setStartDate(LocalDate.of(2026, 12, 7));
        c.setTermMonths(6);
        c.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        c.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        c.setPayDay(10);
        c.setRequestId(UUID.randomUUID().toString());
        return c;
    }

    @Test
    @DisplayName("薛单 golden：6期逐字段+总利息7629.04+到期2027-06-07+末期本金170000")
    void golden() {
        DepositSchedulePreviewVo vo = service.previewSchedule(xuePreview());
        assertThat(vo.getMaturityDate()).isEqualTo(LocalDate.of(2027, 6, 7));
        assertThat(vo.getInstallmentCount()).isEqualTo(6);
        assertThat(vo.getTotalInterest()).isEqualByComparingTo("7629.04");
        assertThat(vo.getInstallments()).hasSize(6);
        assertThat(vo.getInstallments().stream().map(i -> i.getInterestAmount().toPlainString()))
                .containsExactly("1425.21", "1299.45", "1173.70", "1299.45", "1257.53", "1173.70");
        assertThat(vo.getInstallments().stream().map(i -> i.getDays()))
                .containsExactly(34, 31, 28, 31, 30, 28);
        assertThat(vo.getInstallments().subList(0, 5).stream()
                .map(i -> i.getPrincipalAmount())
                .allMatch(p -> p.compareTo(BigDecimal.ZERO) == 0)).isTrue();
        assertThat(vo.getInstallments().get(5).getPrincipalAmount())
                .isEqualByComparingTo("170000");
    }

    @Test
    @DisplayName("一致性：preview 每期逐字段 == add 后 detail.installments")
    void previewEqualsSavedDetail() {
        DepositSchedulePreviewVo preview = service.previewSchedule(xuePreview());
        FortuneDepositDetailVo saved = service.add(xueAdd());

        assertThat(saved.getInstallments()).hasSize(preview.getInstallments().size());
        for (int i = 0; i < preview.getInstallments().size(); i++) {
            DepositSchedulePreviewVo.InstallmentVo p = preview.getInstallments().get(i);
            FortuneDepositDetailVo.InstallmentVo d = saved.getInstallments().get(i);
            assertThat(d.getSeq()).isEqualTo(p.getSeq());
            assertThat(d.getPeriodStart()).isEqualTo(p.getPeriodStart());
            assertThat(d.getDueDate()).isEqualTo(p.getDueDate());
            assertThat(d.getDays()).isEqualTo(p.getDays());
            assertThat(d.getInterestAmount()).isEqualByComparingTo(p.getInterestAmount());
            assertThat(d.getPrincipalAmount()).isEqualByComparingTo(p.getPrincipalAmount());
        }
        assertThat(saved.getTotalInterest()).isEqualByComparingTo(preview.getTotalInterest());
        assertThat(saved.getMaturityDate()).isEqualTo(preview.getMaturityDate());
    }

    @Test
    @DisplayName("预览零落库副作用")
    void noSideEffect() {
        service.previewSchedule(xuePreview());
        assertThat(DepositTestSupport.count(jdbc, "fortune_deposit")).isZero();
        assertThat(DepositTestSupport.count(jdbc, "fortune_deposit_installment")).isZero();
        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isZero();
        assertThat(DepositTestSupport.count(jdbc, "fortune_account")).isEqualTo(2);
    }

    @Test
    @DisplayName("到期一次：1期、到期日带本金")
    void maturityOneTime() {
        DepositPreviewScheduleCommand c = xuePreview();
        c.setInterestType(DepositInterestTypeEnum.MATURITY.getValue());
        c.setPayFrequency(null);
        c.setPayDay(null);
        DepositSchedulePreviewVo vo = service.previewSchedule(c);
        assertThat(vo.getInstallments()).hasSize(1);
        assertThat(vo.getInstallments().get(0).getDueDate()).isEqualTo(LocalDate.of(2027, 6, 7));
        assertThat(vo.getInstallments().get(0).getPrincipalAmount()).isEqualByComparingTo("170000");
    }

    @Test
    @DisplayName("按季4期 / 按年1期")
    void quarterlyAndYearly() {
        DepositPreviewScheduleCommand q = xuePreview();
        q.setTermMonths(12);
        q.setPayFrequency(DepositPayFrequencyEnum.QUARTERLY.getValue());
        assertThat(service.previewSchedule(q).getInstallments()).hasSize(4);

        DepositPreviewScheduleCommand y = xuePreview();
        y.setTermMonths(12);
        y.setPayFrequency(DepositPayFrequencyEnum.YEARLY.getValue());
        assertThat(service.previewSchedule(y).getInstallments()).hasSize(1);
    }

    @Test
    @DisplayName("首期次月付息（12-20存/10号→2027-01-10）与月末钳制（payDay=31）")
    void firstPeriodAndMonthEnd() {
        DepositPreviewScheduleCommand c = xuePreview();
        c.setStartDate(LocalDate.of(2026, 12, 20));
        DepositSchedulePreviewVo vo = service.previewSchedule(c);
        assertThat(vo.getInstallments().get(0).getDueDate()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(vo.getInstallments().get(0).getDays()).isEqualTo(21);

        DepositPreviewScheduleCommand m = xuePreview();
        m.setStartDate(LocalDate.of(2026, 12, 31));
        m.setTermMonths(3);
        m.setPayDay(31);
        assertThat(service.previewSchedule(m).getInstallments().stream()
                .anyMatch(i -> i.getDueDate().equals(LocalDate.of(2027, 2, 28)))).isTrue();
    }
}
