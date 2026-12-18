package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 派息计划预览入参（只读，不落库）。
 * 字段与计息内核 DepositScheduleCommand 一致，额外带 bookId 用于权限校验与账本归属。
 *
 * @author fortuneboot
 */
@Data
public class DepositPreviewScheduleCommand {
    @NotNull @Positive
    private Long bookId;

    @NotNull
    @DecimalMin(value = "0.01", message = "本金必须大于0")
    private BigDecimal principal;

    @NotNull
    @DecimalMin(value = "0.0001")
    @DecimalMax(value = "100")
    private BigDecimal annualRate;

    @NotNull
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @NotNull
    @Min(value = 1) @Max(value = 360)
    private Integer termMonths;

    /** 1到期一次还本付息 2按期付息。 */
    @NotNull
    private Integer interestType;

    /** 1按月 2按季 3按年（按期付息必填）。 */
    private Integer payFrequency;

    /** 1~31（按期付息必填）。 */
    private Integer payDay;
}
