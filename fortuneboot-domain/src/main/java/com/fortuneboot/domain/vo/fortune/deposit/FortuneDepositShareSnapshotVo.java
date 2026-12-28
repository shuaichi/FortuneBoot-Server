package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 家庭定存分享海报与拟真电子存单轻量聚合快照（PRD §1 #7 & §2.6）。
 * <p>
 * 【工程约束 / 防误报】GraalVM Native Image 零 AWT 守卫：
 * 服务端严格只返回纯 JSON POJO 快照，绝不引入 java.awt.*、javax.imageio.*、iText 中文字体或无头浏览器；
 * 高清 3x 海报 PNG 与矢量分页 A4 PDF 完全由客户端双引擎实时渲染。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FortuneDepositShareSnapshotVo {
    private Long bookId;
    private String bookName;
    private String bookCurrency;
    private String groupName;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime generatedAt;

    private Integer totalCount;
    private Integer activeCount;
    private BigDecimal totalPrincipalConverted;
    private BigDecimal totalExpectedInterestConverted;
    private BigDecimal totalReceivedInterestConverted;
    private BigDecimal totalMaturityAmountConverted;
    private BigDecimal weightedAvgAnnualRate;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate earliestMaturityDate;
    private String nextMaturityDepositName;
    private Long nextMaturityDays;
    private Boolean fxConversionIncomplete;

    private List<CurrencyBucketVo> currencyBreakdown;
    private List<BankBucketVo> bankBreakdown;
    private List<MaturityTimelineBucketVo> maturityTimeline;
    private List<ShareDepositItemVo> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CurrencyBucketVo {
        private String currencyCode;
        private Integer count;
        private BigDecimal totalPrincipal;
        private BigDecimal totalExpectedInterest;
        private BigDecimal totalReceivedInterest;
        private BigDecimal convertedPrincipal;
        private BigDecimal sharePercent;
        private BigDecimal weightedAvgRate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BankBucketVo {
        private String institutionName;
        private Integer count;
        private BigDecimal convertedPrincipal;
        private BigDecimal sharePercent;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MaturityTimelineBucketVo {
        private String yearMonth;
        private Integer count;
        private BigDecimal convertedPrincipal;
        private BigDecimal convertedInterest;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShareDepositItemVo {
        private Long depositId;
        private String certificateNo;
        private String depositName;
        private Integer status;
        private String statusDesc;
        private String currencyCode;
        private BigDecimal principal;
        private BigDecimal convertedPrincipal;
        private BigDecimal sharePercent;
        private BigDecimal annualRate;
        private Integer dayCountType;
        private String dayCountTypeDesc;
        private Integer fundingMode;
        private String fundingModeDesc;
        private Integer interestType;
        private String interestTypeDesc;
        private String payFrequencyDesc;
        private Integer termMonths;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate maturityDate;
        private Long heldDays;
        private Long remainingDays;
        private BigDecimal progressPercent;
        private BigDecimal totalInterest;
        private BigDecimal receivedInterest;
        private BigDecimal maturityTotalAmount;
        private String institutionName;
        private String bankAccountName;
        private String bankCardTail4;
        private String bankCardNoFull;
        private String interestCategoryName;
        private Integer installmentCount;
        private Integer confirmedInstallmentCount;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate nextDueDate;
        private String remark;
        private List<ShareInstallmentItemVo> installments;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShareInstallmentItemVo {
        private Integer seq;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate periodStart;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate dueDate;
        private Integer days;
        private BigDecimal interestAmount;
        private BigDecimal principalAmount;
        private Integer status;
        private String statusDesc;
    }
}
