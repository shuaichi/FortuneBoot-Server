package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 提前支取入参（试算与确认共用）。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositEarlyWithdrawCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    /** 支取日，默认今天。 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate withdrawDate;
    /** 活期年利率（百分数），默认 0.35。 */
    private BigDecimal demandAnnualRate;
    /** 是否扣回已发利息。 */
    private Boolean recoverPaidInterest;
}
