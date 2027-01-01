package com.fortuneboot.domain.entity.fortune;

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
 * 账单流水表
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/3 23:08
 **/
@Data
@TableName("fortune_bill")
@EqualsAndHashCode(callSuper = true)
public class FortuneBillEntity extends BaseEntity<FortuneBillEntity> {

    @Schema(description = "主键")
    @TableId(value = "bill_id", type = IdType.AUTO)
    private Long billId;

    @Schema(description = "账本id")
    @TableField("book_id")
    private Long bookId;

    @Schema(description = "标题")
    @TableField("title")
    private String title;

    @Schema(description = "交易时间")
    @TableField("trade_time")
    private LocalDateTime tradeTime;

    @Schema(description = "账户id")
    @TableField("account_id")
    private Long accountId;

    @Schema(description = "金额")
    @TableField("amount")
    private BigDecimal amount;

    @Schema(description = "汇率转换后的金额")
    @TableField("converted_amount")
    private BigDecimal convertedAmount;

    @Schema(description = "折算为账本默认币种的金额")
    @TableField("book_converted_amount")
    private BigDecimal bookConvertedAmount;

    @Schema(description = "交易对象")
    @TableField("payee_id")
    private Long payeeId;

    /**
     * com.fortuneboot.common.enums.fortune.BillTypeEnum
     */
    @Schema(description = "流水类型")
    @TableField("bill_type")
    private Integer billType;

    @Schema(description = "转账到的账户")
    @TableField("to_account_id")
    private Long toAccountId;

    @Schema(description = "是否确认")
    @TableField("confirm")
    private Boolean confirm;

    @Schema(description = "是否统计")
    @TableField("include")
    private Boolean include;

    @Schema(description = "单据ID")
    @TableField("order_id")
    private Long orderId;

    @Schema(description = "单据组件")
    @TableField("order_component")
    private String orderComponent;

    @Schema(description = "单据账本版本")
    @TableField("order_ledger_version")
    private Integer orderLedgerVersion;

    @Schema(description = "关联归物id（仅普通收入/支出/退款账单可关联）")
    @TableField("goods_keeper_id")
    private Long goodsKeeperId;

    @Schema(description = "关联存单ID")
    @TableField("deposit_id")
    private Long depositId;

    @Schema(description = "存单派生流水角色（DepositBillRoleEnum）")
    @TableField("deposit_bill_role")
    private String depositBillRole;

    @Schema(description = "关联原支出账单ID")
    @TableField("refund_of_bill_id")
    private Long refundOfBillId;

    @Schema(description = "原支出单累计有效已退原币金额")
    @TableField("refunded_amount")
    private BigDecimal refundedAmount;

    @Schema(description = "备注")
    @TableField("remark")
    private String remark;

    @Schema(description = "回收站")
    @TableField("recycle_bin")
    private Boolean recycleBin;
}
