package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.dao.fortune.FortuneGoodsKeeperMapper;
import com.fortuneboot.domain.bo.fortune.FortuneGoodsKeeperCostAggBo;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 归物
 *
 * @author zhangchi118
 * @date 2025/5/6 10:58
 **/
@Service
@AllArgsConstructor
public class FortuneGoodsKeeperRepoImpl extends ServiceImpl<FortuneGoodsKeeperMapper, FortuneGoodsKeeperEntity> implements FortuneGoodsKeeperRepo {

    private static final int IN_CHUNK_SIZE = 500;

    private final FortuneGoodsKeeperMapper fortuneGoodsKeeperMapper;

    @Override
    public FortuneGoodsKeeperStatisticsVo getGoodsKeeperStatistics(Long bookId) {
        return fortuneGoodsKeeperMapper.getGoodsKeeperStatistics(bookId);
    }

    @Override
    public Map<Long, FortuneGoodsKeeperCostAggBo> aggregateCostMapByKeeperIds(Long bookId, Collection<Long> keeperIds) {
        if (bookId == null || CollectionUtils.isEmpty(keeperIds)) {
            return Collections.emptyMap();
        }
        List<Long> distinctIds = keeperIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, FortuneGoodsKeeperCostAggBo> result = new LinkedHashMap<>();
        for (int start = 0; start < distinctIds.size(); start += IN_CHUNK_SIZE) {
            List<Long> chunk = new ArrayList<>(distinctIds.subList(start, Math.min(start + IN_CHUNK_SIZE, distinctIds.size())));
            List<FortuneGoodsKeeperCostAggBo> rows = fortuneGoodsKeeperMapper.aggregateCostByKeeperIds(bookId, chunk);
            if (CollectionUtils.isNotEmpty(rows)) {
                for (FortuneGoodsKeeperCostAggBo row : rows) {
                    if (row != null && row.getGoodsKeeperId() != null) {
                        result.put(row.getGoodsKeeperId(), row);
                    }
                }
            }
        }
        return result;
    }

    @Override
    public int incrementUsageAtomic(Long bookId, Long goodsKeeperId) {
        return fortuneGoodsKeeperMapper.incrementUsageAtomic(bookId, goodsKeeperId);
    }
}
