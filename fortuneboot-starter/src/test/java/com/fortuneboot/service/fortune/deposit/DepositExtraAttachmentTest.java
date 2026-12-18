package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * B：额外利息 multipart 附件 + 到账账户校验 + 时间到秒。
 */
class DepositExtraAttachmentTest extends DepositIntegrationTestBase {

    @Autowired FortuneDepositService service;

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

    private FortuneDepositExtraCommand extraCmd(Long depositId) {
        FortuneDepositExtraCommand c = new FortuneDepositExtraCommand();
        c.setBookId(901L);
        c.setDepositId(depositId);
        c.setAmount(new BigDecimal("1700"));
        c.setReceivedDate(LocalDateTime.of(2026, 12, 18, 10, 30, 25));
        c.setRemark("季度分红");
        return c;
    }

    @Test
    @DisplayName("带附件提交：fortune_file 有1条且bill_id=收入账单，详情extras含文件名")
    void withAttachment() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand c = extraCmd(vo.getDepositId());
        MultipartFile file = new MockMultipartFile("files", "利息单.png", "image/png", "bytes".getBytes());
        c.setFileList(List.of(file));

        FortuneDepositExtraVo result = service.addExtraInterest(c);

        Integer fileCount = jdbc.queryForObject(
                "select count(*) from fortune_file where bill_id=? and original_name='利息单.png'",
                Integer.class, result.getBillId());
        assertThat(fileCount).isEqualTo(1);
        var extras = service.detail(901L, vo.getDepositId()).getExtras();
        assertThat(extras).hasSize(1);
        assertThat(extras.get(0).getFileNames()).containsExactly("利息单.png");
        assertThat(extras.get(0).getReceivedDate()).isEqualTo(LocalDateTime.of(2026, 12, 18, 10, 30, 25));
        assertThat(extras.get(0).getAccountName()).isEqualTo("银行卡A");
    }

    @Test
    @DisplayName("默认账户=存单银行卡；传另一张卡→流水进那张卡")
    void accountSelection() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand c = extraCmd(vo.getDepositId());
        c.setAccountId(1002L);
        BigDecimal before = DepositTestSupport.balance(jdbc, 1002L);

        service.addExtraInterest(c);

        assertThat(DepositTestSupport.balance(jdbc, 1002L)).isEqualByComparingTo(before.add(new BigDecimal("1700")));
        var extras = service.detail(901L, vo.getDepositId()).getExtras();
        assertThat(extras.get(0).getAccountName()).isEqualTo("银行卡B");
    }

    @Test
    @DisplayName("非法账户→33010且无任何落库")
    void invalidAccount() {
        FortuneDepositDetailVo vo = createXue();
        FortuneDepositExtraCommand c = extraCmd(vo.getDepositId());
        c.setAccountId(999999L);
        int billsBefore = DepositTestSupport.count(jdbc, "fortune_bill");

        assertThatThrownBy(() -> service.addExtraInterest(c))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.DEPOSIT_EXTRA_ACCOUNT_INVALID);
        assertThat(DepositTestSupport.count(jdbc, "fortune_bill")).isEqualTo(billsBefore);
        assertThat(DepositTestSupport.count(jdbc, "fortune_deposit_extra")).isZero();
    }
}
