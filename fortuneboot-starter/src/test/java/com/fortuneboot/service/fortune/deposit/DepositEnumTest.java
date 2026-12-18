package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositReminderTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T-01 枚举映射单测：值↔描述、非法值抛错、常量口径。
 */
class DepositEnumTest {

    @Test
    @DisplayName("账户类型枚举新增固定存款=5")
    void accountType_deposit() {
        assertThat(AccountTypeEnum.DEPOSIT.getValue()).isEqualTo(5);
        assertThat(AccountTypeEnum.DEPOSIT.getDescription()).isEqualTo("固定存款");
        assertThat(AccountTypeEnum.getEnumByValue(5)).isEqualTo(AccountTypeEnum.DEPOSIT);
    }

    @Test
    @DisplayName("付息方式：1到期一次还本付息 / 2按期付息")
    void interestType_mapping() {
        assertThat(DepositInterestTypeEnum.MATURITY.getValue()).isEqualTo(1);
        assertThat(DepositInterestTypeEnum.MATURITY.getDescription()).isEqualTo("到期一次还本付息");
        assertThat(DepositInterestTypeEnum.PERIODIC.getValue()).isEqualTo(2);
        assertThat(DepositInterestTypeEnum.PERIODIC.getDescription()).isEqualTo("按期付息");
        assertThat(DepositInterestTypeEnum.getEnumByValue(2)).isEqualTo(DepositInterestTypeEnum.PERIODIC);
    }

    @Test
    @DisplayName("付息频率：月step=1 / 季step=3 / 年step=12")
    void payFrequency_mappingAndStep() {
        assertThat(DepositPayFrequencyEnum.MONTHLY.getValue()).isEqualTo(1);
        assertThat(DepositPayFrequencyEnum.MONTHLY.getStepMonths()).isEqualTo(1);
        assertThat(DepositPayFrequencyEnum.QUARTERLY.getValue()).isEqualTo(2);
        assertThat(DepositPayFrequencyEnum.QUARTERLY.getStepMonths()).isEqualTo(3);
        assertThat(DepositPayFrequencyEnum.YEARLY.getValue()).isEqualTo(3);
        assertThat(DepositPayFrequencyEnum.YEARLY.getStepMonths()).isEqualTo(12);
        assertThat(DepositPayFrequencyEnum.getEnumByValue(3)).isEqualTo(DepositPayFrequencyEnum.YEARLY);
    }

    @Test
    @DisplayName("存单状态：1存续中 / 2已到期结清 / 3已提前支取")
    void status_mapping() {
        assertThat(DepositStatusEnum.ACTIVE.getValue()).isEqualTo(1);
        assertThat(DepositStatusEnum.ACTIVE.getDescription()).isEqualTo("存续中");
        assertThat(DepositStatusEnum.MATURED.getValue()).isEqualTo(2);
        assertThat(DepositStatusEnum.MATURED.getDescription()).isEqualTo("已到期结清");
        assertThat(DepositStatusEnum.EARLY_WITHDRAWN.getValue()).isEqualTo(3);
        assertThat(DepositStatusEnum.EARLY_WITHDRAWN.getDescription()).isEqualTo("已提前支取");
    }

    @Test
    @DisplayName("期次状态：1待收 / 2已确认 / 3已作废")
    void installmentStatus_mapping() {
        assertThat(DepositInstallmentStatusEnum.PENDING.getValue()).isEqualTo(1);
        assertThat(DepositInstallmentStatusEnum.PENDING.getDescription()).isEqualTo("待收");
        assertThat(DepositInstallmentStatusEnum.CONFIRMED.getValue()).isEqualTo(2);
        assertThat(DepositInstallmentStatusEnum.CONFIRMED.getDescription()).isEqualTo("已确认");
        assertThat(DepositInstallmentStatusEnum.VOIDED.getValue()).isEqualTo(3);
        assertThat(DepositInstallmentStatusEnum.VOIDED.getDescription()).isEqualTo("已作废");
    }

    @Test
    @DisplayName("提醒类型三种：按期利息 / 末期还本付息 / 到期一次还本付息")
    void reminderType_mapping() {
        assertThat(DepositReminderTypeEnum.INTEREST.getValue()).isEqualTo(1);
        assertThat(DepositReminderTypeEnum.INTEREST.getDescription()).isEqualTo("按期利息");
        assertThat(DepositReminderTypeEnum.FINAL.getValue()).isEqualTo(2);
        assertThat(DepositReminderTypeEnum.FINAL.getDescription()).isEqualTo("末期还本付息");
        assertThat(DepositReminderTypeEnum.ONE_TIME.getValue()).isEqualTo(3);
        assertThat(DepositReminderTypeEnum.ONE_TIME.getDescription()).isEqualTo("到期一次还本付息");
    }

    @Test
    @DisplayName("非法枚举值统一抛 IllegalArgumentException")
    void illegalValue_throws() {
        assertThatThrownBy(() -> DepositInterestTypeEnum.getEnumByValue(9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DepositPayFrequencyEnum.getEnumByValue(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DepositStatusEnum.getEnumByValue(99))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DepositInstallmentStatusEnum.getEnumByValue(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DepositReminderTypeEnum.getEnumByValue(9))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("常量口径：365天 / 活期0.35% / 金额2位 / 利率4位 / HALF_UP / 理财收益")
    void constants_values() {
        assertThat(DepositConstants.DAYS_PER_YEAR).isEqualTo(365);
        assertThat(DepositConstants.DEFAULT_DEMAND_RATE).isEqualByComparingTo(new BigDecimal("0.35"));
        assertThat(DepositConstants.AMOUNT_SCALE).isEqualTo(2);
        assertThat(DepositConstants.RATE_SCALE).isEqualTo(4);
        assertThat(DepositConstants.ROUNDING).isEqualTo(RoundingMode.HALF_UP);
        assertThat(DepositConstants.INTEREST_CATEGORY_NAME).isEqualTo("理财收益");
        assertThat(DepositConstants.DEFAULT_DEPOSIT_NAME_PREFIX).isEqualTo("存单-");
    }
}
