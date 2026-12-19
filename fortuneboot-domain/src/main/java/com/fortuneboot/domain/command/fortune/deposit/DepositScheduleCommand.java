package com.fortuneboot.domain.command.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 计息内核入参（纯数据，无 Spring/DB）。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class DepositScheduleCommand {
    /** 本金。 */
    private BigDecimal principal;
    /** 年利率（百分数，如 9.00 表示 9%）。 */
    private BigDecimal annualRate;
    /** 起存日 = 起息日。 */
    private LocalDate startDate;
    /** 期限（月）。 */
    private Integer termMonths;
    /** 付息方式：1 到期一次还本付息 / 2 按期付息。 */
    private Integer interestType;
    /** 付息频率：1按月 2按季 3按年（按期付息必填）。 */
    private Integer payFrequency;
    /** 付息日 1~31（按期付息必填）。 */
    private Integer payDay;
}
