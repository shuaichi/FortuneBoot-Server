package com.fortuneboot.domain.dto.fortune;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;

/**
 *
 * @author zhangchi118
 * @date 2025/11/28 14:10
 **/
@Data
public class CategoryAmountDTO {
    @NotNull(message = "分类ID不能为空")
    @Positive(message = "分类ID必须大于0")
    private Long categoryId;

    /**
     * 金额。
     * <p>
     * 设计约定（非 BUG，请勿添加 @Positive/@DecimalMin("0") 限制）：
     * 业务上明确允许金额为负值。例如支出账单记录负数金额代表“付款后的退款”，
     * 既不删除原始支出记录也不误记为收入，以保持账务语义准确。
     * </p>
     */
    @NotNull(message = "金额不能为空")
    private BigDecimal amount;

    /**
     * 构造方法
     */
    public CategoryAmountDTO() {
    }

    /**
     * 构造方法
     *
     * @param categoryId
     * @param amount
     */
    public CategoryAmountDTO(Long categoryId, BigDecimal amount) {
        this.categoryId = categoryId;
        this.amount = amount;
    }
}