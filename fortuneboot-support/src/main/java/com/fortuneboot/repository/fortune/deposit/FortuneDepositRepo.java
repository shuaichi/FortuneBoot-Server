package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface FortuneDepositRepo extends IService<FortuneDepositEntity> {

    FortuneDepositEntity getByBookAndDepositId(Long bookId, Long depositId);

    FortuneDepositEntity getByBookAndRequestIdIncludeDeleted(Long bookId, String requestId);

    List<FortuneDepositEntity> listByBookId(Long bookId);

    List<FortuneDepositEntity> listActiveByBookId(Long bookId);

    boolean existAnyByBookIdIncludeDeleted(Long bookId);

    boolean existAnyByBookIdsIncludeDeleted(Collection<Long> bookIds);

    boolean existAccountReferenceIncludeDeleted(Long groupId, Long accountId);

    boolean casUpdateStatus(Long bookId, Long depositId, Integer expectedStatus, Integer targetStatus);

    boolean casMarkEarlyWithdrawn(Long bookId, Long depositId, Integer expectedStatus, Integer targetStatus,
                                  LocalDate withdrawDate, BigDecimal demandRate,
                                  BigDecimal earlyInterest, BigDecimal recoveredInterest,
                                  Long principalBillId, Long interestBillId);
}
