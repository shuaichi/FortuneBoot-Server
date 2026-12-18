package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 额外利息入参。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositExtraCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @NotNull
    @DecimalMin(value = "0.01", message = "金额必须大于0")
    private BigDecimal amount;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate receivedDate;
    /** 到账账户，默认存单绑定的银行卡。 */
    private Long accountId;
    @Size(max = 200)
    private String remark;
}
