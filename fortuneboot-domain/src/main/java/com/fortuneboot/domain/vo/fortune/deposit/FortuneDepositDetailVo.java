package com.fortuneboot.domain.vo.fortune.deposit;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositDetailVo extends FortuneDepositListVo {
    private BigDecimal maturityPrincipal;
    private Long heldDays;
    private Long remainingDays;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate earlyWithdrawDate;
    private BigDecimal earlyWithdrawRate;
    private BigDecimal earlyInterest;
    private BigDecimal recoveredInterest;
    private List<InstallmentVo> installments;
    private List<ExtraVo> extras;

    @Data
    public static class InstallmentVo {
        private Long installmentId;
        private Integer seq;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate periodStart;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate dueDate;
        private Integer days;
        private BigDecimal interestAmount;
        private BigDecimal actualAmount;
        private BigDecimal principalAmount;
        private Integer status;
        private String statusDesc;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime confirmDate;
        private Long interestBillId;
        private Long principalBillId;
        private String accountName;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime tradeTime;
        private String remark;
        private List<String> fileNames;
        private Boolean canConfirmNow;
        private FortuneBillVo bill;
    }

    @Data
    public static class ExtraVo {
        private Long extraId;
        private BigDecimal amount;
        private Long billId;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime receivedDate;
        private Long accountId;
        private String accountName;
        private String remark;
        private List<String> fileNames;
        private FortuneBillVo bill;
    }
}
