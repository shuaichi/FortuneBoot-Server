package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class FortuneDepositModifyCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @NotNull(message = "存单ID不能为空")
    @Positive
    private Long depositId;

    @Size(max = 50, message = "存单名称长度不能超过50个字符")
    private String depositName;

    private Long bankAccountId;

    private Long payeeId;

    private Long interestCategoryId;

    private Integer fundingMode;

    private Boolean markHistoricalInstallmentsSettled;

    private Integer dayCountType;

    private BigDecimal principal;

    private BigDecimal annualRate;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    private Integer termMonths;

    private Integer interestType;

    private Integer payFrequency;

    private Integer payDay;

    @Size(max = 200, message = "备注长度不能超过200个字符")
    private String remark;
}
