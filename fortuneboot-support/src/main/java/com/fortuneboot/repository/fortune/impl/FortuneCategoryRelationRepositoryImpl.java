package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneCategoryRelationMapper;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryRelationEntity;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 分类账单关系
 *
 * @author zhangchi118
 * @date 2025/1/29 23:31
 **/
@Service
@AllArgsConstructor
public class FortuneCategoryRelationRepositoryImpl extends ServiceImpl<FortuneCategoryRelationMapper, FortuneCategoryRelationEntity> implements FortuneCategoryRelationRepo {

    private final FortuneCategoryRelationMapper fortuneCategoryRelationMapper;

    @Override
    public List<FortuneCategoryRelationEntity> getByBillId(Long billId) {
        LambdaQueryWrapper<FortuneCategoryRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryRelationEntity.class);
        wrapper.eq(FortuneCategoryRelationEntity::getBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public Map<Long, List<FortuneCategoryRelationEntity>> getByBillIdList(List<Long> billIdList) {
        if (CollectionUtils.isEmpty(billIdList)) {
            return Map.of();
        }
        List<Long> cleanIds = billIdList.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Map.of();
        }
        List<FortuneCategoryRelationEntity> all = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneCategoryRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryRelationEntity.class);
            wrapper.in(FortuneCategoryRelationEntity::getBillId, chunk);
            all.addAll(this.list(wrapper));
        }
        return all.stream().collect(Collectors.groupingBy(FortuneCategoryRelationEntity::getBillId));
    }

    @Override
    public void removeByBillIds(List<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) {
            return;
        }
        List<Long> cleanIds = billIds.stream().filter(Objects::nonNull).distinct().toList();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneCategoryRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryRelationEntity.class);
            wrapper.in(FortuneCategoryRelationEntity::getBillId, chunk);
            this.remove(wrapper);
        }
    }

    @Override
    public void removeByBillId(Long billId) {
        if (Objects.isNull(billId)){
            return;
        }
        List<FortuneCategoryRelationEntity> relationList = this.getByBillId(billId);
        if (CollectionUtils.isEmpty(relationList)){
            return;
        }
        List<Long> list = relationList.stream().map(FortuneCategoryRelationEntity::getCategoryRelationId).toList();
        for (int start = 0; start < list.size(); start += 500) {
            fortuneCategoryRelationMapper.deleteByIds(list.subList(start, Math.min(start + 500, list.size())));
        }
    }

    @Override
    public void phyRemoveByBillId(Long billId) {
        if (Objects.isNull(billId)){
            return;
        }
        List<FortuneCategoryRelationEntity> relationList = this.getByBillId(billId);
        if (CollectionUtils.isEmpty(relationList)){
            return;
        }
        List<Long> list = relationList.stream().map(FortuneCategoryRelationEntity::getCategoryRelationId).toList();
        for (int start = 0; start < list.size(); start += 500) {
            fortuneCategoryRelationMapper.phyDeleteByIds(list.subList(start, Math.min(start + 500, list.size())));
        }
    }

    @Override
    public Boolean existByCategoryId(Long categoryId) {
        LambdaQueryWrapper<FortuneCategoryRelationEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryRelationEntity.class);
        queryWrapper.eq(FortuneCategoryRelationEntity::getCategoryId,categoryId);
        return this.exists(queryWrapper);
    }
}
