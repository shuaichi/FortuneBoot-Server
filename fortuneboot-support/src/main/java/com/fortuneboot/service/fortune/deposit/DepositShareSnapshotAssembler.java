package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.DepositDayCountEnum;
import com.fortuneboot.common.enums.fortune.DepositFundingModeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositShareSnapshotVo;
import com.fortuneboot.service.fortune.FortuneCurrencyValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 家庭定存分享海报与电子存单轻量聚合快照组装器（PRD v2.1 §1 #7 & §2.6）。
 * <p>
 * 【工程约束 / 防误报】100% 保护 GraalVM native-image 编译兼容性：
 * 严禁使用 java.awt.*、javax.imageio.* 或任何服务端字体/位图渲染库；统一在一次批量读取中完成多币种折算、
 * 本金加权平均利率、币种/机构占比、到期日历分布与卡号尾号预脱敏。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DepositShareSnapshotAssembler {

    private static final DateTimeFormatter COMPACT_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter YEAR_MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final ApplicationScopeBo applicationScopeBo;

    public FortuneDepositShareSnapshotVo assemble(FortuneBookEntity book,
                                                  FortuneGroupEntity group,
                                                  List<FortuneDepositEntity> deposits,
                                                  Map<Long, List<FortuneDepositInstallmentEntity>> installmentsByDeposit,
                                                  Map<Long, List<FortuneDepositExtraEntity>> extrasByDeposit,
                                                  Map<Long, FortuneBillEntity> billMap,
                                                  Map<Long, FortuneAccountEntity> accountMap,
                                                  Map<Long, FortunePayeeEntity> payeeMap,
                                                  Map<Long, FortuneCategoryEntity> categoryMap,
                                                  LocalDate today) {
        String bookCurrency = StringUtils.defaultIfBlank(book.getDefaultCurrency(), "CNY").trim().toUpperCase();
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();

        BigDecimal totalPrincipalConverted = BigDecimal.ZERO;
        BigDecimal totalExpectedInterestConverted = BigDecimal.ZERO;
        BigDecimal totalReceivedInterestConverted = BigDecimal.ZERO;
        BigDecimal weightedRateNumerator = BigDecimal.ZERO;
        boolean fxIncomplete = false;
        int activeCount = 0;

        LocalDate earliestMaturity = null;
        String nextMaturityName = null;
        Long nextMaturityDays = null;

        Map<String, CurrencyAgg> currencyAggMap = new LinkedHashMap<>();
        Map<String, BankAgg> bankAggMap = new LinkedHashMap<>();
        Map<String, TimelineAgg> timelineAggMap = new TreeMap<>();
        List<FortuneDepositShareSnapshotVo.ShareDepositItemVo> itemVos = new ArrayList<>(deposits.size());

        for (FortuneDepositEntity d : deposits) {
            if (Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus())) {
                activeCount++;
                if (d.getMaturityDate() != null && !d.getMaturityDate().isBefore(today)) {
                    if (earliestMaturity == null || d.getMaturityDate().isBefore(earliestMaturity)) {
                        earliestMaturity = d.getMaturityDate();
                        nextMaturityName = d.getDepositName();
                        nextMaturityDays = ChronoUnit.DAYS.between(today, d.getMaturityDate());
                    }
                }
            }

            String ccy = StringUtils.defaultIfBlank(d.getCurrencyCode(), bookCurrency).trim().toUpperCase();
            BigDecimal principal = nvl(d.getPrincipal()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal expectedInterest = nvl(d.getTotalInterest()).setScale(2, RoundingMode.HALF_UP);
            List<FortuneDepositInstallmentEntity> instList =
                    installmentsByDeposit.getOrDefault(d.getDepositId(), List.of());
            List<FortuneDepositExtraEntity> extraList =
                    extrasByDeposit.getOrDefault(d.getDepositId(), List.of());
            BigDecimal receivedInterest = computeNetReceivedInterest(d, instList, extraList, billMap);

            BigDecimal convPrincipal = tryConvert(principal, ccy, bookCurrency, rateList);
            BigDecimal convExpected = tryConvert(expectedInterest, ccy, bookCurrency, rateList);
            BigDecimal convReceived = tryConvert(receivedInterest, ccy, bookCurrency, rateList);
            if (convPrincipal == null || convExpected == null || convReceived == null) {
                fxIncomplete = true;
                convPrincipal = BigDecimal.ZERO;
                convExpected = BigDecimal.ZERO;
                convReceived = BigDecimal.ZERO;
            }

            totalPrincipalConverted = totalPrincipalConverted.add(convPrincipal);
            totalExpectedInterestConverted = totalExpectedInterestConverted.add(convExpected);
            totalReceivedInterestConverted = totalReceivedInterestConverted.add(convReceived);
            weightedRateNumerator = weightedRateNumerator.add(convPrincipal.multiply(nvl(d.getAnnualRate())));

            CurrencyAgg cAgg = currencyAggMap.computeIfAbsent(ccy, k -> new CurrencyAgg());
            cAgg.count++;
            cAgg.principal = cAgg.principal.add(principal);
            cAgg.expectedInterest = cAgg.expectedInterest.add(expectedInterest);
            cAgg.receivedInterest = cAgg.receivedInterest.add(receivedInterest);
            cAgg.convertedPrincipal = cAgg.convertedPrincipal.add(convPrincipal);
            cAgg.rateNumerator = cAgg.rateNumerator.add(principal.multiply(nvl(d.getAnnualRate())));

            FortuneAccountEntity bankAcc = d.getBankAccountId() == null ? null : accountMap.get(d.getBankAccountId());
            FortunePayeeEntity payee = d.getPayeeId() == null ? null : payeeMap.get(d.getPayeeId());
            FortuneCategoryEntity cat = d.getInterestCategoryId() == null ? null : categoryMap.get(d.getInterestCategoryId());
            String institutionName = resolveInstitutionName(payee, bankAcc);

            BankAgg bAgg = bankAggMap.computeIfAbsent(institutionName, k -> new BankAgg());
            bAgg.count++;
            bAgg.convertedPrincipal = bAgg.convertedPrincipal.add(convPrincipal);

            if (d.getMaturityDate() != null) {
                String ym = d.getMaturityDate().format(YEAR_MONTH_FMT);
                TimelineAgg tAgg = timelineAggMap.computeIfAbsent(ym, k -> new TimelineAgg());
                tAgg.count++;
                tAgg.convertedPrincipal = tAgg.convertedPrincipal.add(convPrincipal);
                tAgg.convertedInterest = tAgg.convertedInterest.add(convExpected);
            }

            itemVos.add(buildItemVo(d, ccy, principal, convPrincipal, expectedInterest, receivedInterest,
                    instList, institutionName, bankAcc, cat, today));
        }

        final BigDecimal finalTotalPrincipal = totalPrincipalConverted;
        BigDecimal scaledTotalPrincipal = totalPrincipalConverted.setScale(2, RoundingMode.HALF_UP);
        BigDecimal scaledTotalExpected = totalExpectedInterestConverted.setScale(2, RoundingMode.HALF_UP);
        BigDecimal scaledTotalReceived = totalReceivedInterestConverted.setScale(2, RoundingMode.HALF_UP);
        BigDecimal weightedAvgRate = totalPrincipalConverted.compareTo(BigDecimal.ZERO) > 0
                ? weightedRateNumerator.divide(totalPrincipalConverted, DepositConstants.RATE_SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP);

        for (FortuneDepositShareSnapshotVo.ShareDepositItemVo item : itemVos) {
            item.setSharePercent(computePercent(item.getConvertedPrincipal(), totalPrincipalConverted));
        }

        List<FortuneDepositShareSnapshotVo.CurrencyBucketVo> currencyBreakdown = currencyAggMap.entrySet().stream()
                .map(entry -> {
                    CurrencyAgg agg = entry.getValue();
                    BigDecimal avgRate = agg.principal.compareTo(BigDecimal.ZERO) > 0
                            ? agg.rateNumerator.divide(agg.principal, DepositConstants.RATE_SCALE, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP);
                    return FortuneDepositShareSnapshotVo.CurrencyBucketVo.builder()
                            .currencyCode(entry.getKey())
                            .count(agg.count)
                            .totalPrincipal(agg.principal.setScale(2, RoundingMode.HALF_UP))
                            .totalExpectedInterest(agg.expectedInterest.setScale(2, RoundingMode.HALF_UP))
                            .totalReceivedInterest(agg.receivedInterest.setScale(2, RoundingMode.HALF_UP))
                            .convertedPrincipal(agg.convertedPrincipal.setScale(2, RoundingMode.HALF_UP))
                            .sharePercent(computePercent(agg.convertedPrincipal, finalTotalPrincipal))
                            .weightedAvgRate(avgRate)
                            .build();
                })
                .sorted(Comparator.comparing(FortuneDepositShareSnapshotVo.CurrencyBucketVo::getConvertedPrincipal).reversed())
                .toList();

        List<FortuneDepositShareSnapshotVo.BankBucketVo> bankBreakdown = bankAggMap.entrySet().stream()
                .map(entry -> FortuneDepositShareSnapshotVo.BankBucketVo.builder()
                        .institutionName(entry.getKey())
                        .count(entry.getValue().count)
                        .convertedPrincipal(entry.getValue().convertedPrincipal.setScale(2, RoundingMode.HALF_UP))
                        .sharePercent(computePercent(entry.getValue().convertedPrincipal, finalTotalPrincipal))
                        .build())
                .sorted(Comparator.comparing(FortuneDepositShareSnapshotVo.BankBucketVo::getConvertedPrincipal).reversed())
                .toList();

        List<FortuneDepositShareSnapshotVo.MaturityTimelineBucketVo> timeline = timelineAggMap.entrySet().stream()
                .map(entry -> FortuneDepositShareSnapshotVo.MaturityTimelineBucketVo.builder()
                        .yearMonth(entry.getKey())
                        .count(entry.getValue().count)
                        .convertedPrincipal(entry.getValue().convertedPrincipal.setScale(2, RoundingMode.HALF_UP))
                        .convertedInterest(entry.getValue().convertedInterest.setScale(2, RoundingMode.HALF_UP))
                        .build())
                .toList();

        return FortuneDepositShareSnapshotVo.builder()
                .bookId(book.getBookId())
                .bookName(book.getBookName())
                .bookCurrency(bookCurrency)
                .groupName(group != null ? group.getGroupName() : "")
                .generatedAt(LocalDateTime.now().withNano(0))
                .totalCount(deposits.size())
                .activeCount(activeCount)
                .totalPrincipalConverted(scaledTotalPrincipal)
                .totalExpectedInterestConverted(scaledTotalExpected)
                .totalReceivedInterestConverted(scaledTotalReceived)
                .totalMaturityAmountConverted(scaledTotalPrincipal.add(scaledTotalExpected).setScale(2, RoundingMode.HALF_UP))
                .weightedAvgAnnualRate(weightedAvgRate)
                .earliestMaturityDate(earliestMaturity)
                .nextMaturityDepositName(nextMaturityName)
                .nextMaturityDays(nextMaturityDays)
                .fxConversionIncomplete(fxIncomplete)
                .currencyBreakdown(currencyBreakdown)
                .bankBreakdown(bankBreakdown)
                .maturityTimeline(timeline)
                .items(itemVos)
                .build();
    }

    static BigDecimal computeNetReceivedInterest(FortuneDepositEntity deposit,
                                                 List<FortuneDepositInstallmentEntity> installments,
                                                 List<FortuneDepositExtraEntity> extras,
                                                 Map<Long, FortuneBillEntity> billMap) {
        BigDecimal sum = BigDecimal.ZERO;
        for (FortuneDepositInstallmentEntity inst : installments) {
            if (Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), inst.getStatus())) {
                FortuneBillEntity bill = inst.getInterestBillId() == null ? null : billMap.get(inst.getInterestBillId());
                BigDecimal amt = (bill != null && !Boolean.TRUE.equals(bill.getRecycleBin()) && bill.getAmount() != null)
                        ? bill.getAmount()
                        : nvl(inst.getInterestAmount());
                sum = sum.add(amt);
            } else if (Objects.equals(DepositInstallmentStatusEnum.HISTORICAL_SETTLED.getValue(), inst.getStatus())) {
                sum = sum.add(nvl(inst.getInterestAmount()));
            }
        }
        for (FortuneDepositExtraEntity extra : extras) {
            FortuneBillEntity bill = extra.getBillId() == null ? null : billMap.get(extra.getBillId());
            BigDecimal amt = (bill != null && !Boolean.TRUE.equals(bill.getRecycleBin()) && bill.getAmount() != null)
                    ? bill.getAmount()
                    : nvl(extra.getAmount());
            sum = sum.add(amt);
        }
        if (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), deposit.getStatus())) {
            if (deposit.getEarlyInterestBillId() != null) {
                FortuneBillEntity settleBill = billMap.get(deposit.getEarlyInterestBillId());
                if (settleBill != null && !Boolean.TRUE.equals(settleBill.getRecycleBin()) && settleBill.getAmount() != null) {
                    sum = sum.add(settleBill.getAmount());
                }
            } else if (deposit.getRecoveredInterest() != null && deposit.getRecoveredInterest().compareTo(BigDecimal.ZERO) > 0) {
                sum = sum.subtract(deposit.getRecoveredInterest());
            }
        }
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    private FortuneDepositShareSnapshotVo.ShareDepositItemVo buildItemVo(
            FortuneDepositEntity d,
            String ccy,
            BigDecimal principal,
            BigDecimal convPrincipal,
            BigDecimal expectedInterest,
            BigDecimal receivedInterest,
            List<FortuneDepositInstallmentEntity> instList,
            String institutionName,
            FortuneAccountEntity bankAcc,
            FortuneCategoryEntity cat,
            LocalDate today) {
        LocalDate start = d.getStartDate();
        LocalDate maturity = d.getMaturityDate();
        long totalSpan = (start != null && maturity != null) ? Math.max(1L, ChronoUnit.DAYS.between(start, maturity)) : 1L;
        LocalDate effectiveCursor = Objects.equals(DepositStatusEnum.MATURED.getValue(), d.getStatus()) && maturity != null
                ? maturity
                : (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), d.getStatus()) && d.getEarlyWithdrawDate() != null
                ? d.getEarlyWithdrawDate()
                : today);
        long heldDays = start == null ? 0L : Math.max(0L, ChronoUnit.DAYS.between(start, effectiveCursor));
        long remainingDays = (maturity == null || !Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus()))
                ? 0L
                : Math.max(0L, ChronoUnit.DAYS.between(today, maturity));
        BigDecimal progress = Objects.equals(DepositStatusEnum.MATURED.getValue(), d.getStatus())
                ? new BigDecimal("100.00")
                : BigDecimal.valueOf(Math.min(totalSpan, heldDays))
                .multiply(new BigDecimal("100"))
                .divide(BigDecimal.valueOf(totalSpan), 2, RoundingMode.HALF_UP);

        int confirmedCount = 0;
        LocalDate nextDue = null;
        List<FortuneDepositShareSnapshotVo.ShareInstallmentItemVo> shareInstList = new ArrayList<>(instList.size());
        for (FortuneDepositInstallmentEntity inst : instList) {
            if (Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), inst.getStatus())
                    || Objects.equals(DepositInstallmentStatusEnum.HISTORICAL_SETTLED.getValue(), inst.getStatus())) {
                confirmedCount++;
            } else if (Objects.equals(DepositInstallmentStatusEnum.PENDING.getValue(), inst.getStatus()) && nextDue == null) {
                nextDue = inst.getDueDate();
            }
            shareInstList.add(FortuneDepositShareSnapshotVo.ShareInstallmentItemVo.builder()
                    .seq(inst.getSeq())
                    .periodStart(inst.getPeriodStart())
                    .dueDate(inst.getDueDate())
                    .days(inst.getDays())
                    .interestAmount(nvl(inst.getInterestAmount()).setScale(2, RoundingMode.HALF_UP))
                    .principalAmount(nvl(inst.getPrincipalAmount()).setScale(2, RoundingMode.HALF_UP))
                    .status(inst.getStatus())
                    .statusDesc(safeInstallmentStatusDesc(inst.getStatus()))
                    .build());
        }

        String rawCardNo = bankAcc != null ? StringUtils.trimToNull(bankAcc.getCardNo()) : null;
        String tail4 = extractTail4(rawCardNo);
        String datePart = start != null ? start.format(COMPACT_DATE) : today.format(COMPACT_DATE);
        String certNo = String.format("FB-CD-%s-%04d", datePart, (d.getDepositId() == null ? 0L : d.getDepositId() % 10000L));

        DepositStatusEnum statusEnum = safeDepositStatus(d.getStatus());
        DepositDayCountEnum dayCountEnum = DepositDayCountEnum.resolveOrDefault(d.getDayCountType(), ccy);
        DepositFundingModeEnum fundingEnum = DepositFundingModeEnum.resolveOrDefault(d.getFundingMode());
        DepositInterestTypeEnum intTypeEnum = DepositInterestTypeEnum.getEnumByValue(
                d.getInterestType() == null ? 1 : d.getInterestType());
        String payFreqDesc = d.getPayFrequency() == null ? ""
                : DepositPayFrequencyEnum.getEnumByValue(d.getPayFrequency()).getDescription();

        return FortuneDepositShareSnapshotVo.ShareDepositItemVo.builder()
                .depositId(d.getDepositId())
                .certificateNo(certNo)
                .depositName(d.getDepositName())
                .status(d.getStatus())
                .statusDesc(statusEnum.getDescription())
                .currencyCode(ccy)
                .principal(principal)
                .convertedPrincipal(convPrincipal.setScale(2, RoundingMode.HALF_UP))
                .annualRate(nvl(d.getAnnualRate()).setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP))
                .dayCountType(dayCountEnum.getValue())
                .dayCountTypeDesc(dayCountEnum.getDescription())
                .fundingMode(fundingEnum.getValue())
                .fundingModeDesc(fundingEnum.getDescription())
                .interestType(intTypeEnum.getValue())
                .interestTypeDesc(intTypeEnum.getDescription())
                .payFrequencyDesc(payFreqDesc)
                .termMonths(d.getTermMonths())
                .startDate(start)
                .maturityDate(maturity)
                .heldDays(heldDays)
                .remainingDays(remainingDays)
                .progressPercent(progress)
                .totalInterest(expectedInterest)
                .receivedInterest(receivedInterest)
                .maturityTotalAmount(principal.add(expectedInterest).setScale(2, RoundingMode.HALF_UP))
                .institutionName(institutionName)
                .bankAccountName(bankAcc != null ? bankAcc.getAccountName() : "")
                .bankCardTail4(tail4)
                .bankCardNoFull(rawCardNo)
                .interestCategoryName(cat != null ? cat.getCategoryName() : DepositConstants.INTEREST_CATEGORY_NAME)
                .installmentCount(d.getInstallmentCount())
                .confirmedInstallmentCount(confirmedCount)
                .nextDueDate(nextDue)
                .remark(d.getRemark())
                .installments(shareInstList)
                .build();
    }

    private BigDecimal tryConvert(BigDecimal amount,
                                  String sourceCurrency,
                                  String targetCurrency,
                                  List<CurrencyTemplateBo> rateList) {
        try {
            return FortuneCurrencyValidator.convertCurrency(amount, sourceCurrency, targetCurrency, rateList);
        } catch (ApiException ex) {
            if (Objects.equals(ex.getErrorCode(), ErrorCode.Business.APR_NOT_FOUND)
                    || Objects.equals(ex.getErrorCode(), ErrorCode.Business.INVALID_EXCHANGE_RATE)) {
                log.warn("[存单多币种快照隔离] 缺少汇率模板，已标记 fxConversionIncomplete: {} -> {}",
                        sourceCurrency, targetCurrency);
                return null;
            }
            throw ex;
        }
    }

    private static String resolveInstitutionName(FortunePayeeEntity payee, FortuneAccountEntity bankAcc) {
        if (payee != null && StringUtils.isNotBlank(payee.getPayeeName())) {
            return payee.getPayeeName().trim();
        }
        if (bankAcc != null && StringUtils.isNotBlank(bankAcc.getAccountName())) {
            String accName = bankAcc.getAccountName().trim();
            int idx = accName.indexOf('（');
            if (idx < 0) {
                idx = accName.indexOf('(');
            }
            return idx > 0 ? accName.substring(0, idx).trim() : accName;
        }
        return "银行储蓄";
    }

    private static String extractTail4(String cardNo) {
        if (StringUtils.isBlank(cardNo)) {
            return null;
        }
        String digits = cardNo.replaceAll("\\s+", "");
        return digits.length() <= 4 ? digits : digits.substring(digits.length() - 4);
    }

    private static BigDecimal computePercent(BigDecimal part, BigDecimal total) {
        if (part == null || total == null || total.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return part.multiply(new BigDecimal("100"))
                .divide(total, 2, RoundingMode.HALF_UP);
    }

    private static DepositStatusEnum safeDepositStatus(Integer status) {
        try {
            return DepositStatusEnum.getEnumByValue(status);
        } catch (Exception ex) {
            return DepositStatusEnum.ACTIVE;
        }
    }

    private static String safeInstallmentStatusDesc(Integer status) {
        try {
            return DepositInstallmentStatusEnum.getEnumByValue(status).getDescription();
        } catch (Exception ex) {
            return "";
        }
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static class CurrencyAgg {
        int count = 0;
        BigDecimal principal = BigDecimal.ZERO;
        BigDecimal expectedInterest = BigDecimal.ZERO;
        BigDecimal receivedInterest = BigDecimal.ZERO;
        BigDecimal convertedPrincipal = BigDecimal.ZERO;
        BigDecimal rateNumerator = BigDecimal.ZERO;
    }

    private static class BankAgg {
        int count = 0;
        BigDecimal convertedPrincipal = BigDecimal.ZERO;
    }

    private static class TimelineAgg {
        int count = 0;
        BigDecimal convertedPrincipal = BigDecimal.ZERO;
        BigDecimal convertedInterest = BigDecimal.ZERO;
    }
}
