package com.fortuneboot.domain.command.fortune.deposit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class FortuneDepositRemoveInstallmentCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @NotNull(message = "存单ID不能为空")
    @Positive
    private Long depositId;

    @NotNull(message = "分期记录ID不能为空")
    @Positive
    private Long installmentId;
}
