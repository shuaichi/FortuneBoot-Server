package com.fortuneboot.domain.entity.fortune.deposit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fortuneboot.common.core.base.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 存单付息计划表（一期一行，建单时一次落库）。
 *
 * @author fortuneboot
 */
@Data
@TableName("fortune_deposit_installment")
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositInstallmentEntity extends BaseEntity<FortuneDepositInstallmentEntity> {

    @Schema(description = "主键")
    @TableId(value = "installment_id", type = IdType.AUTO)
    private Long installmentId;

    @TableField("deposit_id") private Long depositId;
    @TableField("book_id") private Long bookId;
    @TableField("seq") private Integer seq;
    @TableField("period_start") private LocalDate periodStart;
    @TableField("due_date") private LocalDate dueDate;
    @TableField("days") private Integer days;
    @TableField("interest_amount") private BigDecimal interestAmount;
    @TableField("principal_amount") private BigDecimal principalAmount;
    /** 1待收 2已确认 3已作废。 */
    @TableField("status") private Integer status;
    @TableField("confirm_date") private LocalDateTime confirmDate;
    @TableField("interest_bill_id") private Long interestBillId;
    @TableField("principal_bill_id") private Long principalBillId;
}
