package com.fortuneboot.domain.command.fortune.deposit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 删除一笔额外利息派生流水（extra 行一并删除）。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositRemoveExtraCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @NotNull @Positive
    private Long extraId;
}
