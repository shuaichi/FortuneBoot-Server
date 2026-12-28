package com.fortuneboot.repository.fortune;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.bo.fortune.FortuneGoodsKeeperCostAggBo;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;

import java.util.Collection;
import java.util.Map;

/**
 * 归物
 *
 * @author zhangchi118
 * @date 2025/5/6 10:57
 **/
public interface FortuneGoodsKeeperRepo extends IService<FortuneGoodsKeeperEntity> {

    /**
     * 查询归物的统计
     */
    FortuneGoodsKeeperStatisticsVo getGoodsKeeperStatistics(Long bookId);

    /**
     * 按归物主键批量聚合已确认有效普通收支流水的折算净投入
     */
    Map<Long, FortuneGoodsKeeperCostAggBo> aggregateCostMapByKeeperIds(Long bookId, Collection<Long> keeperIds);

    int incrementUsageAtomic(Long bookId, Long goodsKeeperId);
}
