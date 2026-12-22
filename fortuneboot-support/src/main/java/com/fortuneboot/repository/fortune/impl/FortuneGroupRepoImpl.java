package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneGroupMapper;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分组
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:12
 **/
@Service
public class FortuneGroupRepoImpl extends ServiceImpl<FortuneGroupMapper, FortuneGroupEntity> implements FortuneGroupRepo {

    @Override
    public List<FortuneGroupEntity> listByIds(java.util.Collection<? extends java.io.Serializable> idList) {
        if (CollectionUtils.isEmpty(idList)) {
            return List.of();
        }
        List<java.io.Serializable> ids = idList.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (ids.isEmpty()) {
            return List.of();
        }
        List<FortuneGroupEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < ids.size(); start += 500) {
            result.addAll(super.listByIds(ids.subList(start, Math.min(start + 500, ids.size()))));
        }
        return result;
    }

    @Override
    public List<FortuneGroupEntity> getEnableByGroupIds(List<Long> groupIds) {
        if (CollectionUtils.isEmpty(groupIds)) {
            return List.of();
        }
        List<Long> cleanIds = groupIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return List.of();
        }
        List<FortuneGroupEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneGroupEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneGroupEntity.class);
            lambdaQueryWrapper.eq(FortuneGroupEntity::getEnable, Boolean.TRUE)
                    .in(FortuneGroupEntity::getGroupId, chunk);
            result.addAll(this.list(lambdaQueryWrapper));
        }
        return result;
    }

    @Override
    public int lockGroup(Long groupId) {
        return baseMapper.lockGroup(groupId);
    }
}
