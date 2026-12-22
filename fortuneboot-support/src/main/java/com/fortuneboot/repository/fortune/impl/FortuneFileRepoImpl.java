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
        List<Long> idList = billIds.stream().filter(Objects::nonNull).distinct().toList();
        if (idList.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> result = new java.util.HashSet<>();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
            // 仅选择 bill_id 字段，且使用逻辑删除自动过滤有效数据
            queryWrapper.select(FortuneFileEntity::getBillId)
                    .in(FortuneFileEntity::getBillId, chunk);
            this.list(queryWrapper).stream()
                    .map(FortuneFileEntity::getBillId)
                    .filter(Objects::nonNull)
                    .forEach(result::add);
        }
        return result;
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
        List<Long> idList = goodsKeeperIds.stream().filter(Objects::nonNull).distinct().toList();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
            queryWrapper.in(FortuneFileEntity::getGoodsKeeperId, chunk);
            this.remove(queryWrapper);
        }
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
        List<Long> idList = goodsKeeperIds.stream().filter(Objects::nonNull).distinct().toList();
        if (idList.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> result = new java.util.HashSet<>();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            LambdaQueryWrapper<FortuneFileEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneFileEntity.class);
            queryWrapper.select(FortuneFileEntity::getGoodsKeeperId)
                    .in(FortuneFileEntity::getGoodsKeeperId, chunk);
            this.list(queryWrapper).stream()
                    .map(FortuneFileEntity::getGoodsKeeperId)
                    .filter(Objects::nonNull)
                    .forEach(result::add);
        }
        return result;
    }

}
