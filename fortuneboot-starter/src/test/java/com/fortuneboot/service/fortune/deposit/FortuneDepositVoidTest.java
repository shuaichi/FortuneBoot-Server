package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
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
 * T-08 作废存单集成测试。
 */
public class FortuneDepositVoidTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired FortuneDepositInstallmentRepo installmentRepo;

    private FortuneDepositDetailVo createXue() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L); cmd.setDepositName("薛的6月期9%存单"); cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000")); cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7)); cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue()); cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        return service.add(cmd);
    }

    @Test
    @DisplayName("刚建的单可作废：流水/账户/期次/存单从正常查询消失，总资产恢复")
    void voidFreshDeposit() {
        BigDecimal before = jdbc.queryForObject("select coalesce(sum(balance),0) from fortune_account where include=1 and deleted=0", BigDecimal.class);
        FortuneDepositDetailVo vo = createXue();

        service.voidDeposit(901L, vo.getDepositId());

        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit where deposit_id=? and deleted=0", Integer.class, vo.getDepositId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fortune_deposit_installment where deposit_id=? and deleted=0 and status=3", Integer.class, vo.getDepositId())).isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from fortune_account where account_id=? and deleted=0", Integer.class, vo.getDepositAccountId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and deleted=0", Integer.class, vo.getDepositId())).isZero();
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("200000.00");
        BigDecimal after = jdbc.queryForObject("select coalesce(sum(balance),0) from fortune_account where include=1 and deleted=0", BigDecimal.class);
        assertThat(after).isEqualByComparingTo(before);
    }

    @Test
    @DisplayName("已确认过1期 → 拒绝作废")
    void rejectAfterConfirmed() {
        FortuneDepositDetailVo vo = createXue();
        // E 护栏：目标期次付息日提前
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId());
        c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2027, 1, 10, 0, 0));
        service.confirmInstallment(c);
        assertThatThrownBy(() -> service.voidDeposit(901L, vo.getDepositId())).isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("加过额外利息 → 拒绝作废")
    void rejectAfterExtra() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand e = new FortuneDepositExtraCommand();
        e.setBookId(901L); e.setDepositId(vo.getDepositId()); e.setAmount(new BigDecimal("100"));
        service.addExtraInterest(e);
        assertThatThrownBy(() -> service.voidDeposit(901L, vo.getDepositId())).isInstanceOf(ApiException.class);
    }
}
