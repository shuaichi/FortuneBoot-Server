package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneTagRelationMapper;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 交易标签和账单的关系表
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:37
 **/
@Service
@AllArgsConstructor
public class FortuneTagRelationRepositionImpl extends ServiceImpl<FortuneTagRelationMapper, FortuneTagRelationEntity> implements FortuneTagRelationRepo {

    private final FortuneTagRelationMapper fortuneTagRelationMapper;

    @Override
    public List<FortuneTagRelationEntity> getByBillId(Long billId) {
        LambdaQueryWrapper<FortuneTagRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagRelationEntity.class);
        wrapper.eq(FortuneTagRelationEntity::getBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public Map<Long, List<FortuneTagRelationEntity>> getByBillIdList(List<Long> billIdList) {
        if (CollectionUtils.isEmpty(billIdList)) {
            return Map.of();
        }
        List<Long> cleanIds = billIdList.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Map.of();
        }
        List<FortuneTagRelationEntity> all = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneTagRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagRelationEntity.class);
            wrapper.in(FortuneTagRelationEntity::getBillId, chunk);
            all.addAll(this.list(wrapper));
        }
        return all.stream().collect(Collectors.groupingBy(FortuneTagRelationEntity::getBillId));
    }

    @Override
    public void removeByBillId(Long billId) {
        if (Objects.isNull(billId)) {
            return;
        }
        List<FortuneTagRelationEntity> list = this.getByBillId(billId);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneTagRelationEntity::getTagRelationId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneTagRelationMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public void phyRemoveByBillId(Long billId) {
        if (Objects.isNull(billId)) {
            return;
        }
        List<FortuneTagRelationEntity> list = this.getByBillId(billId);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneTagRelationEntity::getTagRelationId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneTagRelationMapper.phyDeleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public void removeByBillIds(List<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) {
            return;
        }
        List<Long> cleanIds = billIds.stream().filter(Objects::nonNull).distinct().toList();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneTagRelationEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagRelationEntity.class);
            queryWrapper.in(FortuneTagRelationEntity::getBillId, chunk);
            this.remove(queryWrapper);
        }
    }

    @Override
    public Boolean existByTagId(Long tagId) {
        LambdaQueryWrapper<FortuneTagRelationEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagRelationEntity.class);
        queryWrapper.eq(FortuneTagRelationEntity::getTagId, tagId);
        return this.exists(queryWrapper);
    }
}
