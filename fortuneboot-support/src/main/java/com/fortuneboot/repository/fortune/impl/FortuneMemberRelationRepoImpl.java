package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneMemberRelationMapper;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.repository.fortune.FortuneMemberRelationRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 *
 * @author zhangchi118
 * @date 2026/3/19 09:31
 **/

@Service
@AllArgsConstructor
public class FortuneMemberRelationRepoImpl extends ServiceImpl<FortuneMemberRelationMapper, FortuneMemberRelationEntity> implements FortuneMemberRelationRepo {

    private final FortuneMemberRelationMapper fortuneMemberRelationMapper;

    @Override
    public List<FortuneMemberRelationEntity> getByBillId(Long billId) {
        LambdaQueryWrapper<FortuneMemberRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberRelationEntity.class);
        wrapper.eq(FortuneMemberRelationEntity::getBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public Map<Long, List<FortuneMemberRelationEntity>> getByBillIdList(List<Long> billIdList) {
        if (CollectionUtils.isEmpty(billIdList)) {
            return Map.of();
        }
        List<Long> cleanIds = billIdList.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Map.of();
        }
        List<FortuneMemberRelationEntity> all = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneMemberRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberRelationEntity.class);
            wrapper.in(FortuneMemberRelationEntity::getBillId, chunk);
            all.addAll(this.list(wrapper));
        }
        return all.stream().collect(Collectors.groupingBy(FortuneMemberRelationEntity::getBillId));
    }

    @Override
    public void removeByBillId(Long billId) {
        if (Objects.isNull(billId)) return;
        List<FortuneMemberRelationEntity> list = this.getByBillId(billId);
        if (CollectionUtils.isNotEmpty(list)) {
            List<Long> ids = list.stream().map(FortuneMemberRelationEntity::getMemberRelationId).toList();
            for (int start = 0; start < ids.size(); start += 500) {
                fortuneMemberRelationMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
            }
        }
    }

    @Override
    public void phyRemoveByBillId(Long billId) {
        if (Objects.isNull(billId)) return;
        List<FortuneMemberRelationEntity> list = this.getByBillId(billId);
        if (CollectionUtils.isNotEmpty(list)) {
            List<Long> ids = list.stream().map(FortuneMemberRelationEntity::getMemberRelationId).toList();
            for (int start = 0; start < ids.size(); start += 500) {
                fortuneMemberRelationMapper.phyDeleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
            }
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
            LambdaQueryWrapper<FortuneMemberRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberRelationEntity.class);
            wrapper.in(FortuneMemberRelationEntity::getBillId, chunk);
            this.remove(wrapper);
        }
    }

    @Override
    public Boolean existByMemberId(Long memberId) {
        LambdaQueryWrapper<FortuneMemberRelationEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneMemberRelationEntity.class);
        wrapper.eq(FortuneMemberRelationEntity::getMemberId, memberId);
        return this.exists(wrapper);
    }
}
