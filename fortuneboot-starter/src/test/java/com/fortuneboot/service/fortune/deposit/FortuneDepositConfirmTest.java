package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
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
 * T-05 确认到账 + 待确认清单集成测试。
 */
public class FortuneDepositConfirmTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired FortuneDepositInstallmentRepo installmentRepo;

    private FortuneDepositDetailVo createXue() {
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

    private Long firstInstallmentId(Long depositId) {
        return installmentRepo.listByDepositId(depositId).get(0).getInstallmentId();
    }

    private FortuneDepositConfirmCommand confirmCmd(Long depositId, Long installmentId) {
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L);
        c.setDepositId(depositId);
        c.setInstallmentId(installmentId);
        c.setConfirmDate(LocalDateTime.of(2027, 1, 10, 0, 0));
        return c;
    }

    @Test
    @DisplayName("确认第1期：收入流水+1425.21理财收益/分类正确/存单余额不变/重复确认拒绝")
    void confirmFirst() {
        FortuneDepositDetailVo vo = createXue();
        Long depositAccountId = vo.getDepositAccountId();
        // E 护栏：付息日前7天才可确认；把目标期次付息日提前到今天之前
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?",
                firstInstallmentId(vo.getDepositId()));
        FortuneDepositConfirmVo result = service.confirmInstallment(confirmCmd(vo.getDepositId(), firstInstallmentId(vo.getDepositId())));

        assertThat(result.getInterestBillId()).isNotNull();
        assertThat(result.getPrincipalBillId()).isNull();
        // 收入流水
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=2", Integer.class, vo.getDepositId()))
                .isEqualTo(1);
        assertThat(new BigDecimal(jdbc.queryForObject("select amount from fortune_bill where bill_id=?", String.class, result.getInterestBillId())))
                .isEqualByComparingTo("1425.21");
        // 理财收益分类
        String categoryName = jdbc.queryForObject("select category_name from fortune_category where book_id=901 and category_name='理财收益'", String.class);
        assertThat(categoryName).isEqualTo("理财收益");
        // 存单账户余额不变
        assertThat(DepositTestSupport.balance(jdbc, depositAccountId)).isEqualByComparingTo("170000.00");
        // 期次已确认
        assertThat(jdbc.queryForObject("select status from fortune_deposit_installment where installment_id=?", Integer.class, firstInstallmentId(vo.getDepositId())))
                .isEqualTo(2);
        // 详情累计已收
        assertThat(service.detail(901L, vo.getDepositId()).getReceivedInterest()).isEqualByComparingTo("1425.21");
        // 重复确认拒绝
        assertThatThrownBy(() -> service.confirmInstallment(confirmCmd(vo.getDepositId(), firstInstallmentId(vo.getDepositId()))))
                .isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=2", Integer.class, vo.getDepositId()))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("确认最后一期：转账170000+收入1173.70同事务/存单余额0/状态已结清/提醒消失")
    void confirmFinal() {
        FortuneDepositDetailVo vo = createXue();
        List<FortuneDepositInstallmentEntity> rows = installmentRepo.listByDepositId(vo.getDepositId());
        Long lastId = rows.get(rows.size() - 1).getInstallmentId();
        // E 护栏：带本金的末期也提前到今天之前才可确认
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", lastId);

        FortuneDepositConfirmVo result = service.confirmInstallment(confirmCmd(vo.getDepositId(), lastId));

        assertThat(result.getPrincipalBillId()).isNotNull();
        assertThat(result.getDepositStatus()).isEqualTo(DepositStatusEnum.MATURED.getValue());
        // 转账 170000
        assertThat(new BigDecimal(jdbc.queryForObject("select amount from fortune_bill where bill_id=?", String.class, result.getPrincipalBillId())))
                .isEqualByComparingTo("170000");
        // 收入 1173.70
        assertThat(new BigDecimal(jdbc.queryForObject("select amount from fortune_bill where bill_id=?", String.class, result.getInterestBillId())))
                .isEqualByComparingTo("1173.70");
        // 存单账户余额归零
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("0.00");
        // 存单状态
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?", Integer.class, vo.getDepositId()))
                .isEqualTo(DepositStatusEnum.MATURED.getValue());
    }

    @Test
    @DisplayName("提醒清单：today=12-18无提醒；把第1期due改到01-12→出现且逾期天数正确；确认后消失")
    void reminders() {
        FortuneDepositDetailVo vo = createXue();
        assertThat(service.reminders(901L)).isEmpty();

        Long firstId = firstInstallmentId(vo.getDepositId());
        // 时钟固定 2026-12-18；把付息日改到 12-10 使其成为已到期未收
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        List<FortuneDepositReminderVo> list = service.reminders(901L);
        assertThat(list).hasSize(1);
        FortuneDepositReminderVo r = list.get(0);
        assertThat(r.getDepositId()).isEqualTo(vo.getDepositId());
        assertThat(r.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(r.getOverdueDays()).isEqualTo(8);
        assertThat(r.getInterestAmount()).isEqualByComparingTo("1425.21");
        assertThat(r.getText()).contains("薛的6月期9%存单");

        service.confirmInstallment(confirmCmd(vo.getDepositId(), firstId));
        assertThat(service.reminders(901L)).isEmpty();
    }
}
