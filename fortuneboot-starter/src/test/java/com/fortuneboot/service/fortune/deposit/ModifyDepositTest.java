package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** G-3：存单编辑两档（干净单全改重建；已有流水仅名称/备注）。 */
class ModifyDepositTest extends DepositIntegrationTestBase {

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
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        cmd.setPayDay(10);
        cmd.setRequestId(UUID.randomUUID().toString());
        return service.add(cmd);
    }

    private FortuneDepositModifyCommand modifyCmd(Long bookId, Long depositId) {
        FortuneDepositModifyCommand c = new FortuneDepositModifyCommand();
        c.setBookId(bookId);
        c.setDepositId(depositId);
        c.setDepositName("薛的6月期9%存单");
        c.setBankAccountId(1001L);
        c.setPrincipal(new BigDecimal("170000"));
        c.setAnnualRate(new BigDecimal("9.00"));
        c.setStartDate(LocalDate.of(2026, 12, 7));
        c.setTermMonths(6);
        c.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        c.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        c.setPayDay(10);
        return c;
    }

    @Test
    @DisplayName("档1：改本金/利率/起存日 → 期次重建/总利息重算/建单转账与存单账户同步/改回也OK")
    void cleanFullEdit() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositModifyCommand c = modifyCmd(901L, vo.getDepositId());
        c.setDepositName("改名后的存单");
        c.setPrincipal(new BigDecimal("100000"));
        c.setAnnualRate(new BigDecimal("3.00"));
        c.setStartDate(LocalDate.of(2026, 11, 20));
        c.setTermMonths(12);

        FortuneDepositDetailVo after = service.modify(c);

        assertThat(after.getDepositName()).isEqualTo("改名后的存单");
        assertThat(after.getPrincipal()).isEqualByComparingTo("100000");
        assertThat(after.getAnnualRate()).isEqualByComparingTo("3.00");
        assertThat(after.getStartDate()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(after.getTermMonths()).isEqualTo(12);
        assertThat(after.getInstallments()).hasSize(13); // 12个利息期 + 末期带本金期
        // 总利息重算：12期 × 100000×3%÷365×实际天数（与内核一致，这里只断言>0且非原7629.04）
        assertThat(after.getTotalInterest()).isPositive();
        assertThat(after.getTotalInterest()).isNotEqualByComparingTo("7629.04");
        // 建单转账金额同步=新本金
        BigDecimal transferAmount = jdbc.queryForObject(
                "select amount from fortune_bill where deposit_id=? and bill_type=3 order by bill_id desc limit 1",
                BigDecimal.class, vo.getDepositId());
        assertThat(transferAmount).isEqualByComparingTo("100000");
        // 存单账户余额=新本金、名称同步
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("100000.00");
        String accountName = jdbc.queryForObject(
                "select account_name from fortune_account where account_id=?", String.class, vo.getDepositAccountId());
        assertThat(accountName).isEqualTo("改名后的存单");
        // 银行卡余额：初始200000 - 新本金100000 = 100000
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("100000.00");

        // 改回原参数也 OK（仍是干净单）
        FortuneDepositModifyCommand back = modifyCmd(901L, vo.getDepositId());
        FortuneDepositDetailVo restored = service.modify(back);
        assertThat(restored.getPrincipal()).isEqualByComparingTo("170000");
        assertThat(restored.getInstallments()).hasSize(6);
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("30000.00");
    }

    @Test
    @DisplayName("档2：已有确认期次 → 只改名称/备注OK，改金额→33015")
    void dirtyOnlyName() {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand cc = new FortuneDepositConfirmCommand();
        cc.setBookId(901L); cc.setDepositId(vo.getDepositId()); cc.setInstallmentId(firstId);
        service.confirmInstallment(cc);

        FortuneDepositModifyCommand c = modifyCmd(901L, vo.getDepositId());
        c.setDepositName("仅改名");
        c.setRemark("新备注");
        FortuneDepositDetailVo after = service.modify(c);
        assertThat(after.getDepositName()).isEqualTo("仅改名");
        assertThat(jdbc.queryForObject("select remark from fortune_deposit where deposit_id=?",
                String.class, vo.getDepositId())).isEqualTo("新备注");

        c.setPrincipal(new BigDecimal("200000"));
        assertThatThrownBy(() -> service.modify(c))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_PARAMS_LOCKED);
    }

    @Test
    @DisplayName("跨账本→33001；参数非法→33005")
    void guard() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositModifyCommand cross = modifyCmd(902L, vo.getDepositId());
        assertThatThrownBy(() -> service.modify(cross))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_NOT_FOUND);

        FortuneDepositModifyCommand bad = modifyCmd(901L, vo.getDepositId());
        bad.setAnnualRate(new BigDecimal("101"));
        assertThatThrownBy(() -> service.modify(bad))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_PARAM_INVALID);
    }
}
