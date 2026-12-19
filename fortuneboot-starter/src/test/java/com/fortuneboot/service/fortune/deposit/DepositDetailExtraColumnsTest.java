package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** QG-1/G-1/G-2：详情补列（实际金额/银行/时间/备注/附件/billId）。 */
class DepositDetailExtraColumnsTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;
    @Autowired com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo installmentRepo;
    @Autowired com.fortuneboot.service.fortune.FortuneBillService billService;

    /** 与项目全局 Jackson 配置一致：JavaTimeModule + 时间戳关闭 + 未知字段忽略。 */
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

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

    @Test
    @DisplayName("未确认期次：实际金额/银行/时间/备注均为null，计划利息有值")
    void pendingColumnsNull() {
        FortuneDepositDetailVo vo = createXue();
        var first = service.detail(901L, vo.getDepositId()).getInstallments().get(0);
        assertThat(first.getInterestAmount()).isEqualByComparingTo("1425.21");
        assertThat(first.getActualAmount()).isNull();
        assertThat(first.getAccountName()).isNull();
        assertThat(first.getTradeTime()).isNull();
        assertThat(first.getRemark()).isNull();
    }

    @Test
    @DisplayName("已确认期次：实际金额=账单金额、账户名/时间到秒/备注有值")
    void confirmedColumns() {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        service.confirmInstallment(c);

        var first = service.detail(901L, vo.getDepositId()).getInstallments().get(0);
        assertThat(first.getInterestBillId()).isNotNull();
        assertThat(first.getActualAmount()).isEqualByComparingTo("1425.21");
        assertThat(first.getAccountName()).isEqualTo("银行卡A");
        assertThat(first.getTradeTime()).isEqualTo(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        // P1-1：完整账单对象，供前端账单编辑弹窗直接回显（不再猜字段）
        var bill = first.getBill();
        assertThat(bill).isNotNull();
        assertThat(bill.getBillId()).isEqualTo(first.getInterestBillId());
        assertThat(bill.getAccountId()).isEqualTo(1001L); // 真账户，不是 null
        assertThat(bill.getBillType()).isEqualTo(2);      // 收入单（不是猜的转账）
        assertThat(bill.getConfirm()).isTrue();
        assertThat(bill.getInclude()).isTrue();
        assertThat(bill.getTitle()).contains("存单利息"); // 真标题未被冲掉
        assertThat(bill.getCategoryAmountPair()).isNotEmpty(); // 分类在，提交不会再报103
    }

    @Test
    @DisplayName("额外利息：ExtraVo带billId、实际金额=账单金额")
    void extraColumns() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand ec = new FortuneDepositExtraCommand();
        ec.setBookId(901L); ec.setDepositId(vo.getDepositId());
        ec.setAmount(new BigDecimal("1700"));
        ec.setReceivedDate(LocalDateTime.of(2026, 12, 18, 15, 30, 12));
        FortuneDepositExtraVo ev = service.addExtraInterest(ec);

        var extra = service.detail(901L, vo.getDepositId()).getExtras().get(0);
        assertThat(extra.getBillId()).isEqualTo(ev.getBillId());
        assertThat(extra.getAmount()).isEqualByComparingTo("1700");
        assertThat(extra.getReceivedDate()).isEqualTo(LocalDateTime.of(2026, 12, 18, 15, 30, 12));
        assertThat(extra.getBill()).isNotNull();
        assertThat(extra.getBill().getBillId()).isEqualTo(ev.getBillId());
        assertThat(extra.getBill().getCategoryAmountPair()).isNotEmpty();
    }

    @Test
    @DisplayName("P1-2：detail 顶层 remark 回显建单备注")
    void remarkEcho() {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(901L);
        cmd.setDepositName("带备注的存单");
        cmd.setBankAccountId(1001L);
        cmd.setPrincipal(new BigDecimal("170000"));
        cmd.setAnnualRate(new BigDecimal("9.00"));
        cmd.setStartDate(LocalDate.of(2026, 12, 7));
        cmd.setTermMonths(6);
        cmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        cmd.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        cmd.setPayDay(10);
        cmd.setRemark("这是一款长期存单");
        cmd.setRequestId(UUID.randomUUID().toString());
        FortuneDepositDetailVo created = service.add(cmd);

        FortuneDepositDetailVo detail = service.detail(901L, created.getDepositId());
        assertThat(detail.getRemark()).isEqualTo("这是一款长期存单");
    }

    /** 建单+确认首期，返回 detail 里带完整 bill 的期次（tradeTime=11:22:33）。 */
    private FortuneBillVo confirmedBill() {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        service.confirmInstallment(c);
        return service.detail(901L, vo.getDepositId()).getInstallments().get(0).getBill();
    }

    @Test
    @DisplayName("P1-1 序列化级：FortuneBillVo.tradeTime 输出 yyyy-MM-dd HH:mm:ss，不含 T")
    void billVoTradeTimeNoT() throws Exception {
        FortuneBillVo bill = confirmedBill();
        String json = objectMapper.writeValueAsString(bill);
        org.assertj.core.api.Assertions.assertThat(json)
                .contains("\"tradeTime\":\"2026-12-18 11:22:33\"")
                .doesNotContain("2026-12-18T11:22:33");
    }

    @Test
    @DisplayName("P1-1 反序列化级：detail.bill 的 JSON 原样转 ModifyCommand 不抛异常，且 modify 成功（等价不改时间直接保存）")
    void billJsonRoundTripThenModify() throws Exception {
        FortuneBillVo bill = confirmedBill();
        // 模拟接口层：detail 返回的 bill JSON（tradeTime 保持输出字符串）原样提交
        String billJson = objectMapper.writeValueAsString(bill);
        // 前端不改时间直接保存 → 后端按 yyyy-MM-dd HH:mm:ss 反序列化
        FortuneBillModifyCommand cmd = objectMapper.readValue(billJson, FortuneBillModifyCommand.class);
        assertThat(cmd.getTradeTime()).isEqualTo(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        // 再走一遍 modify，应成功（不抛 500）
        billService.modify(cmd);
        assertThat(jdbc.queryForObject("select count(*) from fortune_bill where bill_id=?", Integer.class, bill.getBillId()))
                .isEqualTo(1);
    }

    private static final String DT_PATTERN = "^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$";

    @Test
    @DisplayName("P1-2：详情 confirmDate/tradeTime/receivedDate 输出空格格式、非零秒原样、不含 T")
    void detailTimeFieldsNoT() throws Exception {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        service.confirmInstallment(c);
        FortuneDepositExtraCommand ec = new FortuneDepositExtraCommand();
        ec.setBookId(901L); ec.setDepositId(vo.getDepositId()); ec.setAmount(new BigDecimal("1700"));
        ec.setReceivedDate(LocalDateTime.of(2026, 12, 18, 15, 30, 12));
        service.addExtraInterest(ec);

        FortuneDepositDetailVo detail = service.detail(901L, vo.getDepositId());
        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(detail));
        JsonNode inst = root.get("installments").get(0);
        JsonNode extra = root.get("extras").get(0);
        String confirmDate = inst.get("confirmDate").asText();
        String tradeTime = inst.get("tradeTime").asText();
        String receivedDate = extra.get("receivedDate").asText();
        assertThat(confirmDate).matches(DT_PATTERN).isEqualTo("2026-12-18 11:22:33").doesNotContain("T");
        assertThat(tradeTime).matches(DT_PATTERN).isEqualTo("2026-12-18 11:22:33").doesNotContain("T");
        assertThat(receivedDate).matches(DT_PATTERN).isEqualTo("2026-12-18 15:30:12").doesNotContain("T");
    }

    @Test
    @DisplayName("P2-1：机读导出 tradeTime 非 null 时为空格格式、不含 T、非零秒原样")
    void machineExportTradeTimeNoT() throws Exception {
        FortuneDepositDetailVo vo = createXue();
        Long firstId = installmentRepo.listByDepositId(vo.getDepositId()).get(0).getInstallmentId();
        jdbc.update("update fortune_deposit_installment set due_date='2026-12-10' where installment_id=?", firstId);
        FortuneDepositConfirmCommand c = new FortuneDepositConfirmCommand();
        c.setBookId(901L); c.setDepositId(vo.getDepositId()); c.setInstallmentId(firstId);
        c.setConfirmDate(LocalDateTime.of(2026, 12, 18, 11, 22, 33));
        service.confirmInstallment(c);

        FortuneDepositDetailVo detail = service.detail(901L, vo.getDepositId());
        var rows = service.toMachineExport(List.of(detail));
        JsonNode root = objectMapper.readTree(objectMapper.writeValueAsString(rows));
        String tradeTime = root.get(0).get("installments").get(0).get("tradeTime").asText();
        assertThat(tradeTime).matches(DT_PATTERN).isEqualTo("2026-12-18 11:22:33").doesNotContain("T");
    }
}
