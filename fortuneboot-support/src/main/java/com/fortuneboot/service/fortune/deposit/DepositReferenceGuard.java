package com.fortuneboot.service.fortune.deposit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 存单相邻资源引用守卫与固定存款托管总账账户（AccountType=5）写拦截器（PRD v2.1 §1 #6 & §2.1.1）。
 */
@Component
@RequiredArgsConstructor
public class DepositReferenceGuard {

    private final FortuneDepositRepo depositRepo;
    private final FortuneDepositInstallmentRepo installmentRepo;
    private final FortuneDepositExtraRepo extraRepo;

    public void ensureNotManagedDepositAccountType(Integer accountType) {
        if (Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), accountType)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
    }

    public void ensureNotManagedDepositAccount(FortuneAccountEntity account) {
        if (account != null && Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), account.getAccountType())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        }
    }

    public void ensureAccountNotReferenced(Long groupId, Long accountId, String accountName) {
        if (accountId == null) {
            return;
        }
        if ((groupId != null && depositRepo.existAccountReferenceIncludeDeleted(groupId, accountId))
                || extraRepo.existAccountReferenceIncludeDeleted(accountId)) {
            throw new ApiException(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE, accountName);
        }
    }

    public void ensureBookHasNoDepositHistory(Long bookId) {
        if (depositRepo.existAnyByBookIdIncludeDeleted(bookId)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_HISTORY_EXISTS);
        }
    }

    public void ensureBooksHaveNoDepositHistory(Collection<Long> bookIds) {
        if (depositRepo.existAnyByBookIdsIncludeDeleted(bookIds)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_HISTORY_EXISTS);
        }
    }

    /**
     * 仅在用户注销账号级联销毁分组时调用，清理指定账本集合下的存单子账本数据。
     */
    public void cascadeRemoveForAccountDeletion(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        for (int start = 0; start < bookIds.size(); start += 500) {
            List<Long> chunk = bookIds.subList(start, Math.min(start + 500, bookIds.size()));
            extraRepo.remove(new LambdaQueryWrapper<FortuneDepositExtraEntity>()
                    .in(FortuneDepositExtraEntity::getBookId, chunk));
            installmentRepo.remove(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                    .in(FortuneDepositInstallmentEntity::getBookId, chunk));
            depositRepo.remove(new LambdaQueryWrapper<FortuneDepositEntity>()
                    .in(FortuneDepositEntity::getBookId, chunk));
        }
    }
}
