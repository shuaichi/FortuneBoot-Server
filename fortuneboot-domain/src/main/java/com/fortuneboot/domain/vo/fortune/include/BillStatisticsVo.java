package com.fortuneboot.domain.vo.fortune.include;

import lombok.Data;

import java.math.BigDecimal;

/**
 * @author zhangchi118
 * @date 2025/2/22 20:59
 **/
@Data
public class BillStatisticsVo {

    /**
     * 收入
     */
    private BigDecimal income;

    /**
     * 支出
     */
    private BigDecimal expense;

    /**
     * 结余
     */
    private BigDecimal surplus;

    /**
     * 当前账本因缺失汇率被隔离（未计入本位币统计）的有效流水笔数（M0-S5）
     */
    private Integer fxQuarantinedCount;

    /**
     * 当前账本本位币统计是否因存在缺汇率隔离流水而未完整折算（M0-S5）
     */
    private Boolean conversionIncomplete;
}
