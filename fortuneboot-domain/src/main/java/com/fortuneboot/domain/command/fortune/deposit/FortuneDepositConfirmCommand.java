package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;

/**
 * 确认到账入参。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositConfirmCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @NotNull @Positive
    private Long installmentId;
    /** 确认日，默认今天。 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate confirmDate;
}
