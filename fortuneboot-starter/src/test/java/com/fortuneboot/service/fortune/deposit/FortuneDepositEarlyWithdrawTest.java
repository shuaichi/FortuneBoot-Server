package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawPreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T-07 提前支取集成测试（薛单 C=2724.66，支取 2027-03-20）。
 */
public class FortuneDepositEarlyWithdrawTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired FortuneDepositInstallmentRepo installmentRepo;

    /** 建薛单并确认前2期 → C=2724.66。 */
    private FortuneDepositDetailVo prepareWithTwoConfirmed() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L); cmd.setDepositName("薛的6月期9%存单"); cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000")); cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7)); cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue()); cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        FortuneDepositDetailVo vo = service.add(cmd);
        List<FortuneDepositInstallmentEntity> rows = installmentRepo.listByDepositId(vo.getDepositId());
        for (int i = 0; i < 2; i++) {
            // E 护栏：付息日前7天才可确认，把要确认的期次付息日提前
            jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?",
                    rows.get(i).getInstallmentId());
            FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
            c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(rows.get(i).getInstallmentId());
            c.setConfirmDate(i == 0 ? LocalDateTime.of(2027, 1, 10, 0, 0) : LocalDateTime.of(2027, 2, 10, 0, 0));
            service.confirmInstallment(c);
        }
        return vo;
    }

    private FortuneDepositEarlyWithdrawCommand withdrawCmd(Long depositId, boolean recover) {
        FortuneDepositEarlyWithdrawCommand c = new FortuneDepositEarlyWithdrawCommand();
        c.setBookId(901L); c.setDepositId(depositId);
        c.setWithdrawDate(LocalDate.of(2027, 3, 20));
        c.setDemandAnnualRate(new BigDecimal("0.35"));
        c.setRecoverPaidInterest(recover);
        return c;
    }

    @Test
    @DisplayName("试算：held103/I167.90/planned7629.04/loss7461.14/paid2724.66/recover2556.76/actual167443.24，且不落库")
    void preview() {
        FortuneDepositDetailVo vo = prepareWithTwoConfirmed();
        int billsBefore = DepositTestSupport.count(jdbc, "fortune_bill");
        FortuneDepositEarlyWithdrawPreviewVo p = service.previewEarlyWithdraw(withdrawCmd(vo.getDepositId(), true));
        assertThat(p.getHeldDays()).isEqualTo(103);
        assertThat(p.getDemandInterest()).isEqualByComparingTo("167.90");
        assertThat(p.getPlannedTotalInterest()).isEqualByComparingTo("7629.04");
        assertThat(p.getLossInterest()).isEqualByComparingTo("7461.14");
        assertThat(p.getPaidInterest()).isEqualByComparingTo("2724.66");
        assertThat(p.getRecoverAmount()).isEqualByComparingTo("2556.76");
        assertThat(p.getActualReceipt()).isEqualByComparingTo("167443.24");
        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isEqualTo(billsBefore);
    }

    @Test
    @DisplayName("勾选确认：转账170000+负收入-2556.76/存单停用/余额0/期次作废/状态已提前支取")
    void withdrawWithRecover() {
        FortuneDepositDetailVo vo = prepareWithTwoConfirmed();
        FortuneDepositEarlyWithdrawVo result = service.earlyWithdraw(withdrawCmd(vo.getDepositId(), true));

        assertThat(result.getDepositStatus()).isEqualTo(DepositStatusEnum.EARLY_WITHDRAWN.getValue());
        assertThat(result.getBillIds()).hasSize(2);
        // 一转账一负收入
        Integer transfer = jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=3", Integer.class, vo.getDepositId());
        assertThat(transfer).isEqualTo(2); // 建单1 + 支取1
        BigDecimal minAmount = jdbc.queryForObject("select min(amount) from fortune_bill where deposit_id=? and bill_type=2", BigDecimal.class, vo.getDepositId());
        assertThat(minAmount).isEqualByComparingTo("-2556.76");
        // 账户停用、余额0
        assertThat(jdbc.queryForObject("select enable from fortune_account where account_id=?", Boolean.class, vo.getDepositAccountId())).isFalse();
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("0.00");
        // 存单状态
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?", Integer.class, vo.getDepositId()))
                .isEqualTo(DepositStatusEnum.EARLY_WITHDRAWN.getValue());
        // 剩余期数 0
        assertThat(service.detail(901L, vo.getDepositId()).getRemainingInstallmentCount()).isZero();
        // 重复支取拒绝
        assertThatThrownBy(() -> service.earlyWithdraw(withdrawCmd(vo.getDepositId(), true))).isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("不勾选：另记正收入167.90，不冲回；整单收入净额=167.90，支出=0")
    void withdrawWithoutRecover() {
        FortuneDepositDetailVo vo = prepareWithTwoConfirmed();
        service.earlyWithdraw(withdrawCmd(vo.getDepositId(), false));
        // 已收2724.66 + 本次记收入167.90 = 2892.56（账面收入流水合计）
        BigDecimal incomeSum = jdbc.queryForObject("select coalesce(sum(amount),0) from fortune_bill where deposit_id=? and bill_type=2", BigDecimal.class, vo.getDepositId());
        assertThat(incomeSum).isEqualByComparingTo("2892.56");
        // 支出流水（bill_type=1）恒为0
        Integer expense = jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=1", Integer.class, vo.getDepositId());
        assertThat(expense).isZero();
    }
}
