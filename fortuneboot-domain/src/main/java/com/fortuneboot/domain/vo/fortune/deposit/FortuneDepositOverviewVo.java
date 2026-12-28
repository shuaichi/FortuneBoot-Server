package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositOverviewVo {
    private Long bookId;
    private String bookCurrency;
    private Integer activeCount;
    private Integer maturedCount;
    private Integer earlyWithdrawnCount;
    private BigDecimal activePrincipalConverted;
    private BigDecimal expectedActiveInterestConverted;
    private BigDecimal receivedInterestConverted;
    private BigDecimal weightedAvgAnnualRate;
    private Integer upcoming30dMaturityCount;
    private BigDecimal upcoming30dMaturityAmountConverted;
    private Boolean fxConversionIncomplete;
    private List<CurrencySummaryVo> currencyBreakdown;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CurrencySummaryVo {
        private String currencyCode;
        private Integer activeCount;
        private BigDecimal activePrincipal;
        private BigDecimal expectedInterest;
        private BigDecimal weightedAvgRate;
    }
}
