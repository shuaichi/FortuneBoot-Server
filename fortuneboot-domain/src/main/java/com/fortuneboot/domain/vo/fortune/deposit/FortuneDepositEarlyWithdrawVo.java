package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositEarlyWithdrawVo {
    private List<Long> billIds;
    private Integer depositStatus;
}
