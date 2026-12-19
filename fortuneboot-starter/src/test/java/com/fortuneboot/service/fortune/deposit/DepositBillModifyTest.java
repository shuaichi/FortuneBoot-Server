package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import com.fortuneboot.service.fortune.FortuneBillService;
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

/** C：派生单金额/时间回填与锁定。 */
class DepositBillModifyTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired FortuneBillService billService;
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

    /** 建单+确认第1期（把付息日提前以过护栏），返回利息流水 billId 与期次 id。 */
    private long[] confirmFirst(FortuneDepositDetailVo vo) {
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(firstId);
        var result = service.confirmInstallment(c);
        return new long[]{result.getInterestBillId(), firstId};
    }

    /** 按派生流水的原值构造 modify command（只改金额/时间），避免 C-1 误判。 */
    private FortuneBillModifyCommand modifyCmd(Long billId, BigDecimal newAmount, LocalDateTime tradeTime) {
        FortuneBillModifyCommand c = new FortuneBillModifyCommand();
        c.setBillId(billId);
        c.setBookId(901L);
        Integer billType = jdbc.queryForObject("select bill_type from fortune_bill where bill_id=?", Integer.class, billId);
        Long accountId = jdbc.queryForObject("select account_id from fortune_bill where bill_id=?", Long.class, billId);
        Long toAccountId = jdbc.queryForObject("select to_account_id from fortune_bill where bill_id=?", Long.class, billId);
        String title = jdbc.queryForObject("select title from fortune_bill where bill_id=?", String.class, billId);
        c.setBillType(billType);
        c.setAccountId(accountId);
        c.setToAccountId(toAccountId); // 上游 validateCommandSemantics：转账单必带 toAccountId（前端传完整 bill）
        c.setTitle(title); // P2-1：title 纳入 C-1 锁定，command 需带原值（前端传完整 bill）

        c.setConfirm(true);
        c.setInclude(true);
        List<Long> categoryIds = jdbc.queryForList(
                "select category_id from fortune_category_relation where bill_id=?", Long.class, billId);
        // 分类关系存在时才带（否则 C-1 分类比较会误判；空则不改分类）
        if (!categoryIds.isEmpty()) {
            c.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryIds.get(0), newAmount)));
        }
        c.setAmount(newAmount);
        c.setConvertedAmount(newAmount);
        c.setTradeTime(tradeTime);
        return c;
    }

    @Test
    @DisplayName("QG-1：改期次利息单金额 → 计划值不动、实际金额取账单、汇总按实际算")
    void interestAmountBackfill() {
        FortuneDepositDetailVo vo = createXue();
        long[] ids = confirmFirst(vo);
        BigDecimal newAmount = new BigDecimal("1500.00");

        billService.modify(modifyCmd(ids[0], newAmount, LocalDateTime.of(2026, 12, 18, 9, 0, 0)));

        // 计划值保持建单时的值，不被账单修改覆盖
        BigDecimal plan = jdbc.queryForObject(
                "select interest_amount from fortune_deposit_installment where installment_id=?",
                BigDecimal.class, ids[1]);
        assertThat(plan).isEqualByComparingTo("1425.21");
        BigDecimal total = jdbc.queryForObject(
                "select total_interest from fortune_deposit where deposit_id=?", BigDecimal.class, vo.getDepositId());
        assertThat(total).isEqualByComparingTo("7629.04"); // 计划合计不变
        // 实际金额从派生账单读 = 1500.00；汇总按实际算 = 1500.00
        BigDecimal actual = jdbc.queryForObject(
                "select amount from fortune_bill where bill_id=?", BigDecimal.class, ids[0]);
        assertThat(actual).isEqualByComparingTo("1500.00");
        FortuneDepositDetailVo after = service.detail(901L, vo.getDepositId());
        assertThat(after.getInstallments().get(0).getActualAmount()).isEqualByComparingTo("1500.00");
        assertThat(after.getReceivedInterest()).isEqualByComparingTo("1500.00");
    }

    @Test
    @DisplayName("C-3：改期次利息单交易时间 → installment.confirm_date 回填到秒")
    void confirmDateBackfill() {
        FortuneDepositDetailVo vo = createXue();
        long[] ids = confirmFirst(vo);
        LocalDateTime newTime = LocalDateTime.of(2026, 12, 18, 11, 22, 33);

        billService.modify(modifyCmd(ids[0], new BigDecimal("1425.21"), newTime));

        String confirmDate = jdbc.queryForObject(
                "select confirm_date from fortune_deposit_installment where installment_id=?",
                String.class, ids[1]);
        assertThat(confirmDate).contains("11:22:33");
    }

    @Test
    @DisplayName("C-1：改派生单账户 → 33011")
    void lockedAccount() {
        FortuneDepositDetailVo vo = createXue();
        long[] ids = confirmFirst(vo);
        FortuneBillModifyCommand cmd = modifyCmd(ids[0], new BigDecimal("1425.21"), LocalDateTime.now());
        cmd.setAccountId(1002L);
        assertThatThrownBy(() -> billService.modify(cmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
    }

    @Test
    @DisplayName("QG-1：额外利息单改金额 → extra.amount原值不动/实际从账单读1800；末期本金单改金额→33011")
    void extraAndPrincipal() {
        FortuneDepositDetailVo vo = createXue();
        // 额外利息单
        FortuneDepositExtraCommand ec = new FortuneDepositExtraCommand();
        ec.setBookId(901L); ec.setDepositId(vo.getDepositId());
        ec.setAmount(new BigDecimal("1700"));
        FortuneDepositExtraVo ev = service.addExtraInterest(ec);
        billService.modify(modifyCmd(ev.getBillId(), new BigDecimal("1800"), LocalDateTime.of(2026, 12, 18, 10, 0, 0)));
        BigDecimal extraAmount = jdbc.queryForObject(
                "select amount from fortune_deposit_extra where bill_id=?", BigDecimal.class, ev.getBillId());
        assertThat(extraAmount).isEqualByComparingTo("1700"); // 原值不动
        assertThat(service.detail(901L, vo.getDepositId()).getExtras().get(0).getAmount())
                .isEqualByComparingTo("1800"); // 实际金额从账单读

        // 末期本金单：确认末期（先提前付息日）
        var rows = installmentRepo.listByDepositId(vo.getDepositId());
        Long lastId = rows.get(rows.size() - 1).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", lastId);
        FortuneDepositConfirmCommand cc = new FortuneDepositConfirmCommand();
        cc.setBookId(901L); cc.setDepositId(vo.getDepositId()); cc.setInstallmentId(lastId);
        var cr = service.confirmInstallment(cc);
        FortuneBillModifyCommand principalModify = modifyCmd(cr.getPrincipalBillId(),
                new BigDecimal("160000"), LocalDateTime.of(2026, 12, 18, 10, 0, 0));
        assertThatThrownBy(() -> billService.modify(principalModify))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
    }
}
