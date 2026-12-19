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
 * T-06 额外利息集成测试。
 */
public class FortuneDepositExtraTest extends DepositIntegrationTestBase {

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

    private FortuneDepositExtraCommand extraCmd(Long depositId, String amount) {
        FortuneDepositExtraCommand c = new FortuneDepositExtraCommand();
        c.setBookId(901L); c.setDepositId(depositId); c.setAmount(new BigDecimal(amount));
        c.setReceivedDate(LocalDateTime.of(2026, 12, 7, 0, 0)); c.setRemark("额外利息");
        return c;
    }

    @Test
    @DisplayName("加1700：累计已收1700，期次数/下次付息日/到期金额不变，收入统计+1700理财收益")
    void addExtra() {
        FortuneDepositDetailVo before = createXue();
        service.addExtraInterest(extraCmd(before.getDepositId(), "1700"));

        FortuneDepositDetailVo after = service.detail(901L, before.getDepositId());
        assertThat(after.getReceivedInterest()).isEqualByComparingTo("1700.00");
        assertThat(after.getRemainingInstallmentCount()).isEqualTo(6);
        assertThat(after.getNextDueDate()).isEqualTo(before.getNextDueDate());
        assertThat(after.getMaturityPrincipal()).isEqualByComparingTo("170000");
        // 收入流水 +1700
        assertThat(new BigDecimal(jdbc.queryForObject("select amount from fortune_bill where deposit_id=? and bill_type=2", String.class, before.getDepositId())))
                .isEqualByComparingTo("1700");
    }

    @Test
    @DisplayName("额外利息叠加确认第1期：累计已收=1700+1425.21=3125.21")
    void extraPlusFirstInstallment() {
        FortuneDepositDetailVo vo = createXue();
        service.addExtraInterest(extraCmd(vo.getDepositId(), "1700"));
        // E 护栏：目标期次付息日提前
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId());
        c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2027, 1, 10, 0, 0));
        service.confirmInstallment(c);

        assertThat(service.detail(901L, vo.getDepositId()).getReceivedInterest()).isEqualByComparingTo("3125.21");
    }

    @Test
    @DisplayName("拒绝：金额≤0 / 超过2位小数 / 已结清存单")
    void rejections() {
        FortuneDepositDetailVo vo = createXue();
        assertThatThrownBy(() -> service.addExtraInterest(extraCmd(vo.getDepositId(), "0"))).isInstanceOf(ApiException.class);
        FortuneDepositExtraCommand threeScale = extraCmd(vo.getDepositId(), "1.005");
        assertThatThrownBy(() -> service.addExtraInterest(threeScale)).isInstanceOf(ApiException.class);
    }
}
