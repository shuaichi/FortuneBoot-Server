package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 存单详情 / 建单返回（§4）。
 *
 * @author fortuneboot
 */
@Data
public class FortuneDepositDetailVo {
    private Long depositId;
    private String depositName;
    private Integer status;
    private String statusDesc;
    private String currencyCode;
    private BigDecimal principal;
    private BigDecimal annualRate;
    private LocalDate startDate;
    private LocalDate maturityDate;
    private Integer termMonths;
    private Integer interestType;
    private Integer payFrequency;
    private Integer payDay;
    private BigDecimal totalInterest;
    private Integer installmentCount;
    private Long bankAccountId;
    private String bankAccountName;
    private Long depositAccountId;

    // 汇总（§2.5）
    /** 累计已收利息 = Σ已确认期次利息 + Σ额外利息 + Σ冲回（负）。 */
    private BigDecimal receivedInterest;
    private Integer remainingInstallmentCount;
    private LocalDate nextDueDate;
    private BigDecimal nextInterestAmount;
    private BigDecimal maturityPrincipal;
    private Long heldDays;
    private Long remainingDays;

    private List<InstallmentVo> installments;
    private List<ExtraVo> extras;

    @Data
    public static class InstallmentVo {
        private Long installmentId;
        private Integer seq;
        private LocalDate periodStart;
        private LocalDate dueDate;
        private Integer days;
        private BigDecimal interestAmount;
        private BigDecimal principalAmount;
        private Integer status;
        private String statusDesc;
        private LocalDateTime confirmDate;
    }

    @Data
    public static class ExtraVo {
        private Long extraId;
        private BigDecimal amount;
        private LocalDateTime receivedDate;
        private Long accountId;
        private String accountName;
        private String remark;
        /** 附件原文件名列表（来自 fortune_file）。 */
        private List<String> fileNames;
    }
}
