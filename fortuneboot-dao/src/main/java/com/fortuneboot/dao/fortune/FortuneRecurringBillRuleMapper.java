package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 周期记账规则
 *
 * @author zhangchi118
 * @date 2025/6/30 20:39
 **/
public interface FortuneRecurringBillRuleMapper extends BaseMapper<FortuneRecurringBillRuleEntity> {

    /**
     * 条件原子递增执行次数并按 executionTime 去重占槽，防止并发重复入账或突破 max_executions
     */
    @Update("""
            UPDATE fortune_recurring_bill_rule
            SET executed_count = COALESCE(executed_count, 0) + 1,
                last_executed_time = #{executionTime}
            WHERE rule_id = #{ruleId}
              AND deleted = 0
              AND enable = 1
              AND (max_executions IS NULL OR max_executions <= 0 OR COALESCE(executed_count, 0) < max_executions)
              AND (last_executed_time IS NULL OR last_executed_time < #{executionTime})
            """)
    int tryAcquireExecutionSlot(@Param("ruleId") Long ruleId, @Param("executionTime") java.time.LocalDateTime executionTime);
}
