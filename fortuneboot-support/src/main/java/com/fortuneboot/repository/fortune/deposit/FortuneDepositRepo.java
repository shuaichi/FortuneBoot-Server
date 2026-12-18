package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;

import java.util.List;

/**
 * @author fortuneboot
 */
public interface FortuneDepositRepo extends IService<FortuneDepositEntity> {

    List<FortuneDepositEntity> listByBookId(Long bookId, Integer status);

    FortuneDepositEntity getByRequestId(Long bookId, String requestId);

    /** 条件更新状态（幂等/并发控制）：仅当当前状态为 expected 时才更新为 target。 */
    boolean updateStatusCas(Long depositId, Integer expected, Integer target);
}
