package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T-03 建单 + T-04 详情：真实 SQLite 事务。
 */
public class FortuneDepositAddTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService depositService;
    @Autowired FortuneAccountService accountService;
    @Autowired FortuneBillService billService;

    private FortuneDepositAddCommand xueCommand() {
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
        return cmd;
    }

    @Test
    @DisplayName("建薛单：主表字段/6期次/1转账流水/账户余额/总资产不变/固定存款栏")
    void addXueDeposit() {
        FortuneDepositDetailVo vo = depositService.add(xueCommand());

        assertThat(vo.getDepositId()).isNotNull();
        // 主表
        assertThat(jdbc.queryForObject("select maturity_date from fortune_deposit where deposit_id=?", String.class, vo.getDepositId()))
                .isEqualTo("2027-06-07");
        assertThat(jdbc.queryForObject("select installment_count from fortune_deposit where deposit_id=?", Integer.class, vo.getDepositId()))
                .isEqualTo(6);
        assertThat(new BigDecimal(jdbc.queryForObject("select total_interest from fortune_deposit where deposit_id=?", String.class, vo.getDepositId())))
                .isEqualByComparingTo("7629.04");
        // 期次
        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit_installment where deposit_id=?", Integer.class, vo.getDepositId()))
                .isEqualTo(6);
        // 1条建单转账流水，deposit_id 带上
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=3", Integer.class, vo.getDepositId()))
                .isEqualTo(1);
        // 账户余额：银行卡 -170000，存单账户 +170000
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("30000.00");
        Long depositAccountId = vo.getDepositAccountId();
        assertThat(DepositTestSupport.balance(jdbc, depositAccountId)).isEqualByComparingTo("170000.00");
        // 账户属性
        assertThat(jdbc.queryForObject("select account_type from fortune_account where account_id=?", Integer.class, depositAccountId))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject("select include from fortune_account where account_id=?", Boolean.class, depositAccountId))
                .isTrue();
        // 总资产不变：建单前 150000（10000+? 这里 fixture 只有账户A 200000？重新按实际校验）
        // 见下方 totalAssetsUnchanged 单独用例
    }

    @Test
    @DisplayName("详情：今天2026-12-18 已收0/剩余6/下次付息日01-10(1425.21)/到期本金170000/持有11天/剩171天")
    void detailGolden() {
        FortuneDepositDetailVo vo = depositService.add(xueCommand());

        assertThat(vo.getReceivedInterest()).isEqualByComparingTo("0.00");
        assertThat(vo.getRemainingInstallmentCount()).isEqualTo(6);
        assertThat(vo.getNextDueDate()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(vo.getNextInterestAmount()).isEqualByComparingTo("1425.21");
        assertThat(vo.getMaturityPrincipal()).isEqualByComparingTo("170000");
        assertThat(vo.getHeldDays()).isEqualTo(11);
        assertThat(vo.getRemainingDays()).isEqualTo(171);
        assertThat(vo.getStatus()).isEqualTo(DepositStatusEnum.ACTIVE.getValue());
        assertThat(vo.getInstallments()).hasSize(6);
        assertThat(vo.getBankAccountName()).isEqualTo("银行卡A");
    }

    @Test
    @DisplayName("校验失败整单回滚：银行卡余额不变，存单/账户/期次/流水0残留")
    void rollbackOnInvalidBankAccount() {
        FortuneDepositAddCommand cmd = xueCommand();
        cmd.setBankAccountId(999999L);
        assertThatThrownBy(() -> depositService.add(cmd)).isInstanceOf(ApiException.class);
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("200000.00");
        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit_installment", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill", Integer.class)).isZero();
    }

    @Test
    @DisplayName("建单不改总资产、收支统计不被本金污染（只有转账流水）")
    void totalAssetsUnchangedAndStatisticsClean() {
        BigDecimal before = jdbc.queryForObject(
                "select coalesce(sum(balance),0) from fortune_account where include=1 and deleted=0", BigDecimal.class);
        depositService.add(xueCommand());
        BigDecimal after = jdbc.queryForObject(
                "select coalesce(sum(balance),0) from fortune_account where include=1 and deleted=0", BigDecimal.class);
        assertThat(after).isEqualByComparingTo(before);
        // 建单转账 bill_type=3，不进收支统计（只统计 bill_type 1/2）
        Integer incomeExpenseCount = jdbc.queryForObject(
                "select count(*) from fortune_bill where deposit_id is not null and bill_type in (1,2)", Integer.class);
        assertThat(incomeExpenseCount).isZero();
        // 固定存款账户进资产页类型分布（account_type=5 且 include=1）
        Integer depositAccountCount = jdbc.queryForObject(
                "select count(*) from fortune_account where account_type=5 and include=1 and deleted=0", Integer.class);
        assertThat(depositAccountCount).isEqualTo(1);
    }

    @Test
    @DisplayName("重复提交（同 requestId）不产生第二张单")
    void idempotentAdd() {
        FortuneDepositAddCommand cmd = xueCommand();
        FortuneDepositDetailVo first = depositService.add(cmd);
        FortuneDepositDetailVo second = depositService.add(cmd);
        assertThat(second.getDepositId()).isEqualTo(first.getDepositId());
        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit", Integer.class)).isEqualTo(1);
    }
}
