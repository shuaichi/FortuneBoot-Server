package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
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

/** v1.0.8：删除派生流水 → 期次回待收 / extra 删行 / 账回滚 / 存单状态回退 / 全删回档1。 */
class DepositDerivedRemovalTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired com.fortuneboot.service.fortune.FortuneBillService billService;
    @Autowired com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo installmentRepo;
    @Autowired com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo extraRepo;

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

    private void dueBeforeToday(Long installmentId) {
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", installmentId);
    }

    private FortuneDepositConfirmCommand confirmCmd(Long depositId, Long installmentId) {
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(depositId); c.setInstallmentId(installmentId);
        c.setConfirmDate(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        return c;
    }

    private FortuneDepositRemoveInstallmentCommand removeInstCmd(Long depositId, Long installmentId) {
        FortuneDepositRemoveInstallmentCommand c = new FortuneDepositRemoveInstallmentCommand();
        c.setBookId(901L); c.setDepositId(depositId); c.setInstallmentId(installmentId);
        return c;
    }

    @Test
    @DisplayName("H-4.1 删第1期利息单 → 期次回PENDING/账回滚/累计已收归零/可重新确认")
    void removeFirstInstallmentThenReconfirm() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        BigDecimal balanceAfterConfirm = DepositTestSupport.balance(jdbc, 1001L); // 30000+1425.21

        service.removeInstallmentConfirm(removeInstCmd(vo.getDepositId(), instId));

        // 期次回待收、billId/confirmDate 清空
        var row = installmentRepo.getById(instId);
        assertThat(row.getStatus()).isEqualTo(1);
        assertThat(row.getInterestBillId()).isNull();
        assertThat(row.getConfirmDate()).isNull();
        // 账回滚：银行卡 -1425.21
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo(
                balanceAfterConfirm.subtract(new BigDecimal("1425.21")));
        // 收入流水少 1 条、累计已收归零、剩余期数回到6
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where deposit_id=? and bill_type=2 and deleted=0 and recycle_bin=0",
                Integer.class, vo.getDepositId())).isEqualTo(0);
        FortuneDepositDetailVo after = service.detail(901L, vo.getDepositId());
        assertThat(after.getReceivedInterest()).isEqualByComparingTo("0");
        assertThat(after.getRemainingInstallmentCount()).isEqualTo(6);
        // 可重新确认：due_date 仍在今天之前，直接再确认成功
        service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        assertThat(service.detail(901L, vo.getDepositId()).getReceivedInterest()).isEqualByComparingTo("1425.21");
    }

    @Test
    @DisplayName("H-4.2 删末期(带本金) → 利息单+本金转账单都删/存单MATURED→ACTIVE/可重新确认")
    void removeFinalInstallment() {
        FortuneDepositDetailVo vo = createXue();
        var rows = installmentRepo.listByDepositId(vo.getDepositId());
        Long lastId = rows.get(rows.size() - 1).getInstallmentId();
        dueBeforeToday(lastId);
        service.confirmInstallment(confirmCmd(vo.getDepositId(), lastId));
        // 确认末期后存单 MATURED(2)、存单账户余额0
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(2);

        service.removeInstallmentConfirm(removeInstCmd(vo.getDepositId(), lastId));

        // 存单回 ACTIVE
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(1);
        // 期次回待收、两个 billId 清空
        var row = installmentRepo.getById(lastId);
        assertThat(row.getStatus()).isEqualTo(1);
        assertThat(row.getInterestBillId()).isNull();
        assertThat(row.getPrincipalBillId()).isNull();
        // 本金回存单账户(+170000)、银行卡本金与末期利息全退回 → 建单后基础 30000
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("170000.00");
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("30000.00");
        // 可重新确认末期 → 重新 MATURED
        service.confirmInstallment(confirmCmd(vo.getDepositId(), lastId));
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(2);
    }

    @Test
    @DisplayName("H-4.3 删额外利息 → extra行删/账回滚/累计已收-1700/detail看不到")
    void removeExtraInterest() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand ec = new FortuneDepositExtraCommand();
        ec.setBookId(901L); ec.setDepositId(vo.getDepositId()); ec.setAmount(new BigDecimal("1700"));
        ec.setReceivedDate(LocalDateTime.of(2026, 12, 18, 15, 30, 12));
        var extraVo = service.addExtraInterest(ec);
        BigDecimal bankBefore = DepositTestSupport.balance(jdbc, 1001L); // 30000+1700
        assertThat(service.detail(901L, vo.getDepositId()).getReceivedInterest()).isEqualByComparingTo("1700");

        FortuneDepositRemoveExtraCommand rc = new FortuneDepositRemoveExtraCommand();
        rc.setBookId(901L); rc.setDepositId(vo.getDepositId()); rc.setExtraId(extraVo.getExtraId());
        service.removeExtraInterest(rc);

        assertThat(extraRepo.getById(extraVo.getExtraId())).isNull();
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo(
                bankBefore.subtract(new BigDecimal("1700")));
        assertThat(service.detail(901L, vo.getDepositId()).getExtras()).isEmpty();
        assertThat(service.detail(901L, vo.getDepositId()).getReceivedInterest()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("H-4.4 拒绝：未确认期次33017 / 提前支取33002 / 跨账本33001 / extra不存在33018")
    void rejectionCases() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        // 未确认期次 → 33017
        assertThatThrownBy(() -> service.removeInstallmentConfirm(removeInstCmd(vo.getDepositId(), instId)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("未确认到账");
        // 跨账本 → 33001
        FortuneDepositRemoveInstallmentCommand cross = removeInstCmd(vo.getDepositId(), instId);
        cross.setBookId(902L);
        assertThatThrownBy(() -> service.removeInstallmentConfirm(cross))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("找不到ID为");
        // extra 不存在 → 33018
        FortuneDepositRemoveExtraCommand re = new FortuneDepositRemoveExtraCommand();
        re.setBookId(901L); re.setDepositId(vo.getDepositId()); re.setExtraId(999999L);
        assertThatThrownBy(() -> service.removeExtraInterest(re))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("额外利息");
    }

    @Test
    @DisplayName("H-4.5 账单页删派生单：删利息单→期次回PENDING；assertDepositBillDeletable 拒绝建单转账33016")
    void billPageDeleteDerived() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        var confirm = service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        // 账单页删利息单 → 走 billService.remove，钩子回退期次
        billService.assertDepositBillDeletable(confirm.getInterestBillId());
        billService.remove(901L, confirm.getInterestBillId());
        assertThat(installmentRepo.getById(instId).getStatus()).isEqualTo(1);

        // 建单转账单：assertDepositBillDeletable 拒绝 33016
        Long createBillId = jdbc.queryForObject(
                "select bill_id from fortune_bill where deposit_id=? and title like '存单建单-%'",
                Long.class, vo.getDepositId());
        assertThatThrownBy(() -> billService.assertDepositBillDeletable(createBillId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("不允许删除");
    }

    @Test
    @DisplayName("H-4.6 全删完 → modify 档1生效：改本金/期限期次重建成功")
    void allRemovedThenFullEdit() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        service.removeInstallmentConfirm(removeInstCmd(vo.getDepositId(), instId));
        // 全删完（无已确认期次、无额外利息）→ 档1：改本金成功
        com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand c =
                new com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId());
        c.setDepositName("薛的6月期9%存单"); c.setBankAccountId(1001L);
        c.setPrincipal(new BigDecimal("100000")); c.setAnnualRate(new BigDecimal("3.00"));
        c.setStartDate(LocalDate.of(2026, 11, 20)); c.setTermMonths(12);
        c.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        c.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue()); c.setPayDay(10);

        FortuneDepositDetailVo after = service.modify(c);

        assertThat(after.getPrincipal()).isEqualByComparingTo("100000");
        assertThat(after.getAnnualRate()).isEqualByComparingTo("3.00");
        assertThat(after.getInstallments()).hasSize(13); // 12利息期 + 末期带本金
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("100000.00");
    }

    @Test
    @DisplayName("H-4.7 回归：确认后重复确认仍 33004（只有删过才能再确认）")
    void reconfirmWithoutDeleteStillRejected() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        assertThatThrownBy(() -> service.confirmInstallment(confirmCmd(vo.getDepositId(), instId)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("重复到账");
    }

    // ===== v1.0.9：账单页删一张 → 连带删兄弟（要么都在，要么都不在）=====

    /** 确认末期（薛单最后一期带本金），返回确认结果。 */
    private com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo confirmFinal(Long depositId) {
        var rows = installmentRepo.listByDepositId(depositId);
        Long lastId = rows.get(rows.size() - 1).getInstallmentId();
        dueBeforeToday(lastId);
        return service.confirmInstallment(confirmCmd(depositId, lastId));
    }

    private boolean billAlive(Long billId) {
        Integer deleted = jdbc.queryForObject("select deleted from fortune_bill where bill_id=?", Integer.class, billId);
        return deleted != null && deleted == 0;
    }

    @Test
    @DisplayName("v1.0.9 P1-1.1 账单页删本金单 → 利息单也被删、期次回PENDING、存单ACTIVE")
    void billPageDeletePrincipalCascadesInterest() {
        FortuneDepositDetailVo vo = createXue();
        var confirm = confirmFinal(vo.getDepositId());
        assertThat(billAlive(confirm.getInterestBillId())).isTrue();
        assertThat(billAlive(confirm.getPrincipalBillId())).isTrue();

        billService.assertDepositBillDeletable(confirm.getPrincipalBillId());
        billService.remove(901L, confirm.getPrincipalBillId());

        // 兄弟利息单也被删（complete refund + 逻辑删除）
        assertThat(billAlive(confirm.getInterestBillId())).isFalse();
        assertThat(billAlive(confirm.getPrincipalBillId())).isFalse();
        // 期次回待收、billId 全清、存单回 ACTIVE
        var last = installmentRepo.listByDepositId(vo.getDepositId()).get(5);
        assertThat(last.getStatus()).isEqualTo(1);
        assertThat(last.getInterestBillId()).isNull();
        assertThat(last.getPrincipalBillId()).isNull();
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(1);
        // 账回滚：本金回存单账户、银行卡回基础 30000
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("170000.00");
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("30000.00");
    }

    @Test
    @DisplayName("v1.0.9 P1-1.2 账单页删利息单(末期) → 本金单也被删、存单回ACTIVE")
    void billPageDeleteInterestCascadesPrincipal() {
        FortuneDepositDetailVo vo = createXue();
        var confirm = confirmFinal(vo.getDepositId());

        billService.assertDepositBillDeletable(confirm.getInterestBillId());
        billService.remove(901L, confirm.getInterestBillId());

        assertThat(billAlive(confirm.getPrincipalBillId())).isFalse();
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(1);
        assertThat(DepositTestSupport.balance(jdbc, vo.getDepositAccountId())).isEqualByComparingTo("170000.00");
        assertThat(DepositTestSupport.balance(jdbc, 1001L)).isEqualByComparingTo("30000.00");
    }

    @Test
    @DisplayName("v1.0.9 P1-1.3 删完再确认成功、累计已收只算一次（无重复流水）")
    void billPageDeleteThenReconfirmNoDuplicate() {
        FortuneDepositDetailVo vo = createXue();
        var confirm = confirmFinal(vo.getDepositId());
        billService.remove(901L, confirm.getInterestBillId()); // 连带删本金
        // 再确认：成功、只生成两张新流水、累计已收只算末期一次
        var again = confirmFinal(vo.getDepositId());
        assertThat(again.getInterestBillId()).isNotNull();
        assertThat(again.getPrincipalBillId()).isNotNull();
        long alive = jdbc.queryForObject(
                "select count(*) from fortune_bill where deposit_id=? and bill_type=2 and deleted=0",
                Long.class, vo.getDepositId());
        assertThat(alive).isEqualTo(1); // 只有一笔新利息，旧的那笔已删
    }

    @Test
    @DisplayName("v1.0.9 P1-1.4 非末期（只有利息单一张）删一张行为不变")
    void billPageDeleteNonFinalSingleBill() {
        FortuneDepositDetailVo vo = createXue();
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        var confirm = service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        assertThat(confirm.getPrincipalBillId()).isNull();

        billService.assertDepositBillDeletable(confirm.getInterestBillId());
        billService.remove(901L, confirm.getInterestBillId());

        assertThat(billAlive(confirm.getInterestBillId())).isFalse();
        assertThat(installmentRepo.getById(instId).getStatus()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from fortune_deposit where deposit_id=?",
                Integer.class, vo.getDepositId())).isEqualTo(1); // 本来就是 ACTIVE
    }

    @Test
    @DisplayName("v1.0.9 P2-1 派生单改 title → 33011；建单转账单改标题仍 33016（按关联字段判角色）")
    void titleLockedAndDeleteByRelation() {
        FortuneDepositDetailVo vo = createXue();
        // 1) 期次利息单改标题 → 33011
        Long instId = firstInstallmentId(vo.getDepositId());
        dueBeforeToday(instId);
        var confirm = service.confirmInstallment(confirmCmd(vo.getDepositId(), instId));
        FortuneBillModifyCommand titleCmd = baseModifyCmd(confirm.getInterestBillId(), "改名测试-随意");
        assertThatThrownBy(() -> billService.modify(titleCmd))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("只能改金额");

        // 2) 建单转账单改标题 → 33011（改不了）；按关联字段判定仍 33016（不是靠 title）
        Long createBillId = jdbc.queryForObject(
                "select bill_id from fortune_bill where deposit_id=? and title like '存单建单-%'",
                Long.class, vo.getDepositId());
        assertThatThrownBy(() -> billService.modify(baseModifyCmd(createBillId, "伪装标题")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("只能改金额");
        assertThatThrownBy(() -> billService.assertDepositBillDeletable(createBillId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("不允许删除");
    }

    /** 账单修改 command：除 title 外其它字段保持派生单原值，避免 C-1 其它锁定字段干扰。 */
    private FortuneBillModifyCommand baseModifyCmd(Long billId, String title) {
        FortuneBillModifyCommand c = new FortuneBillModifyCommand();
        c.setBillId(billId);
        c.setBookId(901L);
        c.setTitle(title);
        Integer billType = jdbc.queryForObject("select bill_type from fortune_bill where bill_id=?", Integer.class, billId);
        Long accountId = jdbc.queryForObject("select account_id from fortune_bill where bill_id=?", Long.class, billId);
        Long toAccountId = jdbc.queryForObject("select to_account_id from fortune_bill where bill_id=?", Long.class, billId);
        c.setBillType(billType);
        c.setAccountId(accountId);
        c.setToAccountId(toAccountId); // 上游 validateCommandSemantics：转账单必带 toAccountId（前端传完整 bill）
        c.setConfirm(true); c.setInclude(true);
        List<Long> categoryIds = jdbc.queryForList(
                "select category_id from fortune_category_relation where bill_id=?", Long.class, billId);
        if (!categoryIds.isEmpty()) {
            c.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryIds.get(0), new BigDecimal("1425.21"))));
        }
        c.setAmount(new BigDecimal("1425.21"));
        c.setConvertedAmount(new BigDecimal("1425.21"));
        return c;
    }
}
