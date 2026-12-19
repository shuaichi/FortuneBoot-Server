package com.fortuneboot.domain.vo.fortune;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 归物按次使用快捷 +1 轻量响应 VO
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FortuneGoodsKeeperUsageIncrementVo {

    private Long goodsKeeperId;

    private Long usageNum;

    private BigDecimal dailyAverageCost;
}
