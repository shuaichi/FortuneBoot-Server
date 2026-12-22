package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortunePayeeMapper;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 交易对象
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:21
 **/
@Service
@AllArgsConstructor
public class FortunePayeeRepoImpl extends ServiceImpl<FortunePayeeMapper, FortunePayeeEntity> implements FortunePayeeRepo {

    private final FortunePayeeMapper fortunePayeeMapper;

    @Override
    public FortunePayeeEntity getByBookIdAndName(Long bookId, String payeeName) {
        LambdaQueryWrapper<FortunePayeeEntity> lambdaQueryWrapper = WrapperUtil.getLambdaQueryWrapper(FortunePayeeEntity.class);
        lambdaQueryWrapper.eq(FortunePayeeEntity::getBookId, bookId)
                .eq(FortunePayeeEntity::getPayeeName, payeeName);
        return this.getOne(lambdaQueryWrapper);
    }

    @Override
    public List<FortunePayeeEntity> getEnablePayeeList(Long bookId, Integer billType) {
        boolean requireExpense = false;
        boolean requireIncome = false;
        if (billType != null) {
            BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
            if (billTypeEnum == null) {
                return Collections.emptyList();
            }
            switch (billTypeEnum) {
                case EXPENSE, LOSS, ADVANCE, LOAN_OUT, LOAN_REPAY -> requireExpense = true;
                case INCOME, PROFIT, REIMBURSE, LOAN_RECOVER, LOAN_IN -> requireIncome = true;
                default -> {
                    return Collections.emptyList();
                }
            }
        }
        LambdaQueryWrapper<FortunePayeeEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortunePayeeEntity.class);
        queryWrapper.eq(FortunePayeeEntity::getBookId, bookId)
                .eq(requireExpense, FortunePayeeEntity::getCanExpense, Boolean.TRUE)
                .eq(requireIncome, FortunePayeeEntity::getCanIncome, Boolean.TRUE)
                .eq(FortunePayeeEntity::getEnable, Boolean.TRUE)
                .eq(FortunePayeeEntity::getRecycleBin, Boolean.FALSE)
                .orderByAsc(FortunePayeeEntity::getSort);
        return this.list(queryWrapper);
    }

    @Override
    public List<FortunePayeeEntity> getByIdList(List<Long> payeeIdList) {
        if (CollectionUtils.isEmpty(payeeIdList)) {
            return List.of();
        }
        List<Long> cleanIds = payeeIdList.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) {
            return List.of();
        }
        List<FortunePayeeEntity> result = new java.util.ArrayList<>();
        for (int start = 0; start < cleanIds.size(); start += 500) {
            List<Long> chunk = cleanIds.subList(start, Math.min(start + 500, cleanIds.size()));
            LambdaQueryWrapper<FortunePayeeEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortunePayeeEntity.class);
            queryWrapper.in(FortunePayeeEntity::getPayeeId, chunk);
            result.addAll(this.list(queryWrapper));
        }
        return result;
    }

    @Override
    public void removeByBookId(Long bookId) {
        LambdaQueryWrapper<FortunePayeeEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortunePayeeEntity.class);
        queryWrapper.eq(FortunePayeeEntity::getBookId,bookId);
        List<FortunePayeeEntity> list = this.list(queryWrapper);
        if (CollectionUtils.isEmpty(list)){
            return;
        }
        List<Long> ids = list.stream().map(FortunePayeeEntity::getPayeeId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortunePayeeMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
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
        List<FortunePayeeEntity> list = new java.util.ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            LambdaQueryWrapper<FortunePayeeEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortunePayeeEntity.class);
            queryWrapper.in(FortunePayeeEntity::getBookId, chunk);
            list.addAll(this.list(queryWrapper));
        }
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> ids = list.stream().map(FortunePayeeEntity::getPayeeId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            fortunePayeeMapper.deleteByIds(ids.subList(start, Math.min(start + 500, ids.size())));
        }
    }
}
