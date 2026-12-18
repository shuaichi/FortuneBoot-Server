package com.fortuneboot.repository.fortune.deposit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;

import java.util.List;

/**
 * @author fortuneboot
 */
public interface FortuneDepositInstallmentRepo extends IService<FortuneDepositInstallmentEntity> {

    List<FortuneDepositInstallmentEntity> listByDepositId(Long depositId);

    /** 条件更新期次状态：仅当当前状态为 expected 时才更新为 target（确认/作废幂等）。 */
    boolean updateStatusCas(Long installmentId, Integer expected, Integer target,
                            Long interestBillId, Long principalBillId, java.time.LocalDate confirmDate);

    /** 待确认清单：due_date<=今天 且 status=待收。 */
    List<FortuneDepositInstallmentEntity> listDueReminders(Long bookId, java.time.LocalDate today);

    /** 把某存单所有"待收"期次更新为"已作废"（作废/提前支取用）。 */
    int voidAllPendingByDepositId(Long depositId);
}
