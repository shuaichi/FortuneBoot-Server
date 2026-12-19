package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.constant.DepositConstants;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositInstallmentMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @author fortuneboot
 */
@Service
@AllArgsConstructor
public class FortuneDepositInstallmentRepoImpl
        extends ServiceImpl<FortuneDepositInstallmentMapper, FortuneDepositInstallmentEntity>
        implements FortuneDepositInstallmentRepo {

    private final FortuneDepositInstallmentMapper fortuneDepositInstallmentMapper;

    @Override
    public List<FortuneDepositInstallmentEntity> listByDepositId(Long depositId) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        wrapper.eq(FortuneDepositInstallmentEntity::getDepositId, depositId)
                .orderByAsc(FortuneDepositInstallmentEntity::getSeq);
        return this.list(wrapper);
    }

    @Override
    public boolean updateStatusCas(Long installmentId, Integer expected, Integer target,
                                   Long interestBillId, Long principalBillId, LocalDateTime confirmDate) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        wrapper.eq(FortuneDepositInstallmentEntity::getInstallmentId, installmentId)
                .eq(FortuneDepositInstallmentEntity::getStatus, expected);
        FortuneDepositInstallmentEntity update = new FortuneDepositInstallmentEntity();
        update.setStatus(target);
        update.setConfirmDate(confirmDate);
        update.setInterestBillId(interestBillId);
        update.setPrincipalBillId(principalBillId);
        return this.update(update, wrapper);
    }

    @Override
    public int voidAllPendingByDepositId(Long depositId) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        wrapper.eq(FortuneDepositInstallmentEntity::getDepositId, depositId)
                .eq(FortuneDepositInstallmentEntity::getStatus, DepositInstallmentStatusEnum.PENDING.getValue());
        FortuneDepositInstallmentEntity update = new FortuneDepositInstallmentEntity();
        update.setStatus(DepositInstallmentStatusEnum.VOIDED.getValue());
        return fortuneDepositInstallmentMapper.update(update, wrapper);
    }

    @Override
    public List<FortuneDepositInstallmentEntity> listByBillId(Long billId) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        wrapper.eq(FortuneDepositInstallmentEntity::getInterestBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public List<FortuneDepositInstallmentEntity> listPrincipalByBillId(Long billId) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        wrapper.eq(FortuneDepositInstallmentEntity::getPrincipalBillId, billId);
        return this.list(wrapper);
    }

    @Override
    public List<FortuneDepositInstallmentEntity> listDueReminders(Long bookId, LocalDate today) {
        LambdaQueryWrapper<FortuneDepositInstallmentEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositInstallmentEntity.class);
        // E：提前 7 天开放确认，含带本金的末期/到期一次（不过滤 principalAmount）
        wrapper.eq(FortuneDepositInstallmentEntity::getBookId, bookId)
                .eq(FortuneDepositInstallmentEntity::getStatus, DepositInstallmentStatusEnum.PENDING.getValue())
                .le(FortuneDepositInstallmentEntity::getDueDate,
                        today.plusDays(DepositConstants.CONFIRM_WINDOW_DAYS))
                .orderByAsc(FortuneDepositInstallmentEntity::getDueDate);
        return this.list(wrapper);
    }
}
