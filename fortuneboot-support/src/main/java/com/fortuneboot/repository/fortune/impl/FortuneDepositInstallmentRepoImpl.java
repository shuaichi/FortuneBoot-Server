package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositInstallmentMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@Service
public class FortuneDepositInstallmentRepoImpl
        extends ServiceImpl<FortuneDepositInstallmentMapper, FortuneDepositInstallmentEntity>
        implements FortuneDepositInstallmentRepo {

    @Override
    public List<FortuneDepositInstallmentEntity> listByDepositId(Long depositId) {
        if (depositId == null) {
            return Collections.emptyList();
        }
        return this.list(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                .eq(FortuneDepositInstallmentEntity::getDepositId, depositId)
                .orderByAsc(FortuneDepositInstallmentEntity::getSeq));
    }

    @Override
    public List<FortuneDepositInstallmentEntity> listByDepositIds(Collection<Long> depositIds) {
        if (CollectionUtils.isEmpty(depositIds)) {
            return Collections.emptyList();
        }
        List<Long> idList = depositIds.stream().distinct().toList();
        List<FortuneDepositInstallmentEntity> all = new ArrayList<>();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            all.addAll(this.list(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                    .in(FortuneDepositInstallmentEntity::getDepositId, chunk)
                    .orderByAsc(FortuneDepositInstallmentEntity::getDepositId)
                    .orderByAsc(FortuneDepositInstallmentEntity::getSeq)));
        }
        return all;
    }

    @Override
    public List<FortuneDepositInstallmentEntity> listPendingWithinWindow(Long bookId, LocalDate latestDueDate) {
        if (bookId == null || latestDueDate == null) {
            return Collections.emptyList();
        }
        return this.list(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                .eq(FortuneDepositInstallmentEntity::getBookId, bookId)
                .eq(FortuneDepositInstallmentEntity::getStatus, DepositInstallmentStatusEnum.PENDING.getValue())
                .le(FortuneDepositInstallmentEntity::getDueDate, latestDueDate)
                .orderByAsc(FortuneDepositInstallmentEntity::getDueDate)
                .orderByAsc(FortuneDepositInstallmentEntity::getSeq));
    }

    @Override
    public FortuneDepositInstallmentEntity getByBillId(Long bookId, Long billId) {
        if (bookId == null || billId == null) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                .eq(FortuneDepositInstallmentEntity::getBookId, bookId)
                .and(w -> w.eq(FortuneDepositInstallmentEntity::getInterestBillId, billId)
                        .or()
                        .eq(FortuneDepositInstallmentEntity::getPrincipalBillId, billId)));
    }

    @Override
    public boolean casConfirm(Long bookId, Long depositId, Long installmentId,
                              LocalDateTime confirmDate, Long interestBillId, Long principalBillId) {
        return baseMapper.casConfirmInstallment(
                bookId, depositId, installmentId,
                DepositInstallmentStatusEnum.PENDING.getValue(),
                DepositInstallmentStatusEnum.CONFIRMED.getValue(),
                confirmDate, interestBillId, principalBillId) == 1;
    }

    @Override
    public boolean casResetToPending(Long bookId, Long depositId, Long installmentId) {
        return baseMapper.casResetInstallmentToPending(
                bookId, depositId, installmentId,
                DepositInstallmentStatusEnum.CONFIRMED.getValue(),
                DepositInstallmentStatusEnum.PENDING.getValue()) == 1;
    }

    @Override
    public int voidPendingByDepositId(Long bookId, Long depositId) {
        boolean updated = this.update(null, new LambdaUpdateWrapper<FortuneDepositInstallmentEntity>()
                .eq(FortuneDepositInstallmentEntity::getBookId, bookId)
                .eq(FortuneDepositInstallmentEntity::getDepositId, depositId)
                .eq(FortuneDepositInstallmentEntity::getStatus, DepositInstallmentStatusEnum.PENDING.getValue())
                .set(FortuneDepositInstallmentEntity::getStatus, DepositInstallmentStatusEnum.VOIDED.getValue()));
        return updated ? 1 : 0;
    }

    @Override
    public void phyRemoveByDepositId(Long depositId) {
        if (depositId != null) {
            baseMapper.phyDeleteByDepositId(depositId);
        }
    }
}
