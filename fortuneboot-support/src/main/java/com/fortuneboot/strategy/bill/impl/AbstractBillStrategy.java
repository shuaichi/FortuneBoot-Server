package com.fortuneboot.strategy.bill.impl;

import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.service.fortune.FortuneCurrencyValidator;
import com.fortuneboot.strategy.bill.BillProcessStrategy;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 *
 * @author zhangchi118
 * @date 2025/8/25 22:00
 **/
@Slf4j
@AllArgsConstructor
abstract class AbstractBillStrategy implements BillProcessStrategy {

    private final ApplicationScopeBo applicationScopeBo;

    /**
     * 货币转换（委托给 FortuneCurrencyValidator，具备空值防护、大小写归一化与正数汇率校验）
     *
     * @param amount         原始金额
     * @param sourceCurrency 源币种
     * @param targetCurrency 目标币种
     * @param rateList       汇率列表 (格式: 1 USD = rate 本币)
     */
    protected BigDecimal convertCurrency(BigDecimal amount, String sourceCurrency, String targetCurrency, List<CurrencyTemplateBo> rateList) {
        BigDecimal converted = FortuneCurrencyValidator.convertCurrency(amount, sourceCurrency, targetCurrency, rateList);
        if (converted == null) {
            return null;
        }
        if (sourceCurrency != null && targetCurrency != null
                && sourceCurrency.trim().equalsIgnoreCase(targetCurrency.trim())) {
            return amount;
        }
        return converted.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public void convertRate(BillStrategyContext context) {
        FortuneBillModel billModel = context.getBillModel();

        // 支出/收入场景：金额从 categoryAmountPair 累加计算
        BigDecimal amount = context.getCommand().getCategoryAmountPair().stream()
                .map(CategoryAmountDTO::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        billModel.setAmount(amount);

        // 对于非转账交易，需要根据账户币种和账本默认币种进行转换
        if (Objects.nonNull(billModel.getAccountId())) {
            FortuneAccountModel accountModel = context.getFromAccount();
            BigDecimal convertedAmount = this.convertCurrency(
                    amount,
                    accountModel.getCurrencyCode(),
                    context.getBookModel().getDefaultCurrency(),
                    applicationScopeBo.getCurrencyTemplateBoList()
            );
            billModel.setConvertedAmount(convertedAmount);
            billModel.setBookConvertedAmount(convertedAmount);
        } else {
            billModel.setConvertedAmount(amount);
            billModel.setBookConvertedAmount(amount);
        }

    }

    @Override
    public void operateFinanceOrder(BillStrategyContext context){}

    @Override
    public void refuseFinanceOrder(BillStrategyContext context){}
}
