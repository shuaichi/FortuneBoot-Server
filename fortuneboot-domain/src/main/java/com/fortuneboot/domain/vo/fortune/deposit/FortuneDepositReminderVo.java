package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 待确认提醒项（§2.6）。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositReminderVo {
    private Long depositId;
    private String depositName;
    private Long installmentId;
    /** 1按期利息 2末期还本付息 3到期一次还本付息。 */
    private Integer reminderType;
    private String reminderTypeDesc;
    private LocalDate dueDate;
    private Integer overdueDays;
    private BigDecimal interestAmount;
    private BigDecimal principalAmount;
    private BigDecimal totalAmount;
    private String text;
}
