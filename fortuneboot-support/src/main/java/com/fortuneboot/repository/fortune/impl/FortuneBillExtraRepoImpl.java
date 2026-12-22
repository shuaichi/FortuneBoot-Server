package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneBillExtraMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 账单附加费用
 *
 * @author zhangchi118
 **/
@Service
@AllArgsConstructor
public class FortuneBillExtraRepoImpl extends ServiceImpl<FortuneBillExtraMapper, FortuneBillExtraEntity> implements FortuneBillExtraRepo {

    private final FortuneBillExtraMapper fortuneBillExtraMapper;

    @Override
    public List<FortuneBillExtraEntity> getByBillId(Long billId) {
        if (Objects.isNull(billId)) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<FortuneBillExtraEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillExtraEntity.class);
        wrapper.eq(FortuneBillExtraEntity::getBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public Map<Long, List<FortuneBillExtraEntity>> getByBillIdList(List<Long> billIdList) {
        if (CollectionUtils.isEmpty(billIdList)) {
            return Collections.emptyMap();
        }
        List<Long> cleanIds = billIdList.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<FortuneBillExtraEntity> all = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortuneBillExtraEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillExtraEntity.class);
            wrapper.in(FortuneBillExtraEntity::getBillId, chunk);
            all.addAll(this.list(wrapper));
        }
        return all.stream().collect(Collectors.groupingBy(FortuneBillExtraEntity::getBillId));
    }

    @Override
    public void phyRemoveByBillId(Long billId) {
        if (Objects.isNull(billId)) {
            return;
        }
        List<FortuneBillExtraEntity> list = this.getByBillId(billId);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortuneBillExtraEntity::getExtraId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortuneBillExtraMapper.phyDeleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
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
            LambdaQueryWrapper<FortuneBillExtraEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillExtraEntity.class);
            wrapper.in(FortuneBillExtraEntity::getBillId, chunk);
            this.remove(wrapper);
        }
    }
}