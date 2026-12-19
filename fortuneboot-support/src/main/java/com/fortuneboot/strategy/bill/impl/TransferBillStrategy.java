package com.fortuneboot.strategy.bill.impl;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * @author zhangchi118
 * @date 2025/8/25 21:38
 **/
@Slf4j
@Component
public class TransferBillStrategy extends AbstractBillStrategy {

    private final ApplicationScopeBo applicationScopeBo;

    public TransferBillStrategy(ApplicationScopeBo applicationScopeBo) {
        super(applicationScopeBo);
        this.applicationScopeBo = applicationScopeBo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void confirmBalance(BillStrategyContext context) {
        FortuneBillModel billModel = context.getBillModel();
        if (!Boolean.TRUE.equals(billModel.getConfirm())
                || Objects.isNull(billModel.getAccountId())
                || Objects.isNull(billModel.getToAccountId())) {
            return;
        }
        this.validateDistinctAccounts(billModel);
        FortuneAccountModel fromAccount = context.getFromAccount();
        FortuneAccountModel toAccount = context.getToAccount();

        fromAccount.checkEnable();
        fromAccount.checkCanTransferOut();
        toAccount.checkEnable();
        toAccount.checkCanTransferIn();

        // 转出账户扣款 = 原转出金额 + from侧手续费 - from侧优惠
        BigDecimal fromDeduct = this.calcFromDeductAmount(context);
        // 转入账户入账 = 原转入金额(convertedAmount) - to侧手续费 + to侧优惠
        BigDecimal toCredit = this.calcToCreditAmount(context);
        // 统一按 accountId 升序执行原子余额更新，彻底杜绝并发反向转账（A->B 与 B->A）触发 InnoDB 行锁死锁
        applyOrderedBalanceUpdates(fromAccount, fromDeduct.negate(), toAccount, toCredit);
    }

    @Override
    public void refuseBalance(BillStrategyContext context) {
        FortuneAccountModel fromAccount = context.getFromAccount();
        FortuneAccountModel toAccount = context.getToAccount();
        if (Objects.isNull(fromAccount) || Objects.isNull(toAccount)) {
            return;
        }

        // 回滚必须与 confirmBalance 保持对称，且同样遵循 accountId 升序加锁
        BigDecimal fromDeduct = this.calcFromDeductAmount(context);
        BigDecimal toCredit = this.calcToCreditAmount(context);
        applyOrderedBalanceUpdates(fromAccount, fromDeduct, toAccount, toCredit.negate());
    }

    private void applyOrderedBalanceUpdates(FortuneAccountModel firstCandidate, BigDecimal firstDelta,
                                            FortuneAccountModel secondCandidate, BigDecimal secondDelta) {
        Long id1 = firstCandidate.getAccountId();
        Long id2 = secondCandidate.getAccountId();
        if (id1 != null && id2 != null && id1.compareTo(id2) > 0) {
            secondCandidate.addBalanceAtomic(secondDelta);
            firstCandidate.addBalanceAtomic(firstDelta);
        } else {
            firstCandidate.addBalanceAtomic(firstDelta);
            secondCandidate.addBalanceAtomic(secondDelta);
        }
    }

    /**
     * 转出账户实际扣款 = 转出金额 + from侧手续费 - from侧优惠
     */
    private BigDecimal calcFromDeductAmount(BillStrategyContext context) {
        BigDecimal amount = Objects.requireNonNullElse(context.getBillModel().getAmount(), BigDecimal.ZERO);
        BigDecimal fee = Objects.requireNonNullElse(context.getFromTotalFee(), BigDecimal.ZERO);
        BigDecimal discount = Objects.requireNonNullElse(context.getFromTotalDiscount(), BigDecimal.ZERO);
        return amount.add(fee).subtract(discount);
    }

    /**
     * 转入账户实际入账 = 转入金额(convertedAmount) - to侧手续费 + to侧优惠
     */
    private BigDecimal calcToCreditAmount(BillStrategyContext context) {
        BigDecimal convertedAmount = Objects.requireNonNullElse(context.getBillModel().getConvertedAmount(), BigDecimal.ZERO);
        BigDecimal fee = Objects.requireNonNullElse(context.getToTotalFee(), BigDecimal.ZERO);
        BigDecimal discount = Objects.requireNonNullElse(context.getToTotalDiscount(), BigDecimal.ZERO);
        return convertedAmount.subtract(fee).add(discount);
    }

    @Override
    public void convertRate(BillStrategyContext context) {
        FortuneBillModel billModel = context.getBillModel();
        this.validateDistinctAccounts(billModel);
        FortuneAccountModel fromAccount = context.getFromAccount();
        FortuneAccountModel toAccount = context.getToAccount();
        // 设计约定（非 BUG）：账单金额允许为负值（如退款/冲正语义），请勿强制限制为正数
        BigDecimal amount = Objects.requireNonNullElse(context.getCommand().getAmount(), BigDecimal.ZERO);
        billModel.setAmount(amount);
        if (Objects.isNull(fromAccount) || Objects.isNull(toAccount)) {
            billModel.setConvertedAmount(amount);
            billModel.setBookConvertedAmount(amount);
            return;
        }
        // 始终基于 amount 和账户币种重新计算，不信任前端传入的 convertedAmount
        // （前端复制账单时可能携带旧的 convertedAmount，导致转入账户入账金额错误）
        BigDecimal convertedAmount = super.convertCurrency(
                amount,
                fromAccount.getCurrencyCode(),
                toAccount.getCurrencyCode(),
                applicationScopeBo.getCurrencyTemplateBoList()
        );
        billModel.setConvertedAmount(convertedAmount);

        if (Objects.nonNull(context.getBookModel()) && Objects.nonNull(context.getBookModel().getDefaultCurrency())) {
            BigDecimal bookConvertedAmount = super.convertCurrency(
                    amount,
                    fromAccount.getCurrencyCode(),
                    context.getBookModel().getDefaultCurrency(),
                    applicationScopeBo.getCurrencyTemplateBoList()
            );
            billModel.setBookConvertedAmount(bookConvertedAmount);
        } else {
            billModel.setBookConvertedAmount(amount);
        }
    }

    private void validateDistinctAccounts(FortuneBillModel billModel) {
        if (Objects.nonNull(billModel.getAccountId())
                && Objects.equals(billModel.getAccountId(), billModel.getToAccountId())) {
            throw new ApiException(ErrorCode.Business.BILL_TRANSFER_PARAMETER_ERROR);
        }
    }

    @Override
    public BillTypeEnum getSupportedBillType() {
        return BillTypeEnum.TRANSFER;
    }
}