package com.fortuneboot.strategy.bill.impl;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/**
 *
 * @author zhangchi118
 * @date 2025/8/25 21:38
 **/
@Slf4j
@Component
public class AdjustBillStrategy extends AbstractBillStrategy{

    private final ApplicationScopeBo applicationScopeBo;

    public AdjustBillStrategy(ApplicationScopeBo applicationScopeBo) {
        super(applicationScopeBo);
        this.applicationScopeBo = applicationScopeBo;
    }

    @Override
    public void confirmBalance(BillStrategyContext context) {

    }

    @Override
    public void refuseBalance(BillStrategyContext context) {
        FortuneAccountModel fromAccount = context.getFromAccount();
        FortuneBillModel billModel = context.getBillModel();
        if (Objects.isNull(fromAccount) || Objects.isNull(billModel.getAmount())) {
            return;
        }
        fromAccount.addBalanceAtomic(billModel.getAmount().negate());
    }

    @Override
    public BillTypeEnum getSupportedBillType() {
        return BillTypeEnum.ADJUST;
    }

    @Override
    public void convertRate(BillStrategyContext context){
        // loadAddCommand 排除了 amount 和 convertedAmount，这里需要设置原币种差额并按账本默认币种折算
        FortuneBillModel billModel = context.getBillModel();
        FortuneAccountModel fromAccount = context.getFromAccount();
        FortuneBookModel bookModel = context.getBookModel();
        BigDecimal amount = Objects.requireNonNullElse(context.getCommand().getAmount(), BigDecimal.ZERO);
        billModel.setAmount(amount);
        if (Objects.nonNull(fromAccount)
                && Objects.nonNull(bookModel)
                && Objects.nonNull(fromAccount.getCurrencyCode())
                && Objects.nonNull(bookModel.getDefaultCurrency())
                && !fromAccount.getCurrencyCode().trim().equalsIgnoreCase(bookModel.getDefaultCurrency().trim())) {
            BigDecimal converted = super.convertCurrency(
                    amount,
                    fromAccount.getCurrencyCode(),
                    bookModel.getDefaultCurrency(),
                    applicationScopeBo.getCurrencyTemplateBoList());
            billModel.setConvertedAmount(converted);
            billModel.setBookConvertedAmount(converted);
        } else {
            billModel.setConvertedAmount(amount);
            billModel.setBookConvertedAmount(amount);
        }
    }
}
