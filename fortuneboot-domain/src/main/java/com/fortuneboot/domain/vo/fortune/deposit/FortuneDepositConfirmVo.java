package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

/**
 * 确认到账返回。
 *
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositConfirmVo {
    private Long interestBillId;
    private Long principalBillId;
    private Integer depositStatus;
}
