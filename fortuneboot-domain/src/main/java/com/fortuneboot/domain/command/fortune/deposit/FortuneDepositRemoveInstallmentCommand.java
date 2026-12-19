package com.fortuneboot.domain.command.fortune.deposit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 删除某期已确认的派生流水（期次回到待收，可重新确认）。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositRemoveInstallmentCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @NotNull @Positive
    private Long installmentId;
}
