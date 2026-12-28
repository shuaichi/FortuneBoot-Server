package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class FortuneDepositEarlyWithdrawCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @NotNull(message = "存单ID不能为空")
    @Positive
    private Long depositId;

    @NotNull(message = "提前支取日期不能为空")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate withdrawDate;

    @NotNull(message = "活期年利率不能为空")
    private BigDecimal demandAnnualRate;

    private Boolean recoverPaidInterest = Boolean.TRUE;

    @Size(max = 200, message = "备注长度不能超过200个字符")
    private String remark;
}
