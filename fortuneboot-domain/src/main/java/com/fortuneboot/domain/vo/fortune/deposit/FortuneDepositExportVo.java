package com.fortuneboot.domain.vo.fortune.deposit;

import com.fortuneboot.common.annotation.ExcelColumn;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 人读导出（exportHuman）：中文列名，12 列。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositExportVo {

    @ExcelColumn(name = "存单名称")
    private String depositName;
    @ExcelColumn(name = "本金")
    private BigDecimal principal;
    @ExcelColumn(name = "年利率")
    private BigDecimal annualRate;
    @ExcelColumn(name = "起存日")
    private LocalDate startDate;
    @ExcelColumn(name = "期限")
    private Integer termMonths;
    @ExcelColumn(name = "付息方式")
    private String interestTypeDesc;
    @ExcelColumn(name = "付息日")
    private Integer payDay;
    @ExcelColumn(name = "到期日")
    private LocalDate maturityDate;
    @ExcelColumn(name = "累计已收利息")
    private BigDecimal receivedInterest;
    @ExcelColumn(name = "剩余期数")
    private Integer remainingInstallmentCount;
    @ExcelColumn(name = "下次付息日")
    private LocalDate nextDueDate;
    @ExcelColumn(name = "状态")
    private String statusDesc;
}
