package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@Service
public class FortuneDepositRepoImpl extends ServiceImpl<FortuneDepositMapper, FortuneDepositEntity>
        implements FortuneDepositRepo {

    @Override
    public FortuneDepositEntity getByBookAndDepositId(Long bookId, Long depositId) {
        if (bookId == null || depositId == null) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<FortuneDepositEntity>()
                .eq(FortuneDepositEntity::getBookId, bookId)
                .eq(FortuneDepositEntity::getDepositId, depositId));
    }

    @Override
    public FortuneDepositEntity getByBookAndRequestIdIncludeDeleted(Long bookId, String requestId) {
        if (bookId == null || StringUtils.isBlank(requestId)) {
            return null;
        }
        return baseMapper.selectByBookAndRequestIdIncludeDeleted(bookId, requestId.trim());
    }

    @Override
    public List<FortuneDepositEntity> listByBookId(Long bookId) {
        if (bookId == null) {
            return Collections.emptyList();
        }
        return this.list(new LambdaQueryWrapper<FortuneDepositEntity>()
                .eq(FortuneDepositEntity::getBookId, bookId)
                .orderByAsc(FortuneDepositEntity::getStatus)
                .orderByAsc(FortuneDepositEntity::getMaturityDate)
                .orderByDesc(FortuneDepositEntity::getDepositId));
    }

    @Override
    public List<FortuneDepositEntity> listActiveByBookId(Long bookId) {
        if (bookId == null) {
            return Collections.emptyList();
        }
        return this.list(new LambdaQueryWrapper<FortuneDepositEntity>()
                .eq(FortuneDepositEntity::getBookId, bookId)
                .eq(FortuneDepositEntity::getStatus, DepositStatusEnum.ACTIVE.getValue())
                .orderByAsc(FortuneDepositEntity::getMaturityDate)
                .orderByAsc(FortuneDepositEntity::getDepositId));
    }

    @Override
    public boolean existAnyByBookIdIncludeDeleted(Long bookId) {
        return bookId != null && baseMapper.countAnyByBookIdIncludeDeleted(bookId) > 0;
    }

    @Override
    public boolean existAnyByBookIdsIncludeDeleted(Collection<Long> bookIds) {
        return CollectionUtils.isNotEmpty(bookIds) && baseMapper.countAnyByBookIdsIncludeDeleted(bookIds) > 0;
    }

    @Override
    public boolean existAccountReferenceIncludeDeleted(Long groupId, Long accountId) {
        return groupId != null && accountId != null
                && baseMapper.countAccountReferencesIncludeDeleted(groupId, accountId) > 0;
    }

    @Override
    public boolean casUpdateStatus(Long bookId, Long depositId, Integer expectedStatus, Integer targetStatus) {
        return baseMapper.casUpdateStatus(bookId, depositId, expectedStatus, targetStatus) == 1;
    }

    @Override
    public boolean casMarkEarlyWithdrawn(Long bookId, Long depositId, Integer expectedStatus, Integer targetStatus,
                                         LocalDate withdrawDate, BigDecimal demandRate,
                                         BigDecimal earlyInterest, BigDecimal recoveredInterest,
                                         Long principalBillId, Long interestBillId) {
        return baseMapper.casMarkEarlyWithdrawn(bookId, depositId, expectedStatus, targetStatus,
                withdrawDate, demandRate, earlyInterest, recoveredInterest, principalBillId, interestBillId) == 1;
    }
}
