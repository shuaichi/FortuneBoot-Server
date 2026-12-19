package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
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
    /** 存单备注（编辑弹窗回显用，P1-2）。 */
    private String remark;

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
        /** 计划利息（建单时的计划值，不随账单修改变化）。 */
        private BigDecimal interestAmount;
        /** 派生利息流水金额（实际到账，未确认期为 null）。 */
        private BigDecimal actualAmount;
        private BigDecimal principalAmount;
        private Integer status;
        private String statusDesc;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime confirmDate;
        private Long interestBillId;
        private Long principalBillId;
        /** 派生流水到账账户名 / 交易时间 / 备注 / 附件名列表。 */
        private String accountName;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime tradeTime;
        private String remark;
        private List<String> fileNames;
        /** 派生流水完整账单对象（供前端账单编辑弹窗直接回显；未确认为 null）。 */
        private com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo bill;
    }

    @Data
    public static class ExtraVo {
        private Long extraId;
        /** 派生收入流水金额（实际到账）。 */
        private BigDecimal amount;
        private Long billId;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime receivedDate;
        private Long accountId;
        private String accountName;
        private String remark;
        /** 附件原文件名列表（来自 fortune_file）。 */
        private List<String> fileNames;
        /** 派生流水完整账单对象（供前端账单编辑弹窗直接回显）。 */
        private com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo bill;
    }
}
