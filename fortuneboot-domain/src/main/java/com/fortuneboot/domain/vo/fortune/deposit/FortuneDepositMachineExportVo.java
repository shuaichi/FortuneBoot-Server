package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositMachineExportVo {
    private Long depositId;
    private Long bookId;
    private String depositName;
    private Integer status;
    private Integer fundingMode;
    private Integer dayCountType;
    private String currencyCode;
    private BigDecimal principal;
    private BigDecimal annualRate;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate maturityDate;
    private Integer termMonths;
    private Integer interestType;
    private Integer payFrequency;
    private Integer payDay;
    private Long bankAccountId;
    private Long payeeId;
    private Long interestCategoryId;
    private BigDecimal totalInterest;
    private BigDecimal receivedInterest;
    private Integer installmentCount;
    private String remark;
    private List<FortuneDepositDetailVo.InstallmentVo> installments;
    private List<FortuneDepositDetailVo.ExtraVo> extras;
}
