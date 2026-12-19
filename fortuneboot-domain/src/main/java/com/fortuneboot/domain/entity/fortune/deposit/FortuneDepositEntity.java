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

/**
 * 存单主表。
 *
 * @author fortuneboot
 */
@Data
@TableName("fortune_deposit")
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositEntity extends BaseEntity<FortuneDepositEntity> {

    @Schema(description = "主键")
    @TableId(value = "deposit_id", type = IdType.AUTO)
    private Long depositId;

    @TableField("book_id") private Long bookId;
    @TableField("group_id") private Long groupId;
    @TableField("deposit_name") private String depositName;
    @TableField("request_id") private String requestId;
    @TableField("account_id") private Long accountId;
    @TableField("bank_account_id") private Long bankAccountId;
    @TableField("principal") private BigDecimal principal;
    @TableField("annual_rate") private BigDecimal annualRate;
    @TableField("start_date") private LocalDate startDate;
    @TableField("maturity_date") private LocalDate maturityDate;
    @TableField("term_months") private Integer termMonths;
    /** 1到期一次还本付息 2按期付息。 */
    @TableField("interest_type") private Integer interestType;
    @TableField("pay_frequency") private Integer payFrequency;
    @TableField("pay_day") private Integer payDay;
    /** 1存续中 2已到期结清 3已提前支取。 */
    @TableField("status") private Integer status;
    @TableField("installment_count") private Integer installmentCount;
    @TableField("total_interest") private BigDecimal totalInterest;
    @TableField("currency_code") private String currencyCode;
    @TableField("early_withdraw_date") private LocalDate earlyWithdrawDate;
    @TableField("early_withdraw_rate") private BigDecimal earlyWithdrawRate;
    @TableField("early_interest") private BigDecimal earlyInterest;
    @TableField("recovered_interest") private BigDecimal recoveredInterest;
    @TableField("remark") private String remark;
}
