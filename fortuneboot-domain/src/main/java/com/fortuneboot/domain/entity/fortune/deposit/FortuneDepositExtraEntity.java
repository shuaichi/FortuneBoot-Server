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
import java.time.LocalDateTime;

/**
 * 存单额外利息表。
 *
 * @author fortuneboot
 */
@Data
@TableName("fortune_deposit_extra")
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositExtraEntity extends BaseEntity<FortuneDepositExtraEntity> {

    @Schema(description = "主键")
    @TableId(value = "extra_id", type = IdType.AUTO)
    private Long extraId;

    @TableField("deposit_id") private Long depositId;
    @TableField("book_id") private Long bookId;
    @TableField("amount") private BigDecimal amount;
    @TableField("received_date") private LocalDateTime receivedDate;
    @TableField("account_id") private Long accountId;
    @TableField("bill_id") private Long billId;
    @TableField("remark") private String remark;
}
