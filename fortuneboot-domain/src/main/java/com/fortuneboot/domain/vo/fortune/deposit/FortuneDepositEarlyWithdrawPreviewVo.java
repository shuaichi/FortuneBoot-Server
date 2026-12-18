package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 提前支取试算出参（§4）。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositEarlyWithdrawPreviewVo {
    private Long heldDays;
    private BigDecimal plannedTotalInterest;
    private BigDecimal demandInterest;
    /** 少拿。 */
    private BigDecimal lossInterest;
    /** 已收 C。 */
    private BigDecimal paidInterest;
    /** 勾选时 = max(0, C−I)。 */
    private BigDecimal recoverAmount;
    /** 实到手。 */
    private BigDecimal actualReceipt;
}
