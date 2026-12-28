package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class FortuneDepositConfirmCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @NotNull(message = "存单ID不能为空")
    @Positive
    private Long depositId;

    @NotNull(message = "分期记录ID不能为空")
    @Positive
    private Long installmentId;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime confirmDate;

    @Size(max = 200, message = "备注长度不能超过200个字符")
    private String remark;
}
