package com.fortuneboot.strategy.bill.impl;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 关联原支出账单的退款策略（billType = 13）：
 * 1. 资金方向与 EXPENSE 完全相反，confirm == true 时正向增加退回账户余额（或恢复信用卡可用额度）；
 * 2. refuseBalance 时对称负向扣回退回账户余额；
 * 3. 若客户端显式传入正数跨币种 convertedAmount，则优先采用显式折算本位币额，否则按系统汇率表折算。
 */
@Component
public class RefundBillStrategy extends AbstractBillStrategy {

    private final ApplicationScopeBo applicationScopeBo;

    public RefundBillStrategy(ApplicationScopeBo applicationScopeBo) {
        super(applicationScopeBo);
        this.applicationScopeBo = applicationScopeBo;
    }

    @Override
    public void convertRate(BillStrategyContext context) {
        FortuneBillModel billModel = context.getBillModel();
        BigDecimal amount = context.getCommand().getCategoryAmountPair().stream()
                .map(CategoryAmountDTO::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        billModel.setAmount(amount);

        if (Objects.nonNull(billModel.getAccountId())) {
            FortuneAccountModel accountModel = context.getFromAccount();
            String accCurrency = accountModel.getCurrencyCode();
            String bookCurrency = context.getBookModel().getDefaultCurrency();
            boolean sameCurrency = accCurrency != null && bookCurrency != null
                    && accCurrency.trim().equalsIgnoreCase(bookCurrency.trim());
            BigDecimal explicitConverted = context.getCommand() != null
                    ? context.getCommand().getConvertedAmount()
                    : null;
            BigDecimal convertedAmount;
            if (sameCurrency) {
                convertedAmount = amount;
            } else if (explicitConverted != null && explicitConverted.compareTo(BigDecimal.ZERO) > 0) {
                convertedAmount = explicitConverted;
            } else {
                convertedAmount = this.convertCurrency(
                        amount,
                        accCurrency,
                        bookCurrency,
                        applicationScopeBo.getCurrencyTemplateBoList()
                );
            }
            billModel.setConvertedAmount(convertedAmount);
            billModel.setBookConvertedAmount(convertedAmount);
        } else {
            billModel.setConvertedAmount(amount);
            billModel.setBookConvertedAmount(amount);
        }
    }

    @Override
    public void confirmBalance(BillStrategyContext context) {
        FortuneBillModel billModel = context.getBillModel();
        if (!Boolean.TRUE.equals(billModel.getConfirm()) || Objects.isNull(billModel.getAccountId())) {
            return;
        }
        FortuneAccountModel refundAccount = context.getFromAccount();
        refundAccount.checkEnable();

        // 允许原路退回原支出账户（如信用卡），异户退款时要求目标账户具备入账能力（canIncome 或 canTransferIn）
        if (!Boolean.TRUE.equals(refundAccount.getCanIncome())
                && !Boolean.TRUE.equals(refundAccount.getCanTransferIn())
                && !Boolean.TRUE.equals(refundAccount.getCanExpense())) {
            throw new ApiException(ErrorCode.Business.ACCOUNT_CANNOT_INCOME, refundAccount.getAccountName());
        }

        BigDecimal amount = Objects.requireNonNullElse(billModel.getAmount(), BigDecimal.ZERO);
        refundAccount.addBalanceAtomic(amount);
    }

    @Override
    public void refuseBalance(BillStrategyContext context) {
        FortuneAccountModel refundAccount = context.getFromAccount();
        FortuneBillModel billModel = context.getBillModel();
        if (Objects.isNull(refundAccount) || Objects.isNull(billModel.getAmount())) {
            return;
        }
        refundAccount.addBalanceAtomic(billModel.getAmount().negate());
    }

    @Override
    public BillTypeEnum getSupportedBillType() {
        return BillTypeEnum.REFUND;
    }
}
