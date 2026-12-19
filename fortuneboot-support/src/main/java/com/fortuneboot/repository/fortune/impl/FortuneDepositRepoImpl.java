package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.deposit.FortuneDepositMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author fortuneboot
 */
@Service
@AllArgsConstructor
public class FortuneDepositRepoImpl extends ServiceImpl<FortuneDepositMapper, FortuneDepositEntity>
        implements FortuneDepositRepo {

    @Override
    public List<FortuneDepositEntity> listByBookId(Long bookId, Integer status) {
        LambdaQueryWrapper<FortuneDepositEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneDepositEntity.class);
        wrapper.eq(FortuneDepositEntity::getBookId, bookId)
                .eq(status != null, FortuneDepositEntity::getStatus, status)
                .orderByDesc(FortuneDepositEntity::getDepositId);
        return this.list(wrapper);
    }

    @Override
    public FortuneDepositEntity getByRequestId(Long bookId, String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        LambdaQueryWrapper<FortuneDepositEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneDepositEntity.class);
        wrapper.eq(FortuneDepositEntity::getBookId, bookId)
                .eq(FortuneDepositEntity::getRequestId, requestId);
        return this.getOne(wrapper);
    }

    @Override
    public boolean updateStatusCas(Long depositId, Integer expected, Integer target) {
        LambdaQueryWrapper<FortuneDepositEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneDepositEntity.class);
        wrapper.eq(FortuneDepositEntity::getDepositId, depositId)
                .eq(FortuneDepositEntity::getStatus, expected);
        FortuneDepositEntity update = new FortuneDepositEntity();
        update.setStatus(target);
        return this.update(update, wrapper);
    }
}
