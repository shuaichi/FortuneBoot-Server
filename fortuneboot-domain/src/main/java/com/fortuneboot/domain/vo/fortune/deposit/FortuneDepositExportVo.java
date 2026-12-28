package com.fortuneboot.domain.vo.fortune.deposit;

import com.fortuneboot.common.annotation.ExcelColumn;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class FortuneDepositExportVo {

    @ExcelColumn(name = "存单ID")
    private Long depositId;

    @ExcelColumn(name = "存单名称")
    private String depositName;

    @ExcelColumn(name = "状态")
    private String statusDesc;

    @ExcelColumn(name = "入账方式")
    private String fundingModeDesc;

    @ExcelColumn(name = "币种")
    private String currencyCode;

    @ExcelColumn(name = "本金")
    private BigDecimal principal;

    @ExcelColumn(name = "年利率(%)")
    private BigDecimal annualRate;

    @ExcelColumn(name = "计息基准")
    private String dayCountTypeDesc;

    @ExcelColumn(name = "起存日")
    private String startDate;

    @ExcelColumn(name = "到期日")
    private String maturityDate;

    @ExcelColumn(name = "期限(月)")
    private Integer termMonths;

    @ExcelColumn(name = "付息方式")
    private String interestTypeDesc;

    @ExcelColumn(name = "发卡机构")
    private String payeeName;

    @ExcelColumn(name = "关联银行卡")
    private String bankAccountName;

    @ExcelColumn(name = "收益分类")
    private String interestCategoryName;

    @ExcelColumn(name = "计划总利息")
    private BigDecimal totalInterest;

    @ExcelColumn(name = "已收净利息")
    private BigDecimal receivedInterest;

    @ExcelColumn(name = "总期数")
    private Integer installmentCount;

    @ExcelColumn(name = "剩余待确认期数")
    private Integer remainingInstallmentCount;

    @ExcelColumn(name = "备注")
    private String remark;
}
