package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface FortuneDepositInstallmentRepo extends IService<FortuneDepositInstallmentEntity> {

    List<FortuneDepositInstallmentEntity> listByDepositId(Long depositId);

    List<FortuneDepositInstallmentEntity> listByDepositIds(Collection<Long> depositIds);

    List<FortuneDepositInstallmentEntity> listPendingWithinWindow(Long bookId, LocalDate latestDueDate);

    FortuneDepositInstallmentEntity getByBillId(Long bookId, Long billId);

    boolean casConfirm(Long bookId, Long depositId, Long installmentId,
                       LocalDateTime confirmDate, Long interestBillId, Long principalBillId);

    boolean casResetToPending(Long bookId, Long depositId, Long installmentId);

    int voidPendingByDepositId(Long bookId, Long depositId);

    void phyRemoveByDepositId(Long depositId);
}
