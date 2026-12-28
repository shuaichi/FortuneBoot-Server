package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class DepositPreviewScheduleCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    private Long bankAccountId;

    @NotNull(message = "本金不能为空")
    private BigDecimal principal;

    @NotNull(message = "年利率不能为空")
    private BigDecimal annualRate;

    @NotNull(message = "起存日不能为空")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @NotNull(message = "期限不能为空")
    private Integer termMonths;

    @NotNull(message = "付息方式不能为空")
    private Integer interestType;

    private Integer payFrequency;

    private Integer payDay;

    private Integer dayCountType;

    private Integer fundingMode;

    private Boolean markHistoricalInstallmentsSettled;
}
