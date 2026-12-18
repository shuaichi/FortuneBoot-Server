package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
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
 * P1-1 越权回归：bookId 与存单归属必须校验，跨账本一律 33001 且无副作用。
 */
class DepositBookScopeTest extends DepositIntegrationTestBase {

    private static final long FOREIGN_BOOK = 902L;

    @Autowired FortuneDepositService service;
    @Autowired FortuneDepositInstallmentRepo installmentRepo;

    private FortuneDepositDetailVo createInBook901() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L);
        cmd.setDepositName("薛的6月期9%存单");
        cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000"));
        cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7));
        cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        return service.add(cmd);
    }

    private void assert33001(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_NOT_FOUND);
    }

    private FortuneDepositConfirmCommand confirmCmd(long bookId, Long depositId, Long installmentId) {
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(bookId);
        c.setDepositId(depositId);
        c.setInstallmentId(installmentId);
        c.setConfirmDate(LocalDateTime.of(2027, 1, 10, 0, 0));
        return c;
    }

    private FortuneDepositEarlyWithdrawCommand withdrawCmd(long bookId, Long depositId) {
        FortuneDepositEarlyWithdrawCommand c = new FortuneDepositEarlyWithdrawCommand();
        c.setBookId(bookId);
        c.setDepositId(depositId);
        c.setWithdrawDate(LocalDate.of(2027, 3, 20));
        c.setRecoverPaidInterest(true);
        return c;
    }

    @Test
    @DisplayName("#1 detail(902, 901的单) -> 33001")
    void detailForeignBook() {
        FortuneDepositDetailVo vo = createInBook901();
        assert33001(() -> service.detail(FOREIGN_BOOK, vo.getDepositId()));
    }

    @Test
    @DisplayName("#2 confirmInstallment(902) -> 33001，期次仍PENDING、无流水、余额不变")
    void confirmForeignBookNoSideEffect() {
        FortuneDepositDetailVo vo = createInBook901();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        int billsBefore = DepositTestSupport.count(jdbc, "fortune_bill");
        BigDecimal balanceBefore = DepositTestSupport.balance(jdbc, 1001L);

        assert33001(() -> service.confirmInstallment(confirmCmd(FOREIGN_BOOK, vo.getDepositId(), firstId)));

        assertThat(jdbc.queryForObject("select status from fortune_deposit_installment where installment_id=?",
                Integer.class, firstId)).isEqualTo(1);
        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isEqualTo(billsBefore);
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo(balanceBefore);
    }

    @Test
    @DisplayName("#3 addExtraInterest(902) -> 33001，bill数不变、extra无记录")
    void extraForeignBookNoSideEffect() {
        FortuneDepositDetailVo vo = createInBook901();
        int billsBefore = DepositTestSupport.count(jdbc, "fortune_bill");
        FortuneDepositExtraCommand c = new FortuneDepositExtraCommand();
        c.setBookId(FOREIGN_BOOK);
        c.setDepositId(vo.getDepositId());
        c.setAmount(new BigDecimal("1700"));

        assert33001(() -> service.addExtraInterest(c));

        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isEqualTo(billsBefore);
        assertThat(DepositTestSupport.count(jdbc, "fortune_deposit_extra")).isZero();
    }

    @Test
    @DisplayName("#4 previewEarlyWithdraw(902) -> 33001")
    void previewForeignBook() {
        FortuneDepositDetailVo vo = createInBook901();
        assert33001(() -> service.previewEarlyWithdraw(withdrawCmd(FOREIGN_BOOK, vo.getDepositId())));
    }

    @Test
    @DisplayName("#5 earlyWithdraw(902) -> 33001，存单仍ACTIVE、期次PENDING、余额不变")
    void withdrawForeignBookNoSideEffect() {
        FortuneDepositDetailVo vo = createInBook901();
        List<FortuneDepositInstallmentEntity> rows = installmentRepo.listByDepositId(vo.getDepositId());
        int billsBefore = DepositTestSupport.count(jdbc, "fortune_bill");
        BigDecimal balanceBefore = DepositTestSupport.balance(jdbc, 1001L);

        assert33001(() -> service.earlyWithdraw(withdrawCmd(FOREIGN_BOOK, vo.getDepositId())));

        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(DepositStatusEnum.ACTIVE.getValue());
        assertThat(jdbc.queryForObject("select status from fortune_deposit_installment where installment_id=?",
                Integer.class, rows.get(0).getInstallmentId())).isEqualTo(1);
        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isEqualTo(billsBefore);
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo(balanceBefore);
    }

    @Test
    @DisplayName("#6 voidDeposit(902, 901的单) -> 33001（回归保护）")
    void voidForeignBook() {
        FortuneDepositDetailVo vo = createInBook901();
        assert33001(() -> service.voidDeposit(FOREIGN_BOOK, vo.getDepositId()));
    }

    @Test
    @DisplayName("#7 同 book 901 正常 detail(901, id) 返回，防校验写反")
    void detailOwnBookOk() {
        FortuneDepositDetailVo vo = createInBook901();
        FortuneDepositDetailVo result = service.detail(901L, vo.getDepositId());
        assertThat(result.getDepositId()).isEqualTo(vo.getDepositId());
        assertThat(result.getDepositName()).isEqualTo("薛的6月期9%存单");
    }

    @Test
    @DisplayName("#8 detail(901, 不存在 depositId) -> 33001")
    void detailNotFound() {
        assert33001(() -> service.detail(901L, 999999L));
    }
}
