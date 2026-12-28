package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositExtraMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@Service
public class FortuneDepositExtraRepoImpl
        extends ServiceImpl<FortuneDepositExtraMapper, FortuneDepositExtraEntity>
        implements FortuneDepositExtraRepo {

    @Override
    public List<FortuneDepositExtraEntity> listByDepositId(Long depositId) {
        if (depositId == null) {
            return Collections.emptyList();
        }
        return this.list(new LambdaQueryWrapper<FortuneDepositExtraEntity>()
                .eq(FortuneDepositExtraEntity::getDepositId, depositId)
                .orderByAsc(FortuneDepositExtraEntity::getReceivedDate)
                .orderByAsc(FortuneDepositExtraEntity::getExtraId));
    }

    @Override
    public List<FortuneDepositExtraEntity> listByDepositIds(Collection<Long> depositIds) {
        if (CollectionUtils.isEmpty(depositIds)) {
            return Collections.emptyList();
        }
        List<Long> idList = depositIds.stream().distinct().toList();
        List<FortuneDepositExtraEntity> all = new ArrayList<>();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            all.addAll(this.list(new LambdaQueryWrapper<FortuneDepositExtraEntity>()
                    .in(FortuneDepositExtraEntity::getDepositId, chunk)
                    .orderByAsc(FortuneDepositExtraEntity::getDepositId)
                    .orderByAsc(FortuneDepositExtraEntity::getReceivedDate)));
        }
        return all;
    }

    @Override
    public FortuneDepositExtraEntity getByBillId(Long bookId, Long billId) {
        if (bookId == null || billId == null) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<FortuneDepositExtraEntity>()
                .eq(FortuneDepositExtraEntity::getBookId, bookId)
                .eq(FortuneDepositExtraEntity::getBillId, billId));
    }

    @Override
    public boolean existAccountReferenceIncludeDeleted(Long accountId) {
        return accountId != null && baseMapper.countAccountReferencesIncludeDeleted(accountId) > 0;
    }
}
