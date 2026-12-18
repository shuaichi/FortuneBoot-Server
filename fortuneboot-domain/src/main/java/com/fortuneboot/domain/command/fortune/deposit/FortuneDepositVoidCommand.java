package com.fortuneboot.domain.command.fortune.deposit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 作废存单入参。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositVoidCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
}
