package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 建单入参（§2.1）。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositAddCommand {

    @NotNull(message = "账本id不能为空")
    @Positive
    private Long bookId;

    /** 请求幂等ID。 */
    private String requestId;

    @NotBlank(message = "存单名称不能为空")
    @Size(max = 50)
    private String depositName;

    @NotNull(message = "银行卡账户不能为空")
    @Positive
    private Long bankAccountId;

    @NotNull(message = "本金不能为空")
    @DecimalMin(value = "0.01", message = "本金必须大于0")
    private BigDecimal principal;

    @NotNull(message = "年利率不能为空")
    @DecimalMin(value = "0.0001")
    @DecimalMax(value = "100")
    private BigDecimal annualRate;

    @NotNull(message = "起存日不能为空")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @NotNull(message = "期限不能为空")
    @Min(value = 1) @Max(value = 360)
    private Integer termMonths;

    /** 1到期一次还本付息 2按期付息。 */
    @NotNull(message = "付息方式不能为空")
    private Integer interestType;

    /** 1按月 2按季 3按年（按期付息必填）。 */
    private Integer payFrequency;

    /** 1~31（按期付息必填）。 */
    private Integer payDay;

    @Size(max = 200)
    private String remark;
}
