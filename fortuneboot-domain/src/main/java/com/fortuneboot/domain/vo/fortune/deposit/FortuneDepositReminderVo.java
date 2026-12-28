package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositReminderVo {
    private Long depositId;
    private Long installmentId;
    private String depositName;
    private String currencyCode;
    private String payeeName;
    private String bankAccountName;
    private Integer seq;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate dueDate;
    private Long earlyDays;
    private Long overdueDays;
    private BigDecimal interestAmount;
    private BigDecimal principalAmount;
    private Integer reminderType;
    private String reminderTypeDesc;
    private String reminderText;
}
