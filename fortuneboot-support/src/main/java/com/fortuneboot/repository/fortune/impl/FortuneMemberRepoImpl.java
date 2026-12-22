package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneMemberMapper;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 *
 * @author zhangchi118
 * @date 2026/3/19 09:30
 **/
@Service
@AllArgsConstructor
public class FortuneMemberRepoImpl extends ServiceImpl<FortuneMemberMapper, FortuneMemberEntity> implements FortuneMemberRepo {

    private final FortuneMemberMapper fortuneMemberMapper;

    @Override
    public FortuneMemberEntity getByBookIdAndName(Long bookId, String memberName) {
        LambdaQueryWrapper<FortuneMemberEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberEntity.class);
        wrapper.eq(FortuneMemberEntity::getBookId, bookId)
                .eq(FortuneMemberEntity::getMemberName, memberName);
        return this.getOne(wrapper);
    }

    @Override
    public List<FortuneMemberEntity> getEnableMemberList(Long bookId) {
        LambdaQueryWrapper<FortuneMemberEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberEntity.class);
        wrapper.eq(FortuneMemberEntity::getBookId, bookId)
                .eq(FortuneMemberEntity::getEnable, Boolean.TRUE)
                .eq(FortuneMemberEntity::getRecycleBin, Boolean.FALSE)
                .orderByAsc(FortuneMemberEntity::getSort);
        return this.list(wrapper);
    }

    @Override
    public List<FortuneMemberEntity> listByIds(java.util.Collection<? extends java.io.Serializable> idList) {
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
        List<FortuneMemberEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < ids.size(); start += 500) {
            result.addAll(super.listByIds(ids.subList(start, Math.min(start + 500, ids.size()))));
        }
        return result;
    }

    @Override
    public List<FortuneMemberEntity> getByIds(List<Long> memberIds) {
        if (CollectionUtils.isEmpty(memberIds)) {
            return List.of();
        }
        List<Long> cleanIds = memberIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return List.of();
        }
        List<FortuneMemberEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneMemberEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberEntity.class);
            wrapper.in(FortuneMemberEntity::getMemberId, chunk);
            result.addAll(this.list(wrapper));
        }
        return result;
    }

    @Override
    public void removeByBookId(Long bookId) {
        LambdaQueryWrapper<FortuneMemberEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberEntity.class);
        wrapper.eq(FortuneMemberEntity::getBookId, bookId);
        List<FortuneMemberEntity> list = this.list(wrapper);
        if (CollectionUtils.isNotEmpty(list)) {
            List<Long> ids = list.stream().map(FortuneMemberEntity::getMemberId).toList();
            for (int start = 0; start < ids.size(); start += 500) {
                fortuneMemberMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
            }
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
        List<FortuneMemberEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            LambdaQueryWrapper<FortuneMemberEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberEntity.class);
            wrapper.in(FortuneMemberEntity::getBookId, chunk);
            list.addAll(this.list(wrapper));
        }
        if (CollectionUtils.isNotEmpty(list)) {
            List<Long> ids = list.stream().map(FortuneMemberEntity::getMemberId).toList();
            for (int start = 0; start < ids.size(); start += 500) {
                fortuneMemberMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
            }
        }
    }
}