package com.fortuneboot.domain.command.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class FortuneDepositAddCommand {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    @Size(max = 50, message = "存单名称长度不能超过50个字符")
    private String depositName;

    @Size(max = 64, message = "幂等请求ID长度不能超过64个字符")
    private String requestId;

    @NotNull(message = "关联银行卡账户不能为空")
    @Positive
    private Long bankAccountId;

    @Positive(message = "发卡机构ID必须为正整数")
    private Long payeeId;

    @Positive(message = "利息收入分类ID必须为正整数")
    private Long interestCategoryId;

    /** 1=从储蓄卡划转新购（默认），2=历史存量存单初始化补录 */
    private Integer fundingMode;

    /** 存量补录模式下是否将起存日至今日前的历史纯利息期次标记为既往已结（默认 true） */
    private Boolean markHistoricalInstallmentsSettled;

    /** 1=对年对月(30/360)，2=Actual/365，3=Actual/360（为空时按关联账户币种自动推导） */
    private Integer dayCountType;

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

    @Size(max = 200, message = "备注长度不能超过200个字符")
    private String remark;
}
