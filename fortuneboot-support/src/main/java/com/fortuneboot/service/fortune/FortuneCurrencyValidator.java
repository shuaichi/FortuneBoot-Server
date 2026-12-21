package com.fortuneboot.service.fortune;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 币种规范化、白名单校验与汇率折算工具类。
 * <p>
 * 防止分组/账本/账户写入空币种、小写币种或汇率表不支持的币种，
 * 避免看板统计、资产汇总及每日余额快照重建任务整体报错回滚。
 */
public final class FortuneCurrencyValidator {

    private FortuneCurrencyValidator() {
    }

    /**
     * 规范化币种编码（去空白 + 大写）并校验是否在系统支持的汇率模板列表中。
     */
    public static String normalizeAndValidate(String rawCurrency, ApplicationScopeBo applicationScopeBo) {
        if (StringUtils.isBlank(rawCurrency)) {
            throw new ApiException(ErrorCode.Business.CURRENCY_NOT_SUPPORTED, String.valueOf(rawCurrency));
        }
        String normalized = rawCurrency.trim().toUpperCase(Locale.ROOT);
        List<CurrencyTemplateBo> rateList = applicationScopeBo == null
                ? null
                : applicationScopeBo.getCurrencyTemplateBoList();
        if (CollectionUtils.isNotEmpty(rateList)) {
            CurrencyTemplateBo matched = rateList.stream()
                    .filter(Objects::nonNull)
                    .filter(item -> normalized.equalsIgnoreCase(item.getCurrencyName()))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(ErrorCode.Business.CURRENCY_NOT_SUPPORTED, rawCurrency));
            // 拦截 currency-template.json 中无有效正数汇率的占位币种（如 BTC/XAU/XPD/XPT rate=0），
            // 防止写入分组/账本/账户后在看板汇总与夜间全量快照折算时触发 INVALID_EXCHANGE_RATE
            if (matched.getRate() == null || matched.getRate().compareTo(BigDecimal.ZERO) <= 0) {
                throw new ApiException(ErrorCode.Business.INVALID_EXCHANGE_RATE, normalized, matched.getRate());
            }
        } else if (!normalized.matches("^[A-Z]{3}$")) {
            throw new ApiException(ErrorCode.Business.CURRENCY_NOT_SUPPORTED, rawCurrency);
        }
        return normalized;
    }

    /**
     * 以 USD 为中间基准进行跨币种折算（1 USD = rate 本币），自带空值、大小写归一化与汇率有效性防护。
     */
    public static BigDecimal convertCurrency(BigDecimal amount,
                                             String sourceCurrency,
                                             String targetCurrency,
                                             List<CurrencyTemplateBo> rateList) {
        if (amount == null) {
            return null;
        }
        if (StringUtils.isBlank(sourceCurrency)) {
            throw new ApiException(ErrorCode.Business.CURRENCY_NOT_SUPPORTED, String.valueOf(sourceCurrency));
        }
        if (StringUtils.isBlank(targetCurrency)) {
            throw new ApiException(ErrorCode.Business.CURRENCY_NOT_SUPPORTED, String.valueOf(targetCurrency));
        }
        String normalizedSource = sourceCurrency.trim().toUpperCase(Locale.ROOT);
        String normalizedTarget = targetCurrency.trim().toUpperCase(Locale.ROOT);
        if (normalizedSource.equals(normalizedTarget)) {
            return amount;
        }
        if (CollectionUtils.isEmpty(rateList)) {
            throw new ApiException(ErrorCode.Business.APR_NOT_FOUND, normalizedSource, normalizedTarget);
        }

        BigDecimal sourceRate = rateList.stream()
                .filter(Objects::nonNull)
                .filter(r -> normalizedSource.equalsIgnoreCase(r.getCurrencyName()))
                .findFirst()
                .map(CurrencyTemplateBo::getRate)
                .orElseThrow(() -> new ApiException(ErrorCode.Business.APR_NOT_FOUND, normalizedSource, "USD"));

        BigDecimal targetRate = rateList.stream()
                .filter(Objects::nonNull)
                .filter(r -> normalizedTarget.equalsIgnoreCase(r.getCurrencyName()))
                .findFirst()
                .map(CurrencyTemplateBo::getRate)
                .orElseThrow(() -> new ApiException(ErrorCode.Business.APR_NOT_FOUND, "USD", normalizedTarget));

        if (sourceRate == null || sourceRate.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.INVALID_EXCHANGE_RATE, normalizedSource, sourceRate);
        }
        if (targetRate == null || targetRate.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.INVALID_EXCHANGE_RATE, normalizedTarget, targetRate);
        }

        BigDecimal usdAmount = amount.divide(sourceRate, 10, RoundingMode.HALF_UP);
        return usdAmount.multiply(targetRate);
    }
}
