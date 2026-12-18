package com.fortuneboot.domain.command.fortune.deposit;

import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 作废存单入参。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositVoidCommand {
    @Positive
    private Long bookId;
    @Positive
    private Long depositId;
}
