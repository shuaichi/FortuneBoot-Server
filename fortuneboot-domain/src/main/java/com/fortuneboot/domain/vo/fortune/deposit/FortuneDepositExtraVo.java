package com.fortuneboot.domain.vo.fortune.deposit;

import lombok.Builder;
import lombok.Data;

/**
 * @author fortuneboot
 */
@Data
@Builder
public class FortuneDepositExtraVo {
    private Long extraId;
    private Long billId;
}
