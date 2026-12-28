package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;

import java.util.Collection;
import java.util.List;

public interface FortuneDepositExtraRepo extends IService<FortuneDepositExtraEntity> {

    List<FortuneDepositExtraEntity> listByDepositId(Long depositId);

    List<FortuneDepositExtraEntity> listByDepositIds(Collection<Long> depositIds);

    FortuneDepositExtraEntity getByBillId(Long bookId, Long billId);

    boolean existAccountReferenceIncludeDeleted(Long accountId);
}
