package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 存单编辑入参：字段与建单一致 + depositId。
 * 档1（干净单）全字段可改；档2（已有流水）仅 depositName/remark 可改，其余改动抛 33015。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositModifyCommand {
    @NotNull @Positive
    private Long bookId;
    @NotNull @Positive
    private Long depositId;
    @Size(max = 50)
    private String depositName;
    @NotNull @Positive
    private Long bankAccountId;
    @NotNull
    @DecimalMin(value = "0.01", message = "本金必须大于0")
    private BigDecimal principal;
    @NotNull
    @DecimalMin(value = "0.0001") @DecimalMax(value = "100")
    private BigDecimal annualRate;
    @NotNull
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @NotNull
    @Min(value = 1) @Max(value = 360)
    private Integer termMonths;
    @NotNull
    private Integer interestType;
    private Integer payFrequency;
    private Integer payDay;
    @Size(max = 200)
    private String remark;
}
