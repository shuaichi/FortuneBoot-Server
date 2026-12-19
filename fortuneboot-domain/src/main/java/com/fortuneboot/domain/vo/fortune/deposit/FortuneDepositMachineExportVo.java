package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 机读导出（exportMachine）：字段名固定英文、枚举原值+枚举名、日期 ISO-8601、金额两位小数字符串。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositMachineExportVo {
    private Long depositId;
    private String depositName;
    private Integer status;
    private String statusName;
    private String currencyCode;
    private String principal;
    private String annualRate;
    private String startDate;
    private String maturityDate;
    private Integer termMonths;
    private Integer interestType;
    private String interestTypeName;
    private Integer payFrequency;
    private Integer payDay;
    private String totalInterest;
    private String receivedInterest;
    private Integer remainingInstallmentCount;
    private String nextDueDate;
    private Integer installmentCount;
    private List<Installment> installments;

    @Data
    @Builder
    public static class Installment {
        private Integer seq;
        private String periodStart;
        private String dueDate;
        private Integer days;
        private String interestAmount;
        /** 派生流水实际金额（两位小数字符串，未确认为空）。 */
        private String actualAmount;
        private String principalAmount;
        private Integer status;
        private String statusName;
        private String accountName;
        private String tradeTime;
        private String remark;
        private java.util.List<String> fileNames;
    }
}
