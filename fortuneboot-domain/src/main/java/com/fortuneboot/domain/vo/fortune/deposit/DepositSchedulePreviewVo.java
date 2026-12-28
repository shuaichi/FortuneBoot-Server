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
public class DepositSchedulePreviewVo {
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate maturityDate;
    private String currencyCode;
    private Integer dayCountType;
    private String dayCountTypeDesc;
    private BigDecimal totalInterest;
    private Integer installmentCount;
    private List<DepositScheduleInstallment> installments;
}
