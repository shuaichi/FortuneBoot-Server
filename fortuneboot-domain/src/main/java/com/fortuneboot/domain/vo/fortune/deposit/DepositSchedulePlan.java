package com.fortuneboot.domain.vo.fortune.deposit;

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
public class DepositSchedulePlan {
    private LocalDate maturityDate;
    private Integer dayCountType;
    private String dayCountTypeDesc;
    private BigDecimal totalInterest;
    private Integer installmentCount;
    private List<DepositScheduleInstallment> installments;
}
