package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneFileMapper;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 账单文件
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:03
 **/
@Service
@AllArgsConstructor
public class FortuneFileRepoImpl extends ServiceImpl<FortuneFileMapper, FortuneFileEntity> implements FortuneFileRepo {


    private final FortuneFileMapper fortuneFileMapper;

    @Override
    public List<FortuneFileEntity> getByBillId(Long billId) {
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.eq(FortuneFileEntity::getBillId, billId);
        return this.list(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeByBillId(Long billId) {
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.eq(FortuneFileEntity::getBillId, billId);
        this.remove(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void phyRemoveByBillId(Long billId) {
        fortuneFileMapper.phyDeleteByBillId(billId);
    }

    @Override
    public Set<Long> findBillIdsWithFiles(Collection<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) {
            return Collections.emptySet();
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        // 仅选择 bill_id 字段，且使用逻辑删除自动过滤有效数据
        queryWrapper.select(FortuneFileEntity::getBillId)
            .in(FortuneFileEntity::getBillId, billIds);
        List<FortuneFileEntity> list = this.list(queryWrapper);
        return list.stream()
            .map(FortuneFileEntity::getBillId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    }

    @Override
    public java.util.Map<Long, List<FortuneFileEntity>> getByBillIdList(Collection<Long> billIds) {
        if (CollectionUtils.isEmpty(billIds)) {
            return Collections.emptyMap();
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.in(FortuneFileEntity::getBillId, billIds);
        return this.list(queryWrapper).stream()
            .filter(f -> f.getBillId() != null)
            .collect(Collectors.groupingBy(FortuneFileEntity::getBillId));
    }

    @Override
    public List<FortuneFileEntity> getByGoodsKeeperId(Long goodsKeeperId) {
        if (Objects.isNull(goodsKeeperId)) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.eq(FortuneFileEntity::getGoodsKeeperId, goodsKeeperId);
        return this.list(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeByGoodsKeeperId(Long goodsKeeperId) {
        if (Objects.isNull(goodsKeeperId)) {
            return;
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.eq(FortuneFileEntity::getGoodsKeeperId, goodsKeeperId);
        this.remove(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeByGoodsKeeperIds(Collection<Long> goodsKeeperIds) {
        if (CollectionUtils.isEmpty(goodsKeeperIds)) {
            return;
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.in(FortuneFileEntity::getGoodsKeeperId, goodsKeeperIds);
        this.remove(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void phyRemoveByGoodsKeeperId(Long goodsKeeperId) {
        if (Objects.isNull(goodsKeeperId)) {
            return;
        }
        fortuneFileMapper.phyDeleteByGoodsKeeperId(goodsKeeperId);
    }

    @Override
    public Set<Long> findGoodsKeeperIdsWithFiles(Collection<Long> goodsKeeperIds) {
        if (CollectionUtils.isEmpty(goodsKeeperIds)) {
            return Collections.emptySet();
        }
        LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
        queryWrapper.select(FortuneFileEntity::getGoodsKeeperId)
                .in(FortuneFileEntity::getGoodsKeeperId, goodsKeeperIds);
        List<FortuneFileEntity> list = this.list(queryWrapper);
        return list.stream()
                .map(FortuneFileEntity::getGoodsKeeperId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

}
