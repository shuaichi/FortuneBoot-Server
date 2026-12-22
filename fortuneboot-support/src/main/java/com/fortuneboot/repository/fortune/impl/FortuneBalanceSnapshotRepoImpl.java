package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.dao.fortune.FortuneBalanceSnapshotMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.vo.fortune.include.FortuneLineVo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 账户余额快照Repository
 *
 * @author zhangchi118
 * @date 2026/8/4 20:10
 **/
@Service
@AllArgsConstructor
public class FortuneBalanceSnapshotRepoImpl
        extends ServiceImpl<FortuneBalanceSnapshotMapper, FortuneBalanceSnapshotEntity>
        implements FortuneBalanceSnapshotRepo {

    private final FortuneBalanceSnapshotMapper fortuneBalanceSnapshotMapper;

    @Override
    public void removeBySnapshotDate(LocalDate snapshotDate) {
        fortuneBalanceSnapshotMapper.deleteBySnapshotDate(snapshotDate);
    }

    @Override
    public void removeBySnapshotDateBetween(LocalDate startDate, LocalDate endDate) {
        fortuneBalanceSnapshotMapper.deleteBySnapshotDateBetween(startDate, endDate);
    }

    @Override
    public void removeByAccountIdsAndDateBetween(List<Long> accountIds, LocalDate startDate, LocalDate endDate) {
        List<Long> cleanIds = sanitizeIds(accountIds);
        if (cleanIds.isEmpty()) {
            return;
        }
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            fortuneBalanceSnapshotMapper.deleteByAccountIdsAndDateBetween(chunk, startDate, endDate);
        }
    }

    @Override
    public void removeByGroupIdsAndDateBetween(List<Long> groupIds, LocalDate startDate, LocalDate endDate) {
        List<Long> cleanIds = sanitizeIds(groupIds);
        if (cleanIds.isEmpty()) {
            return;
        }
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            fortuneBalanceSnapshotMapper.deleteByGroupIdsAndDateBetween(chunk, startDate, endDate);
        }
    }

    @Override
    public void removeByGroupIds(List<Long> groupIds) {
        List<Long> cleanIds = sanitizeIds(groupIds);
        if (cleanIds.isEmpty()) {
            return;
        }
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            fortuneBalanceSnapshotMapper.deleteByGroupIds(chunk);
        }
    }

    private List<Long> sanitizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
    }

    @Override
    public void removeAllSnapshots() {
        fortuneBalanceSnapshotMapper.deleteAllSnapshots();
    }

    @Override
    public void removeAllSnapshotsExceptGroups(List<Long> excludedGroupIds) {
        if (excludedGroupIds == null || excludedGroupIds.isEmpty()) {
            fortuneBalanceSnapshotMapper.deleteAllSnapshots();
            return;
        }
        List<Long> cleanIds = excludedGroupIds.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (cleanIds.isEmpty()) {
            fortuneBalanceSnapshotMapper.deleteAllSnapshots();
            return;
        }
        if (cleanIds.size() <= 500) {
            fortuneBalanceSnapshotMapper.deleteAllSnapshotsExceptGroups(cleanIds);
            return;
        }
        List<Long> existingGroupIds = fortuneBalanceSnapshotMapper.selectDistinctGroupIds();
        java.util.Set<Long> excludedSet = new java.util.HashSet<>(cleanIds);
        List<Long> toDelete = existingGroupIds.stream()
                .filter(java.util.Objects::nonNull)
                .filter(id -> !excludedSet.contains(id))
                .toList();
        for (int start = 0; start < toDelete.size(); start += 500) {
            List<Long> chunk = toDelete.subList(start, Math.min(start + 500, toDelete.size()));
            fortuneBalanceSnapshotMapper.deleteByGroupIds(chunk);
        }
    }

    @Override
    public List<FortuneLineVo> getNetAssetsTrend(Long groupId, Integer periodType) {
        return fortuneBalanceSnapshotMapper.getNetAssetsTrend(groupId, periodType);
    }

    @Override
    public List<FortuneLineVo> getAccountBalanceTrend(Long accountId, Integer periodType) {
        return fortuneBalanceSnapshotMapper.getAccountBalanceTrend(accountId, periodType);
    }
}
