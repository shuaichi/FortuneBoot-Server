package com.fortuneboot.domain.entity.fortune.deposit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fortuneboot.common.core.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@TableName("fortune_deposit")
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositEntity extends BaseEntity<FortuneDepositEntity> {

    @TableId(value = "deposit_id", type = IdType.AUTO)
    private Long depositId;

    @TableField("book_id")
    private Long bookId;

    @TableField("group_id")
    private Long groupId;

    @TableField("deposit_name")
    private String depositName;

    @TableField("request_id")
    private String requestId;

    @TableField("request_hash")
    private String requestHash;

    @TableField("account_id")
    private Long accountId;

    @TableField("bank_account_id")
    private Long bankAccountId;

    @TableField("payee_id")
    private Long payeeId;

    @TableField("interest_category_id")
    private Long interestCategoryId;

    @TableField("funding_mode")
    private Integer fundingMode;

    @TableField("day_count_type")
    private Integer dayCountType;

    @TableField("principal")
    private BigDecimal principal;

    @TableField("annual_rate")
    private BigDecimal annualRate;

    @TableField("start_date")
    private LocalDate startDate;

    @TableField("maturity_date")
    private LocalDate maturityDate;

    @TableField("term_months")
    private Integer termMonths;

    @TableField("interest_type")
    private Integer interestType;

    @TableField("pay_frequency")
    private Integer payFrequency;

    @TableField("pay_day")
    private Integer payDay;

    @TableField("status")
    private Integer status;

    @TableField("installment_count")
    private Integer installmentCount;

    @TableField("total_interest")
    private BigDecimal totalInterest;

    @TableField("currency_code")
    private String currencyCode;

    @TableField("principal_in_bill_id")
    private Long principalInBillId;

    @TableField("early_withdraw_date")
    private LocalDate earlyWithdrawDate;

    @TableField("early_withdraw_rate")
    private BigDecimal earlyWithdrawRate;

    @TableField("early_interest")
    private BigDecimal earlyInterest;

    @TableField("recovered_interest")
    private BigDecimal recoveredInterest;

    @TableField("early_principal_bill_id")
    private Long earlyPrincipalBillId;

    @TableField("early_interest_bill_id")
    private Long earlyInterestBillId;

    @TableField("remark")
    private String remark;
}
