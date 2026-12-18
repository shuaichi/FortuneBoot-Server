package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;

import java.util.List;

/**
 * @author fortuneboot
 */
public interface FortuneDepositExtraRepo extends IService<FortuneDepositExtraEntity> {
    List<FortuneDepositExtraEntity> listByDepositId(Long depositId);
}
