package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * E：提前 7 天确认（含带本金的末期/到期一次）。时钟固定 2026-12-18。
 */
class DepositEarlyConfirmTest extends DepositIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    @Autowired FortuneDepositService service;
    @Autowired com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo installmentRepo;

    private FortuneDepositDetailVo createXue() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L);
        cmd.setDepositName("薛的6月期9%存单");
        cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000"));
        cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7));
        cmd.setTermMonths(6);
        cmd.setInterestType(com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum.MONTHLY.getValue());
        cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        return service.add(cmd);
    }

    private FortuneDepositConfirmCommand confirmCmd(Long depositId, Long installmentId) {
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L);
        c.setDepositId(depositId);
        c.setInstallmentId(installmentId);
        return c; // confirmDate=null → 服务器当前时间到秒
    }

    private void setDue(Long installmentId, LocalDate due) {
        jdbc.update("update fortune_deposit_installment set due_date=? where installment_id=?",
                due.toString(), installmentId);
    }

    @Test
    @DisplayName("提醒：today+7利息进(earlyDays=7/early文案)，today+8不进，today+3带本金进(early文案)")
    void remindersWindow() {
        FortuneDepositDetailVo vo = createXue();
        var rows = installmentRepo.listByDepositId(vo.getDepositId());
        Long interestId = rows.get(0).getInstallmentId();          // 纯利息（无本金）
        Long finalId = rows.get(rows.size() - 1).getInstallmentId(); // 带本金末期

        // 默认 future 都 > today+7 → 无提醒
        assertThat(service.reminders(901L)).isEmpty();

        setDue(interestId, TODAY.plusDays(7));
        List<FortuneDepositReminderVo> r1 = service.reminders(901L);
        assertThat(r1).hasSize(1);
        assertThat(r1.get(0).getEarlyDays()).isEqualTo(7);
        assertThat(r1.get(0).getOverdueDays()).isZero();
        assertThat(r1.get(0).getText()).contains("已提前到账", "距付息日还有 7 天");
        // P2-1：提醒行带 seq（第1期=1），且与 installmentId 不同（弹窗显示「第1期」而非「第N期id」）
        assertThat(r1.get(0).getSeq()).isEqualTo(1);
        assertThat(r1.get(0).getSeq()).isNotEqualTo(r1.get(0).getInstallmentId());

        // +8 不进
        setDue(interestId, TODAY.plusDays(8));
        assertThat(service.reminders(901L)).isEmpty();

        // +3 带本金也进，用 maturity early 文案
        setDue(finalId, TODAY.plusDays(3));
        List<FortuneDepositReminderVo> r2 = service.reminders(901L);
        assertThat(r2).hasSize(1);
        assertThat(r2.get(0).getEarlyDays()).isEqualTo(3);
        assertThat(r2.get(0).getText()).contains("即将到期", "还有 3 天");
    }

    @Test
    @DisplayName("护栏：today+8 → 33013；today+7 可确认")
    void confirmGuard() {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();

        setDue(firstId, TODAY.plusDays(8));
        assertThatThrownBy(() -> service.confirmInstallment(confirmCmd(vo.getDepositId(), firstId)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_CONFIRM_TOO_EARLY);

        setDue(firstId, TODAY.plusDays(7));
        var result = service.confirmInstallment(confirmCmd(vo.getDepositId(), firstId));
        assertThat(result.getInterestBillId()).isNotNull();
        // 流水 trade_time 精确到秒（非 00:00:00 的一天起点，而是服务器当前秒）
        String tradeTime = jdbc.queryForObject(
                "select trade_time from fortune_bill where bill_id=?", String.class, result.getInterestBillId());
        assertThat(tradeTime).contains(":");
    }

    @Test
    @DisplayName("带本金末期提前3天确认：成功且存单提前MATURED、本金转账单生成")
    void confirmFinalEarly() {
        FortuneDepositDetailVo vo = createXue();
        var rows = installmentRepo.listByDepositId(vo.getDepositId());
        Long finalId = rows.get(rows.size() - 1).getInstallmentId();
        setDue(finalId, TODAY.plusDays(3));

        var result = service.confirmInstallment(confirmCmd(vo.getDepositId(), finalId));
        assertThat(result.getPrincipalBillId()).isNotNull();
        assertThat(result.getDepositStatus()).isEqualTo(DepositStatusEnum.MATURED.getValue());
        assertThat(new BigDecimal(jdbc.queryForObject(
                "select amount from fortune_bill where bill_id=?", String.class, result.getPrincipalBillId())))
                .isEqualByComparingTo("170000");
    }
}
