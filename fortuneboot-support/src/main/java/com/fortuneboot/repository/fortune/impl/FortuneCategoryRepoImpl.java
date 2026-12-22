package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneCategoryMapper;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 分类
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/4 23:27
 **/
@Service
@AllArgsConstructor
public class FortuneCategoryRepoImpl extends ServiceImpl<FortuneCategoryMapper, FortuneCategoryEntity> implements FortuneCategoryRepo {

    private final FortuneCategoryMapper fortuneCategoryMapper;

    @Override
    public List<FortuneCategoryEntity> listByIds(java.util.Collection<? extends java.io.Serializable> idList) {
        if (CollectionUtils.isEmpty(idList)) {
            return Collections.emptyList();
        }
        List<java.io.Serializable> ids = idList.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (ids.isEmpty()) {
            return List.of();
        }
        List<FortuneCategoryEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < ids.size(); start += 500) {
            result.addAll(super.listByIds(ids.subList(start, Math.min(start + 500, ids.size()))));
        }
        return result;
    }

    @Override
    public List<FortuneCategoryEntity> getByIds(List<Long> categoryIds) {
        if (CollectionUtils.isEmpty(categoryIds)) {
            return Collections.emptyList();
        }
        List<Long> cleanIds = categoryIds.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<FortuneCategoryEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneCategoryEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
            lambdaQueryWrapper.in(FortuneCategoryEntity::getCategoryId, chunk);
            result.addAll(this.list(lambdaQueryWrapper));
        }
        return result;
    }

    @Override
    public List<FortuneCategoryEntity> getEnableCategoryList(Long bookId,Integer billType) {
        LambdaQueryWrapper<FortuneCategoryEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
        lambdaQueryWrapper.eq(FortuneCategoryEntity::getBookId, bookId)
                .eq(FortuneCategoryEntity::getEnable, Boolean.TRUE)
                .eq(FortuneCategoryEntity::getRecycleBin,Boolean.FALSE)
                .eq(Objects.nonNull(billType),FortuneCategoryEntity::getCategoryType,billType)
                .orderByAsc(FortuneCategoryEntity::getSort);
        return this.list(lambdaQueryWrapper);
    }

    @Override
    public void removeByBookId(Long bookId) {
        LambdaQueryWrapper<FortuneCategoryEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
        queryWrapper.eq(FortuneCategoryEntity::getBookId,bookId);
        List<FortuneCategoryEntity> list = this.list(queryWrapper);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneCategoryEntity::getCategoryId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneCategoryMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public void removeByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<Long> cleanBookIds = bookIds.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanBookIds.isEmpty()) {
            return;
        }
        List<FortuneCategoryEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            LambdaQueryWrapper<FortuneCategoryEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
            queryWrapper.in(FortuneCategoryEntity::getBookId, chunk);
            list.addAll(this.list(queryWrapper));
        }
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneCategoryEntity::getCategoryId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneCategoryMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public List<FortuneCategoryEntity> getByParentId(Long parentId) {
        LambdaQueryWrapper<FortuneCategoryEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
        queryWrapper.eq(FortuneCategoryEntity::getParentId,parentId);
        return this.list(queryWrapper);
    }

    @Override
    public Map<Long, List<FortuneCategoryEntity>> getByParentIds(List<Long> parentIds) {
        if (CollectionUtils.isEmpty(parentIds)) {
            return Map.of();
        }
        List<Long> cleanIds = parentIds.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Map.of();
        }
        List<FortuneCategoryEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneCategoryEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneCategoryEntity.class);
            queryWrapper.in(FortuneCategoryEntity::getParentId, chunk);
            list.addAll(this.list(queryWrapper));
        }
        return list.stream().collect(Collectors.groupingBy(FortuneCategoryEntity::getParentId));
    }
}
