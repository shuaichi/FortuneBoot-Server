package com.fortuneboot.domain.command.fortune.deposit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepositScheduleCommand {
    private BigDecimal principal;
    private BigDecimal annualRate;
    private LocalDate startDate;
    private Integer termMonths;
    private Integer interestType;
    private Integer payFrequency;
    private Integer payDay;
    private Integer dayCountType;
    private String currencyCode;
    private Integer fundingMode;
    private Boolean markHistoricalInstallmentsSettled;
    private LocalDate valuationToday;
}
