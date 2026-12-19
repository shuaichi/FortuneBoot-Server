package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositExtraMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author fortuneboot
 */
@Service
@AllArgsConstructor
public class FortuneDepositExtraRepoImpl
        extends ServiceImpl<FortuneDepositExtraMapper, FortuneDepositExtraEntity>
        implements FortuneDepositExtraRepo {

    @Override
    public List<FortuneDepositExtraEntity> listByDepositId(Long depositId) {
        LambdaQueryWrapper<FortuneDepositExtraEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositExtraEntity.class);
        wrapper.eq(FortuneDepositExtraEntity::getDepositId, depositId)
                .orderByAsc(FortuneDepositExtraEntity::getExtraId);
        return this.list(wrapper);
    }

    @Override
    public FortuneDepositExtraEntity getByBillId(Long billId) {
        LambdaQueryWrapper<FortuneDepositExtraEntity> wrapper =
                WrapperUtil.getLambdaQueryWrapper(FortuneDepositExtraEntity.class);
        wrapper.eq(FortuneDepositExtraEntity::getBillId, billId);
        return this.getOne(wrapper);
    }
}
