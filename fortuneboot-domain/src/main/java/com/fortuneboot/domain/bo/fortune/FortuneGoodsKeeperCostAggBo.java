package com.fortuneboot.domain.bo.fortune;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 归物关联有效流水实时聚合结果（按 book_id + goods_keeper_id 批量 GROUP BY 汇总）
 */
@Data
@NoArgsConstructor
public class FortuneGoodsKeeperCostAggBo {

    private Long goodsKeeperId;

    /**
     * 折算为账本默认币种后的关联净投入（Σ支出 - Σ收入）
     */
    private BigDecimal accumulatedCost;

    /**
     * 已确认有效关联流水总笔数
     */
    private Long linkedBillCount;

    /**
     * 已确认有效关联收入流水笔数（用于前端出售残值防双计提示）
     */
    private Long linkedIncomeCount;
}
