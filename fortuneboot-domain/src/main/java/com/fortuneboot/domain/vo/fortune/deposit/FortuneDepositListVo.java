package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class FortuneDepositListVo {
    private Long depositId;
    private Long bookId;
    private String depositName;
    private Integer status;
    private String statusDesc;
    private Integer fundingMode;
    private String fundingModeDesc;
    private Integer dayCountType;
    private String dayCountTypeDesc;
    private String currencyCode;
    private BigDecimal principal;
    private BigDecimal annualRate;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate maturityDate;
    private Integer termMonths;
    private Integer interestType;
    private String interestTypeDesc;
    private Integer payFrequency;
    private String payFrequencyDesc;
    private Integer payDay;
    private Long bankAccountId;
    private String bankAccountName;
    private Long payeeId;
    private String payeeName;
    private Long interestCategoryId;
    private String interestCategoryName;
    private Long depositAccountId;
    private Integer installmentCount;
    private BigDecimal totalInterest;
    private BigDecimal receivedInterest;
    private Integer remainingInstallmentCount;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate nextDueDate;
    private BigDecimal nextInterestAmount;
    private Boolean cleanEditable;
    private String remark;
}
