package com.fortuneboot.domain.command.fortune;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 关联原支出账单的退款请求命令（v1.9.3 红字冲销引擎）。
 */
@Data
public class FortuneBillRefundCommand {

    @NotNull(message = "账本不能为空")
    @Positive(message = "账本ID必须为正整数")
    private Long bookId;

    @NotNull(message = "关联原支出账单不能为空")
    @Positive(message = "原支出账单ID必须为正整数")
    private Long refundOfBillId;

    @Positive(message = "退回账户ID必须为正整数")
    private Long accountId;

    @NotNull(message = "退款金额不能为空")
    @DecimalMin(value = "0.0001", message = "退款金额必须大于0")
    private BigDecimal amount;

    @DecimalMin(value = "0.0001", message = "折算金额必须大于0")
    private BigDecimal convertedAmount;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime tradeTime;

    @Size(max = 50, message = "标题长度不能超过50个字符")
    private String title;

    @Positive(message = "冲销分类ID必须为正整数")
    private Long categoryId;

    @JsonAlias({"tagIdList"})
    @Size(max = 100, message = "标签数量不能超过100")
    private List<Long> tagIds;

    @Positive(message = "交易对象ID必须为正整数")
    private Long payeeId;

    private Boolean confirm;

    private Boolean include;

    @Size(max = 512, message = "备注长度不能超过512个字符")
    private String remark;

    @Size(max = 64, message = "请求幂等ID长度不能超过64个字符")
    private String requestId;
}
