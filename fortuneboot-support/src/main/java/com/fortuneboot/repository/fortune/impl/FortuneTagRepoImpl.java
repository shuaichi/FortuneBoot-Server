package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneTagMapper;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 交易标签
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:31
 **/
@Service
@AllArgsConstructor
public class FortuneTagRepoImpl extends ServiceImpl<FortuneTagMapper, FortuneTagEntity> implements FortuneTagRepo {

    private final FortuneTagMapper fortuneTagMapper;

    @Override
    public FortuneTagEntity getByBookIdAndName(Long bookId, String tagName) {
        LambdaQueryWrapper<FortuneTagEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
        lambdaQueryWrapper.eq(FortuneTagEntity::getBookId, bookId)
                .eq(FortuneTagEntity::getTagName, tagName);
        return this.getOne(lambdaQueryWrapper);
    }

    @Override
    public List<FortuneTagEntity> getEnableTagList(Long bookId, Integer billType) {
        boolean requireExpense = false;
        boolean requireIncome = false;
        boolean requireTransfer = false;
        if (billType != null) {
            BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
            if (billTypeEnum == null) {
                return Collections.emptyList();
            }
            switch (billTypeEnum) {
                case EXPENSE, LOSS, ADVANCE, LOAN_OUT, LOAN_REPAY -> requireExpense = true;
                case INCOME, PROFIT, REIMBURSE, LOAN_RECOVER, LOAN_IN -> requireIncome = true;
                case TRANSFER -> requireTransfer = true;
                default -> {
                    return Collections.emptyList();
                }
            }
        }
        LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
        queryWrapper.eq(FortuneTagEntity::getBookId, bookId)
                .eq(requireExpense, FortuneTagEntity::getCanExpense, Boolean.TRUE)
                .eq(requireIncome, FortuneTagEntity::getCanIncome, Boolean.TRUE)
                .eq(requireTransfer, FortuneTagEntity::getCanTransfer, Boolean.TRUE)
                .eq(FortuneTagEntity::getEnable, Boolean.TRUE)
                .eq(FortuneTagEntity::getRecycleBin, Boolean.FALSE)
                .orderByAsc(FortuneTagEntity::getSort);
        return this.list(queryWrapper);
    }

    @Override
    public List<FortuneTagEntity> listByIds(java.util.Collection<? extends java.io.Serializable> idList) {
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
        List<FortuneTagEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < ids.size(); start += 500) {
            result.addAll(super.listByIds(ids.subList(start, Math.min(start + 500, ids.size()))));
        }
        return result;
    }

    @Override
    public List<FortuneTagEntity> getByIds(List<Long> tagIds) {
        if (CollectionUtils.isEmpty(tagIds)) {
            return List.of();
        }
        List<Long> cleanIds = tagIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return List.of();
        }
        List<FortuneTagEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneTagEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
            lambdaQueryWrapper.in(FortuneTagEntity::getTagId, chunk);
            result.addAll(this.list(lambdaQueryWrapper));
        }
        return result;
    }

    @Override
    public void removeByBookId(Long bookId) {
        LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
        queryWrapper.eq(FortuneTagEntity::getBookId,bookId);
        List<FortuneTagEntity> list = this.list(queryWrapper);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneTagEntity::getTagId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneTagMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public void removeByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<Long> cleanBookIds = bookIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanBookIds.isEmpty()) {
            return;
        }
        List<FortuneTagEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
            queryWrapper.in(FortuneTagEntity::getBookId, chunk);
            list.addAll(this.list(queryWrapper));
        }
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneTagEntity::getTagId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneTagMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }

    @Override
    public List<FortuneTagEntity> getByParentId(Long parentId) {
        LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
        queryWrapper.eq(FortuneTagEntity::getParentId,parentId);
        return this.list(queryWrapper);
    }

    @Override
    public Boolean existsByTagId(Long tagId) {
        LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
        queryWrapper.eq(FortuneTagEntity::getTagId,tagId);
        return this.exists(queryWrapper);
    }

    @Override
    public Map<Long, List<FortuneTagEntity>> getByParentIds(List<Long> parentIds) {
        if (CollectionUtils.isEmpty(parentIds)) {
            return Map.of();
        }
        List<Long> cleanIds = parentIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Map.of();
        }
        List<FortuneTagEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneTagEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneTagEntity.class);
            queryWrapper.in(FortuneTagEntity::getParentId, chunk);
            list.addAll(this.list(queryWrapper));
        }
        return list.stream().collect(Collectors.groupingBy(FortuneTagEntity::getParentId));
    }
}
