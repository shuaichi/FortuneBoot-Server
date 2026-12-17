package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneRecurringBillRuleMapper;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author zhangchi118
 * @date 2025/6/30 20:48
 **/
@Service
@AllArgsConstructor
public class FortuneRecurringBillRuleRepoImpl extends ServiceImpl<FortuneRecurringBillRuleMapper, FortuneRecurringBillRuleEntity> implements FortuneRecurringBillRuleRepo {

    @Override
    public List<FortuneRecurringBillRuleEntity> getAllEnable() {
        LambdaQueryWrapper<FortuneRecurringBillRuleEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneRecurringBillRuleEntity.class);
        queryWrapper.eq(FortuneRecurringBillRuleEntity::getEnable, Boolean.TRUE);
        return this.list(queryWrapper);
    }

    @Override
    public boolean tryAcquireExecutionSlot(Long ruleId, java.time.LocalDateTime executionTime) {
        return baseMapper.tryAcquireExecutionSlot(ruleId, executionTime) == 1;
    }
}
