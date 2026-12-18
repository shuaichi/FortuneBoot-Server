package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortunePayeeAddCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.query.fortune.FortunePayeeQuery;
import com.fortuneboot.factory.fortune.factory.FortunePayeeFactory;
import com.fortuneboot.factory.fortune.model.FortunePayeeModel;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillReferenceGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * @author zhangchi118
 * @date 2025/1/10 17:31
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortunePayeeService {

    private final FortunePayeeRepo fortunePayeeRepo;

    private final FortunePayeeFactory fortunePayeeFactory;

    private final FortuneBillRepo fortuneBillRepo;

    private final FortuneBookRepo fortuneBookRepo;

    private final FinanceOrderReferenceGuard financeOrderReferenceGuard;
    private final TransactionTemplate transactionTemplate;

    private final FortuneRecurringBillReferenceGuard recurringBillReferenceGuard;

    public IPage<FortunePayeeEntity> getPage(FortunePayeeQuery query) {
        return fortunePayeeRepo.page(query.toPage(),query.addQueryCondition());
    }

    public List<FortunePayeeEntity> getEnableList(Long bookId, Integer billType) {
        if (billType == null) {
            return fortunePayeeRepo.getEnablePayeeList(bookId, null);
        }
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billType);
        if (billTypeEnum == null) {
            return Collections.emptyList();
        }
        return switch (billTypeEnum) {
            case EXPENSE, LOSS, ADVANCE, LOAN_OUT, LOAN_REPAY ->
                    fortunePayeeRepo.getEnablePayeeList(bookId, BillTypeEnum.EXPENSE.getValue());
            case INCOME, PROFIT, REIMBURSE, LOAN_RECOVER, LOAN_IN ->
                    fortunePayeeRepo.getEnablePayeeList(bookId, BillTypeEnum.INCOME.getValue());
            default -> Collections.emptyList();
        };
    }

    public void add(FortunePayeeAddCommand addCommand) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.create();
        fortunePayeeModel.loadAddCommand(addCommand);
        fortunePayeeModel.checkPayeeExist();
        fortunePayeeModel.insert();
    }

    public void modify(FortunePayeeModifyCommand modifyCommand) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(modifyCommand.getPayeeId());
        fortunePayeeModel.checkBookId(modifyCommand.getBookId());
        fortunePayeeModel.loadModifyCommand(modifyCommand);
        fortunePayeeModel.checkPayeeExist();
        fortunePayeeModel.updateById();
        if (Objects.isNull(fortunePayeeModel.getIcon())
                || Objects.isNull(fortunePayeeModel.getSort())
                || Objects.isNull(fortunePayeeModel.getRemark())) {
            fortunePayeeRepo.update(null, new LambdaUpdateWrapper<FortunePayeeEntity>()
                    .eq(FortunePayeeEntity::getPayeeId, fortunePayeeModel.getPayeeId())
                    .set(Objects.isNull(fortunePayeeModel.getIcon()), FortunePayeeEntity::getIcon, null)
                    .set(Objects.isNull(fortunePayeeModel.getSort()), FortunePayeeEntity::getSort, null)
                    .set(Objects.isNull(fortunePayeeModel.getRemark()), FortunePayeeEntity::getRemark, null));
        }
    }

    public void moveToRecycleBin(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setRecycleBin(Boolean.TRUE);
        fortunePayeeModel.updateById();
    }

    public void remove(Long bookId, Long payeeId) {
        // 事务外预读 groupId，确保写事务内首条 SQL 先锁分组，消除 MySQL REPEATABLE READ 旧快照读
        FortuneBookEntity preBook = fortuneBookRepo.getById(bookId);
        Long preGroupId = preBook == null ? null : preBook.getGroupId();
        transactionTemplate.executeWithoutResult(status -> {
            financeOrderReferenceGuard.lockGroupScope(preGroupId);
            FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
            fortunePayeeModel.checkBookId(bookId);
            if (fortuneBillRepo.existAnyPayeeReferenceIncludeDeleted(payeeId)) {
                throw new ApiException(ErrorCode.Business.PAYEE_ALREADY_USED);
            }
            financeOrderReferenceGuard.ensurePayeeHasNoOrderReference(payeeId);
            recurringBillReferenceGuard.ensurePayeeNotReferenced(bookId, payeeId);
            fortunePayeeModel.deleteById();
            log.info("[交易对象] 删除交易对象成功, bookId={}, payeeId={}, payeeName={}",
                    bookId, payeeId, fortunePayeeModel.getPayeeName());
        });
    }

    public void putBack(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setRecycleBin(Boolean.FALSE);
        fortunePayeeModel.updateById();
    }

    public void canExpense(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setCanExpense(Boolean.TRUE);
        fortunePayeeModel.updateById();
    }

    public void cannotExpense(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setCanExpense(Boolean.FALSE);
        fortunePayeeModel.updateById();
    }

    public void canIncome(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setCanIncome(Boolean.TRUE);
        fortunePayeeModel.updateById();
    }

    public void cannotIncome(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setCanIncome(Boolean.FALSE);
        fortunePayeeModel.updateById();
    }

    public void enable(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setEnable(Boolean.TRUE);
        fortunePayeeModel.updateById();
    }

    public void disable(Long bookId, Long payeeId) {
        FortunePayeeModel fortunePayeeModel = fortunePayeeFactory.loadById(payeeId);
        fortunePayeeModel.checkBookId(bookId);
        fortunePayeeModel.setEnable(Boolean.FALSE);
        fortunePayeeModel.updateById();
    }
}
