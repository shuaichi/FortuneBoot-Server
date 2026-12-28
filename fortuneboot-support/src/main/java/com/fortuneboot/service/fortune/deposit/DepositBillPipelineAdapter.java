package com.fortuneboot.service.fortune.deposit;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositBillRoleEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 普通账单管线与存单子账本的解耦适配器（PRD v2.1 §1 #5 & §2.4）。
 * <p>
 * 对齐 {@code FortuneBillOrderPipelineAdapter} 设计，使 {@code FortuneBillService} 零存单仓储侵入，
 * 基于显式持久化的 {@code depositBillRole} 精确执行派生流水的字段锁定、正数金额校验、兄弟单原子联删与期次状态回退。
 */
@Component
public class DepositBillPipelineAdapter {

    private final FortuneDepositRepo depositRepo;
    private final FortuneDepositInstallmentRepo installmentRepo;
    private final FortuneDepositExtraRepo extraRepo;
    /**
     * 【工程约束 / 防误报】：严禁改为 `@Lazy FortuneDepositService` 构造参数注入！
     * `FortuneDepositService` 为无接口具体类，`@Lazy` 注入点会在运行时触发 Spring `ContextAnnotationAutowireCandidateResolver`
     * 动态生成 CGLIB 子类代理（非编译期预生成的 `$$SpringCGLIB$$0`），在 GraalVM Native Image 下直接导致
     * `depositBillPipelineAdapter: Instantiation of supplied bean failed` 启动崩溃；必须使用零字节码生成的 `ObjectProvider` 延迟解耦循环依赖。
     */
    private final ObjectProvider<FortuneDepositService> depositServiceProvider;

    public DepositBillPipelineAdapter(FortuneDepositRepo depositRepo,
                                      FortuneDepositInstallmentRepo installmentRepo,
                                      FortuneDepositExtraRepo extraRepo,
                                      ObjectProvider<FortuneDepositService> depositServiceProvider) {
        this.depositRepo = depositRepo;
        this.installmentRepo = installmentRepo;
        this.extraRepo = extraRepo;
        this.depositServiceProvider = depositServiceProvider;
    }

    public boolean isDepositBill(FortuneBillEntity bill) {
        return bill != null && bill.getDepositId() != null;
    }

    public void beforeBillStateChange(FortuneBillEntity bill) {
        if (isDepositBill(bill)) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }
    }

    public void beforeBillModify(FortuneBillEntity originalBill, FortuneBillModifyCommand modifyCommand) {
        if (!isDepositBill(originalBill)) {
            return;
        }
        DepositBillRoleEnum role = DepositBillRoleEnum.fromValueOrNull(originalBill.getDepositBillRole());
        if (role == null || !role.isEditableAmountAndMeta()) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }

        FortuneDepositEntity deposit = depositRepo.getByBookAndDepositId(
                originalBill.getBookId(), originalBill.getDepositId());
        if (deposit == null || Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), deposit.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }

        // 严禁篡改派生流水的账本、流水类型（固定为收入）、入账账户、转入账户、确认/统计开关或挂载单据/归物
        if (!Objects.equals(originalBill.getBookId(), modifyCommand.getBookId())
                || !Objects.equals(BillTypeEnum.INCOME.getValue(), modifyCommand.getBillType())
                || !Objects.equals(originalBill.getAccountId(), modifyCommand.getAccountId())
                || modifyCommand.getToAccountId() != null
                || modifyCommand.getOrderId() != null
                || modifyCommand.getGoodsKeeperId() != null
                || Boolean.FALSE.equals(modifyCommand.getConfirm())
                || Boolean.FALSE.equals(modifyCommand.getInclude())
                || CollectionUtils.isNotEmpty(modifyCommand.getExtras())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        }

        // 强制保持 confirm=true, include=true
        modifyCommand.setConfirm(Boolean.TRUE);
        modifyCommand.setInclude(Boolean.TRUE);

        // 校验分类汇总金额必须严格 > 0
        if (CollectionUtils.isEmpty(modifyCommand.getCategoryAmountPair())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
        }
        BigDecimal total = BigDecimal.ZERO;
        for (CategoryAmountDTO pair : modifyCommand.getCategoryAmountPair()) {
            if (pair == null || pair.getAmount() == null || pair.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
            }
            total = total.add(pair.getAmount());
        }
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
        }
    }

    public void afterBillModified(FortuneBillEntity updatedBill) {
        if (!isDepositBill(updatedBill)) {
            return;
        }
        DepositBillRoleEnum role = DepositBillRoleEnum.fromValueOrNull(updatedBill.getDepositBillRole());
        if (role == DepositBillRoleEnum.INTEREST_EXTRA) {
            extraRepo.update(null, new LambdaUpdateWrapper<FortuneDepositExtraEntity>()
                    .eq(FortuneDepositExtraEntity::getBookId, updatedBill.getBookId())
                    .eq(FortuneDepositExtraEntity::getBillId, updatedBill.getBillId())
                    .set(FortuneDepositExtraEntity::getAmount, updatedBill.getAmount())
                    .set(updatedBill.getTradeTime() != null,
                            FortuneDepositExtraEntity::getReceivedDate, updatedBill.getTradeTime())
                    .set(FortuneDepositExtraEntity::getRemark, updatedBill.getRemark()));
        }
    }

    public void handleBillRemove(Long bookId, FortuneBillEntity bill) {
        DepositBillRoleEnum role = DepositBillRoleEnum.fromValueOrNull(bill.getDepositBillRole());
        if (role == null || !role.isDeletableFromBillList()) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }
        FortuneDepositEntity deposit = depositRepo.getByBookAndDepositId(bookId, bill.getDepositId());
        if (deposit == null || Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), deposit.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);
        }

        if (role == DepositBillRoleEnum.INTEREST_PERIODIC || role == DepositBillRoleEnum.PRINCIPAL_MATURITY) {
            FortuneDepositInstallmentEntity installment = installmentRepo.getByBillId(bookId, bill.getBillId());
            if (installment == null) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_FOUND);
            }
            FortuneDepositRemoveInstallmentCommand cmd = new FortuneDepositRemoveInstallmentCommand();
            cmd.setBookId(bookId);
            cmd.setDepositId(deposit.getDepositId());
            cmd.setInstallmentId(installment.getInstallmentId());
            depositServiceProvider.getObject().removeInstallmentConfirm(cmd);
            return;
        }

        if (role == DepositBillRoleEnum.INTEREST_EXTRA) {
            FortuneDepositExtraEntity extra = extraRepo.getByBillId(bookId, bill.getBillId());
            if (extra == null) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_EXTRA_NOT_FOUND);
            }
            FortuneDepositRemoveExtraCommand cmd = new FortuneDepositRemoveExtraCommand();
            cmd.setBookId(bookId);
            cmd.setDepositId(deposit.getDepositId());
            cmd.setExtraId(extra.getExtraId());
            depositServiceProvider.getObject().removeExtraInterest(cmd);
        }
    }
}
