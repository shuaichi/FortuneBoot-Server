package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.bo.fortune.FortuneGoodsKeeperCostAggBo;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

/**
 * 归物
 *
 * @author zhangchi118
 * @date 2025/5/6 10:53
 **/
public interface FortuneGoodsKeeperMapper extends BaseMapper<FortuneGoodsKeeperEntity> {

    /**
     * 归物统计 - 使用 XML 中的 databaseId 分发（已并入实时关联净投入 accumulatedCost）
     */
    FortuneGoodsKeeperStatisticsVo getGoodsKeeperStatistics(Long bookId);

    /**
     * 按 (bookId, goodsKeeperIds) 批量聚合已确认有效普通收支流水的折算净投入与收入回血笔数
     */
    List<FortuneGoodsKeeperCostAggBo> aggregateCostByKeeperIds(@Param("bookId") Long bookId,
                                                               @Param("keeperIds") Collection<Long> keeperIds);

    /**
     * 原子递增在役且按次计费归物的使用次数（MySQL + SQLite 双库兼容，零触碰附件表）
     */
    @Update("""
            UPDATE fortune_goods_keeper
            SET usage_num = COALESCE(usage_num, 0) + 1
            WHERE goods_keeper_id = #{goodsKeeperId}
              AND book_id = #{bookId}
              AND deleted = 0
              AND use_by_times = 1
              AND status = 1
            """)
    int incrementUsageAtomic(@Param("bookId") Long bookId, @Param("goodsKeeperId") Long goodsKeeperId);
}