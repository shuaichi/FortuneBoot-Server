package com.fortuneboot.service.fortune.deposit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositBillRoleEnum;
import com.fortuneboot.common.enums.fortune.DepositDayCountEnum;
import com.fortuneboot.common.enums.fortune.DepositFundingModeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositReminderTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositRemoveInstallmentCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.dto.fortune.deposit.EarlyWithdrawCalculation;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositShareSnapshotQuery;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawPreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositListVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositMachineExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositOverviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositShareSnapshotVo;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositExtraRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositInstallmentRepo;
import com.fortuneboot.repository.fortune.deposit.FortuneDepositRepo;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneCurrencyValidator;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 固定存款（存单）全生命周期应用服务（PRD v2.1）。
 * <p>
 * 核心架构不变量：
 * 1. 总账-子账本（GL + Sub-Ledger）：按 (groupId, currencyCode) 懒加载复用唯一托管总账账户「固定存款（{currencyCode}）」（AccountType=5），
 *    任意时刻总账余额恒等于该分组同币种存续中存单本金之和；
 * 2. 全局锁序（事务外预读 groupId -> 事务首句 lockGroup(groupId) -> 存单/分期 CAS -> 账单策略管线调账），消除 MySQL RR 陈旧快照与 AB-BA 死锁；
 * 3. 双入账模式：新购划转（TRANSFER）与存量补录（ADJUST + 显式调增 DepositGL 余额，零储蓄卡扣减）；
 * 4. 7 类显式派生流水角色全部经由 FortuneBillService 标准策略管线落账，原生打通多币种 bookConvertedAmount 折算、分类/机构统计与账本修订水位自增。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneDepositService {

    private final FortuneDepositRepo depositRepo;
    private final FortuneDepositInstallmentRepo installmentRepo;
    private final FortuneDepositExtraRepo extraRepo;
    private final FortuneBookRepo bookRepo;
    private final FortuneGroupRepo groupRepo;
    private final FortuneAccountRepo accountRepo;
    private final FortuneBillRepo billRepo;
    private final FortunePayeeRepo payeeRepo;
    private final FortuneCategoryRepo categoryRepo;
    private final FortuneFileRepo fileRepo;
    private final FortuneBillService billService;
    private final FinanceOrderScopeLock scopeLock;
    private final DepositScheduleCalculator scheduleCalculator;
    private final DepositEarlyWithdrawCalculator earlyWithdrawCalculator;
    private final DepositInterestCategoryResolver interestCategoryResolver;
    private final DepositShareSnapshotAssembler shareSnapshotAssembler;
    private final ApplicationScopeBo applicationScopeBo;
    private final TransactionTemplate transactionTemplate;

    // ==================== 1. 只读查询、预览与分享快照 ====================

    public DepositSchedulePreviewVo previewSchedule(DepositPreviewScheduleCommand command) {
        FortuneBookEntity book = requireBook(command.getBookId());
        String currencyCode = StringUtils.defaultIfBlank(book.getDefaultCurrency(), "CNY").trim().toUpperCase(Locale.ROOT);
        if (command.getBankAccountId() != null) {
            FortuneAccountEntity bankAcc = accountRepo.getById(command.getBankAccountId());
            if (bankAcc != null && Objects.equals(bankAcc.getGroupId(), book.getGroupId())
                    && StringUtils.isNotBlank(bankAcc.getCurrencyCode())) {
                currencyCode = bankAcc.getCurrencyCode().trim().toUpperCase(Locale.ROOT);
            }
        }
        DepositSchedulePlan plan = scheduleCalculator.calculate(DepositScheduleCommand.builder()
                .principal(command.getPrincipal())
                .annualRate(command.getAnnualRate())
                .startDate(command.getStartDate())
                .termMonths(command.getTermMonths())
                .interestType(command.getInterestType())
                .payFrequency(command.getPayFrequency())
                .payDay(command.getPayDay())
                .dayCountType(command.getDayCountType())
                .currencyCode(currencyCode)
                .fundingMode(command.getFundingMode())
                .markHistoricalInstallmentsSettled(command.getMarkHistoricalInstallmentsSettled())
                .valuationToday(LocalDate.now())
                .build());

        return DepositSchedulePreviewVo.builder()
                .maturityDate(plan.getMaturityDate())
                .currencyCode(currencyCode)
                .dayCountType(plan.getDayCountType())
                .dayCountTypeDesc(plan.getDayCountTypeDesc())
                .totalInterest(plan.getTotalInterest())
                .installmentCount(plan.getInstallmentCount())
                .installments(plan.getInstallments())
                .build();
    }

    public FortuneDepositOverviewVo overview(Long bookId) {
        FortuneBookEntity book = requireBook(bookId);
        String bookCurrency = StringUtils.defaultIfBlank(book.getDefaultCurrency(), "CNY").trim().toUpperCase(Locale.ROOT);
        List<FortuneDepositEntity> deposits = depositRepo.listByBookId(bookId);
        if (deposits.isEmpty()) {
            return FortuneDepositOverviewVo.builder()
                    .bookId(bookId)
                    .bookCurrency(bookCurrency)
                    .activeCount(0)
                    .maturedCount(0)
                    .earlyWithdrawnCount(0)
                    .activePrincipalConverted(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .expectedActiveInterestConverted(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .receivedInterestConverted(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .weightedAvgAnnualRate(BigDecimal.ZERO.setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP))
                    .upcoming30dMaturityCount(0)
                    .upcoming30dMaturityAmountConverted(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .fxConversionIncomplete(Boolean.FALSE)
                    .currencyBreakdown(List.of())
                    .build();
        }

        BatchRelatedContext batch = loadBatchRelatedContext(deposits, false);
        List<CurrencyTemplateBo> rateList = applicationScopeBo.getCurrencyTemplateBoList();
        LocalDate today = LocalDate.now();
        LocalDate window30d = today.plusDays(30);

        int activeCount = 0;
        int maturedCount = 0;
        int earlyCount = 0;
        int upcoming30dCount = 0;
        boolean fxIncomplete = false;

        BigDecimal activePrincipalConv = BigDecimal.ZERO;
        BigDecimal expectedActiveIntConv = BigDecimal.ZERO;
        BigDecimal receivedIntConv = BigDecimal.ZERO;
        BigDecimal weightedRateNum = BigDecimal.ZERO;
        BigDecimal upcoming30dConv = BigDecimal.ZERO;

        Map<String, OverviewCurrencyAgg> ccyMap = new LinkedHashMap<>();

        for (FortuneDepositEntity d : deposits) {
            String ccy = StringUtils.defaultIfBlank(d.getCurrencyCode(), bookCurrency).trim().toUpperCase(Locale.ROOT);
            BigDecimal principal = nvl(d.getPrincipal());
            BigDecimal totalInt = nvl(d.getTotalInterest());
            List<FortuneDepositInstallmentEntity> insts = batch.installmentsByDeposit.getOrDefault(d.getDepositId(), List.of());
            List<FortuneDepositExtraEntity> extras = batch.extrasByDeposit.getOrDefault(d.getDepositId(), List.of());
            BigDecimal received = DepositShareSnapshotAssembler.computeNetReceivedInterest(d, insts, extras, batch.billEntityMap);

            BigDecimal convReceived = tryConvertQuietly(received, ccy, bookCurrency, rateList);
            if (convReceived == null) {
                fxIncomplete = true;
            } else {
                receivedIntConv = receivedIntConv.add(convReceived);
            }

            if (Objects.equals(DepositStatusEnum.MATURED.getValue(), d.getStatus())) {
                maturedCount++;
            } else if (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), d.getStatus())) {
                earlyCount++;
            } else {
                activeCount++;
                OverviewCurrencyAgg agg = ccyMap.computeIfAbsent(ccy, k -> new OverviewCurrencyAgg());
                agg.activeCount++;
                agg.principal = agg.principal.add(principal);
                agg.expectedInterest = agg.expectedInterest.add(totalInt);
                agg.rateNumerator = agg.rateNumerator.add(principal.multiply(nvl(d.getAnnualRate())));

                BigDecimal convP = tryConvertQuietly(principal, ccy, bookCurrency, rateList);
                BigDecimal convExp = tryConvertQuietly(totalInt, ccy, bookCurrency, rateList);
                if (convP == null || convExp == null) {
                    fxIncomplete = true;
                } else {
                    activePrincipalConv = activePrincipalConv.add(convP);
                    expectedActiveIntConv = expectedActiveIntConv.add(convExp);
                    weightedRateNum = weightedRateNum.add(convP.multiply(nvl(d.getAnnualRate())));

                    if (d.getMaturityDate() != null
                            && !d.getMaturityDate().isBefore(today)
                            && !d.getMaturityDate().isAfter(window30d)) {
                        upcoming30dCount++;
                        BigDecimal finalInstInterest = insts.isEmpty()
                                ? totalInt
                                : nvl(insts.get(insts.size() - 1).getInterestAmount());
                        BigDecimal convFinalInt = tryConvertQuietly(finalInstInterest, ccy, bookCurrency, rateList);
                        upcoming30dConv = upcoming30dConv.add(convP).add(convFinalInt != null ? convFinalInt : BigDecimal.ZERO);
                    }
                }
            }
        }

        BigDecimal weightedRate = activePrincipalConv.compareTo(BigDecimal.ZERO) > 0
                ? weightedRateNum.divide(activePrincipalConv, DepositConstants.RATE_SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP);

        List<FortuneDepositOverviewVo.CurrencySummaryVo> breakdown = ccyMap.entrySet().stream()
                .map(entry -> {
                    OverviewCurrencyAgg a = entry.getValue();
                    BigDecimal avg = a.principal.compareTo(BigDecimal.ZERO) > 0
                            ? a.rateNumerator.divide(a.principal, DepositConstants.RATE_SCALE, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP);
                    return FortuneDepositOverviewVo.CurrencySummaryVo.builder()
                            .currencyCode(entry.getKey())
                            .activeCount(a.activeCount)
                            .activePrincipal(a.principal.setScale(2, RoundingMode.HALF_UP))
                            .expectedInterest(a.expectedInterest.setScale(2, RoundingMode.HALF_UP))
                            .weightedAvgRate(avg)
                            .build();
                })
                .toList();

        return FortuneDepositOverviewVo.builder()
                .bookId(bookId)
                .bookCurrency(bookCurrency)
                .activeCount(activeCount)
                .maturedCount(maturedCount)
                .earlyWithdrawnCount(earlyCount)
                .activePrincipalConverted(activePrincipalConv.setScale(2, RoundingMode.HALF_UP))
                .expectedActiveInterestConverted(expectedActiveIntConv.setScale(2, RoundingMode.HALF_UP))
                .receivedInterestConverted(receivedIntConv.setScale(2, RoundingMode.HALF_UP))
                .weightedAvgAnnualRate(weightedRate)
                .upcoming30dMaturityCount(upcoming30dCount)
                .upcoming30dMaturityAmountConverted(upcoming30dConv.setScale(2, RoundingMode.HALF_UP))
                .fxConversionIncomplete(fxIncomplete)
                .currencyBreakdown(breakdown)
                .build();
    }

    public List<FortuneDepositReminderVo> reminders(Long bookId) {
        FortuneBookEntity book = requireBook(bookId);
        LocalDate today = LocalDate.now();
        LocalDate windowLimit = today.plusDays(DepositConstants.CONFIRM_WINDOW_DAYS);
        List<FortuneDepositInstallmentEntity> dueInstallments = installmentRepo.listPendingWithinWindow(bookId, windowLimit);
        if (dueInstallments.isEmpty()) {
            return List.of();
        }

        Set<Long> depositIds = dueInstallments.stream()
                .map(FortuneDepositInstallmentEntity::getDepositId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FortuneDepositEntity> depositMap = depositRepo.listByIds(depositIds).stream()
                .filter(d -> Objects.equals(bookId, d.getBookId()))
                .filter(d -> Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus()))
                .collect(Collectors.toMap(FortuneDepositEntity::getDepositId, Function.identity()));
        if (depositMap.isEmpty()) {
            return List.of();
        }

        Set<Long> accIds = depositMap.values().stream()
                .map(FortuneDepositEntity::getBankAccountId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FortuneAccountEntity> accMap = accIds.isEmpty() ? Map.of()
                : accountRepo.listByIds(accIds).stream()
                .collect(Collectors.toMap(FortuneAccountEntity::getAccountId, Function.identity()));

        Set<Long> payeeIds = depositMap.values().stream()
                .map(FortuneDepositEntity::getPayeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, FortunePayeeEntity> payeeMap = payeeIds.isEmpty() ? Map.of()
                : payeeRepo.listByIds(payeeIds).stream()
                .collect(Collectors.toMap(FortunePayeeEntity::getPayeeId, Function.identity()));

        String fallbackCcy = StringUtils.defaultIfBlank(book.getDefaultCurrency(), "CNY").trim().toUpperCase(Locale.ROOT);
        List<FortuneDepositReminderVo> result = new ArrayList<>();

        for (FortuneDepositInstallmentEntity inst : dueInstallments) {
            FortuneDepositEntity dep = depositMap.get(inst.getDepositId());
            if (dep == null) {
                continue;
            }
            String ccy = StringUtils.defaultIfBlank(dep.getCurrencyCode(), fallbackCcy).trim().toUpperCase(Locale.ROOT);
            BigDecimal interestAmt = nvl(inst.getInterestAmount()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal principalAmt = nvl(inst.getPrincipalAmount()).setScale(2, RoundingMode.HALF_UP);
            boolean hasPrincipal = principalAmt.compareTo(BigDecimal.ZERO) > 0;
            boolean isOneTime = Objects.equals(DepositInterestTypeEnum.MATURITY_ONCE.getValue(), dep.getInterestType());

            DepositReminderTypeEnum typeEnum = !hasPrincipal
                    ? DepositReminderTypeEnum.INTEREST_ONLY
                    : (isOneTime ? DepositReminderTypeEnum.ONE_TIME_MATURITY : DepositReminderTypeEnum.PERIODIC_MATURITY);

            long diff = inst.getDueDate() == null ? 0L : ChronoUnit.DAYS.between(today, inst.getDueDate());
            long earlyDays = Math.max(0L, diff);
            long overdueDays = Math.max(0L, -diff);

            String text;
            if (earlyDays > 0) {
                text = switch (typeEnum) {
                    case INTEREST_ONLY -> String.format(DepositConstants.REMINDER_INTEREST_EARLY_TEXT,
                            dep.getDepositName(), ccy, interestAmt.toPlainString(), earlyDays);
                    case PERIODIC_MATURITY -> String.format(DepositConstants.REMINDER_MATURITY_EARLY_TEXT,
                            dep.getDepositName(), earlyDays, ccy, principalAmt.toPlainString(), interestAmt.toPlainString());
                    case ONE_TIME_MATURITY -> String.format(DepositConstants.REMINDER_ONE_TIME_EARLY_TEXT,
                            dep.getDepositName(), earlyDays, ccy, principalAmt.toPlainString(), interestAmt.toPlainString());
                };
            } else {
                text = switch (typeEnum) {
                    case INTEREST_ONLY -> String.format(DepositConstants.REMINDER_INTEREST_TEXT,
                            dep.getDepositName(), ccy, interestAmt.toPlainString());
                    case PERIODIC_MATURITY -> String.format(DepositConstants.REMINDER_MATURITY_TEXT,
                            dep.getDepositName(), ccy, principalAmt.toPlainString(), interestAmt.toPlainString());
                    case ONE_TIME_MATURITY -> String.format(DepositConstants.REMINDER_ONE_TIME_TEXT,
                            dep.getDepositName(), ccy, principalAmt.toPlainString(), interestAmt.toPlainString());
                };
            }

            FortuneAccountEntity bankAcc = dep.getBankAccountId() == null ? null : accMap.get(dep.getBankAccountId());
            FortunePayeeEntity payee = dep.getPayeeId() == null ? null : payeeMap.get(dep.getPayeeId());

            result.add(FortuneDepositReminderVo.builder()
                    .depositId(dep.getDepositId())
                    .installmentId(inst.getInstallmentId())
                    .depositName(dep.getDepositName())
                    .currencyCode(ccy)
                    .payeeName(payee != null ? payee.getPayeeName() : null)
                    .bankAccountName(bankAcc != null ? bankAcc.getAccountName() : null)
                    .seq(inst.getSeq())
                    .dueDate(inst.getDueDate())
                    .earlyDays(earlyDays)
                    .overdueDays(overdueDays)
                    .interestAmount(interestAmt)
                    .principalAmount(principalAmt)
                    .reminderType(typeEnum.getValue())
                    .reminderTypeDesc(typeEnum.getDescription())
                    .reminderText(text)
                    .build());
        }
        return result;
    }

    public PageDTO<FortuneDepositListVo> getPage(FortuneDepositQuery query) {
        requireBook(query.getBookId());
        IPage<FortuneDepositEntity> page = depositRepo.page(query.toPage(), query.addQueryCondition());
        List<FortuneDepositEntity> records = page.getRecords();
        if (CollectionUtils.isEmpty(records)) {
            return new PageDTO<>(List.of(), page.getTotal());
        }
        BatchRelatedContext batch = loadBatchRelatedContext(records, false);
        List<FortuneDepositListVo> vos = records.stream()
                .map(d -> assembleListVo(d, batch))
                .toList();
        return new PageDTO<>(vos, page.getTotal());
    }

    public FortuneDepositDetailVo detail(Long bookId, Long depositId) {
        requireBook(bookId);
        FortuneDepositEntity deposit = requireDeposit(bookId, depositId);
        BatchRelatedContext batch = loadBatchRelatedContext(List.of(deposit), true);
        return assembleDetailVo(deposit, batch);
    }

    public FortuneDepositShareSnapshotVo shareSnapshot(FortuneDepositShareSnapshotQuery query) {
        FortuneBookEntity book = requireBook(query.getBookId());
        FortuneGroupEntity group = groupRepo.getById(book.getGroupId());

        LambdaQueryWrapper<FortuneDepositEntity> wrapper = new LambdaQueryWrapper<FortuneDepositEntity>()
                .eq(FortuneDepositEntity::getBookId, query.getBookId());
        if (CollectionUtils.isNotEmpty(query.getDepositIds())) {
            List<Long> distinctIds = query.getDepositIds().stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            wrapper.in(FortuneDepositEntity::getDepositId, distinctIds);
        } else if (query.getStatus() == null) {
            wrapper.eq(FortuneDepositEntity::getStatus, DepositStatusEnum.ACTIVE.getValue());
        } else if (query.getStatus() > 0) {
            wrapper.eq(FortuneDepositEntity::getStatus, query.getStatus());
        }
        wrapper.orderByAsc(FortuneDepositEntity::getMaturityDate)
                .orderByAsc(FortuneDepositEntity::getDepositId);

        List<FortuneDepositEntity> deposits = depositRepo.list(wrapper);
        BatchRelatedContext batch = loadBatchRelatedContext(deposits, false);

        return shareSnapshotAssembler.assemble(
                book,
                group,
                deposits,
                batch.installmentsByDeposit,
                batch.extrasByDeposit,
                batch.billEntityMap,
                batch.accountMap,
                batch.payeeMap,
                batch.categoryMap,
                LocalDate.now());
    }

    // ==================== 2. 建单、分级编辑与作废 ====================

    public FortuneDepositDetailVo add(FortuneDepositAddCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        String normalizedReqId = StringUtils.trimToNull(command.getRequestId());
        String requestHash = normalizedReqId == null ? null : computeAddRequestHash(command);

        if (normalizedReqId != null) {
            FortuneDepositEntity preExisting = depositRepo.getByBookAndRequestIdIncludeDeleted(
                    command.getBookId(), normalizedReqId);
            if (preExisting != null) {
                if (!Boolean.TRUE.equals(preExisting.getDeleted())
                        && Objects.equals(preExisting.getRequestHash(), requestHash)) {
                    return detail(command.getBookId(), preExisting.getDepositId());
                }
                throw new ApiException(ErrorCode.Business.DEPOSIT_REQUEST_CONFLICT);
            }
        }

        try {
            Long createdId = executeInLockedGroup(preBook.getGroupId(), () -> {
                FortuneBookEntity book = requireUsableBook(command.getBookId());
                if (normalizedReqId != null) {
                    FortuneDepositEntity inLockExisting = depositRepo.getByBookAndRequestIdIncludeDeleted(
                            command.getBookId(), normalizedReqId);
                    if (inLockExisting != null) {
                        if (!Boolean.TRUE.equals(inLockExisting.getDeleted())
                                && Objects.equals(inLockExisting.getRequestHash(), requestHash)) {
                            return inLockExisting.getDepositId();
                        }
                        throw new ApiException(ErrorCode.Business.DEPOSIT_REQUEST_CONFLICT);
                    }
                }

                DepositFundingModeEnum fundingMode = parseFundingMode(command.getFundingMode());
                FortuneAccountEntity bankAcc = validateAndLoadBankAccount(book.getGroupId(), command.getBankAccountId(), fundingMode);
                String currencyCode = FortuneCurrencyValidator.normalizeAndValidate(bankAcc.getCurrencyCode(), applicationScopeBo);
                validateOptionalPayee(book.getBookId(), command.getPayeeId());
                Long categoryId = interestCategoryResolver.validateExplicitOrResolveDefault(
                        book.getBookId(), command.getInterestCategoryId());

                DepositSchedulePlan plan = scheduleCalculator.calculate(DepositScheduleCommand.builder()
                        .principal(command.getPrincipal())
                        .annualRate(command.getAnnualRate())
                        .startDate(command.getStartDate())
                        .termMonths(command.getTermMonths())
                        .interestType(command.getInterestType())
                        .payFrequency(command.getPayFrequency())
                        .payDay(command.getPayDay())
                        .dayCountType(command.getDayCountType())
                        .currencyCode(currencyCode)
                        .fundingMode(fundingMode.getValue())
                        .markHistoricalInstallmentsSettled(command.getMarkHistoricalInstallmentsSettled())
                        .valuationToday(LocalDate.now())
                        .build());

                FortuneAccountEntity depositGlAccount = getOrCreateManagedDepositGlAccountInLockedGroup(
                        book.getGroupId(), currencyCode);

                String depositName = resolveDepositName(command.getDepositName(), command.getStartDate());
                BigDecimal scaledPrincipal = command.getPrincipal().setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
                BigDecimal scaledRate = command.getAnnualRate().setScale(DepositConstants.RATE_SCALE, DepositConstants.ROUNDING);

                FortuneDepositEntity deposit = new FortuneDepositEntity();
                deposit.setBookId(book.getBookId());
                deposit.setGroupId(book.getGroupId());
                deposit.setDepositName(depositName);
                deposit.setRequestId(normalizedReqId);
                deposit.setRequestHash(requestHash);
                deposit.setAccountId(depositGlAccount.getAccountId());
                deposit.setBankAccountId(bankAcc.getAccountId());
                deposit.setPayeeId(command.getPayeeId());
                deposit.setInterestCategoryId(categoryId);
                deposit.setFundingMode(fundingMode.getValue());
                deposit.setDayCountType(plan.getDayCountType());
                deposit.setPrincipal(scaledPrincipal);
                deposit.setAnnualRate(scaledRate);
                deposit.setStartDate(command.getStartDate());
                deposit.setMaturityDate(plan.getMaturityDate());
                deposit.setTermMonths(command.getTermMonths());
                deposit.setInterestType(command.getInterestType());
                deposit.setPayFrequency(Objects.equals(DepositInterestTypeEnum.PERIODIC.getValue(), command.getInterestType())
                        ? command.getPayFrequency() : null);
                deposit.setPayDay(Objects.equals(DepositInterestTypeEnum.PERIODIC.getValue(), command.getInterestType())
                        ? (command.getPayDay() != null ? command.getPayDay() : command.getStartDate().getDayOfMonth()) : null);
                deposit.setStatus(DepositStatusEnum.ACTIVE.getValue());
                deposit.setInstallmentCount(plan.getInstallmentCount());
                deposit.setTotalInterest(plan.getTotalInterest());
                deposit.setCurrencyCode(currencyCode);
                deposit.setRemark(StringUtils.trimToEmpty(command.getRemark()));
                depositRepo.save(deposit);

                Long principalBillId = createPrincipalEntryBillInLockedGroup(
                        deposit, bankAcc, depositGlAccount, fundingMode);
                deposit.setPrincipalInBillId(principalBillId);
                depositRepo.updateById(deposit);

                persistInstallmentPlan(deposit, plan);
                return deposit.getDepositId();
            });
            return detail(command.getBookId(), createdId);
        } catch (DuplicateKeyException dupEx) {
            if (normalizedReqId != null) {
                FortuneDepositEntity raced = depositRepo.getByBookAndRequestIdIncludeDeleted(
                        command.getBookId(), normalizedReqId);
                if (raced != null && !Boolean.TRUE.equals(raced.getDeleted())
                        && Objects.equals(raced.getRequestHash(), requestHash)) {
                    return detail(command.getBookId(), raced.getDepositId());
                }
            }
            throw new ApiException(ErrorCode.Business.DEPOSIT_REQUEST_CONFLICT);
        }
    }

    public FortuneDepositDetailVo modify(FortuneDepositModifyCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            List<FortuneDepositInstallmentEntity> existingInsts = installmentRepo.listByDepositId(deposit.getDepositId());
            List<FortuneDepositExtraEntity> existingExtras = extraRepo.listByDepositId(deposit.getDepositId());

            boolean isClean = isCleanDeposit(deposit, existingInsts, existingExtras);

            if (!isClean) {
                // Tier-2 锁定模式：仅允许修改名称、收益分类、发卡机构与备注；若触碰任一财务计息参数则抛 33015
                if (hasFinancialParamChange(deposit, command)) {
                    throw new ApiException(ErrorCode.Business.DEPOSIT_PARAMS_LOCKED);
                }
                if (StringUtils.isNotBlank(command.getDepositName())) {
                    deposit.setDepositName(command.getDepositName().trim());
                }
                if (command.getPayeeId() != null) {
                    validateOptionalPayee(book.getBookId(), command.getPayeeId());
                    deposit.setPayeeId(command.getPayeeId());
                }
                if (command.getInterestCategoryId() != null) {
                    Long catId = interestCategoryResolver.validateExplicitOrResolveDefault(
                            book.getBookId(), command.getInterestCategoryId());
                    deposit.setInterestCategoryId(catId);
                }
                if (command.getRemark() != null) {
                    deposit.setRemark(command.getRemark().trim());
                }
                depositRepo.updateById(deposit);
                return null;
            }

            // Tier-1 干净存单全量重建：先回滚旧本金入账流水并清理旧分期，再按新参数重建
            Long nextBankAccId = command.getBankAccountId() != null ? command.getBankAccountId() : deposit.getBankAccountId();
            Integer nextFundingVal = command.getFundingMode() != null ? command.getFundingMode() : deposit.getFundingMode();
            DepositFundingModeEnum nextFundingMode = parseFundingMode(nextFundingVal);
            FortuneAccountEntity bankAcc = validateAndLoadBankAccount(book.getGroupId(), nextBankAccId, nextFundingMode);
            String currencyCode = FortuneCurrencyValidator.normalizeAndValidate(bankAcc.getCurrencyCode(), applicationScopeBo);

            Long nextPayeeId = command.getPayeeId() != null ? command.getPayeeId() : deposit.getPayeeId();
            validateOptionalPayee(book.getBookId(), nextPayeeId);

            Long nextCatId = command.getInterestCategoryId() != null
                    ? interestCategoryResolver.validateExplicitOrResolveDefault(book.getBookId(), command.getInterestCategoryId())
                    : interestCategoryResolver.resolveForSettlementWithFallback(book.getBookId(), deposit.getInterestCategoryId());

            BigDecimal nextPrincipal = command.getPrincipal() != null ? command.getPrincipal() : deposit.getPrincipal();
            BigDecimal nextRate = command.getAnnualRate() != null ? command.getAnnualRate() : deposit.getAnnualRate();
            LocalDate nextStart = command.getStartDate() != null ? command.getStartDate() : deposit.getStartDate();
            Integer nextTerm = command.getTermMonths() != null ? command.getTermMonths() : deposit.getTermMonths();
            Integer nextIntType = command.getInterestType() != null ? command.getInterestType() : deposit.getInterestType();
            Integer nextFreq = Objects.equals(DepositInterestTypeEnum.PERIODIC.getValue(), nextIntType)
                    ? (command.getPayFrequency() != null ? command.getPayFrequency() : deposit.getPayFrequency())
                    : null;
            boolean oldPayDayFollowedOldStart = deposit.getPayDay() == null
                    || (deposit.getStartDate() != null
                    && Objects.equals(deposit.getPayDay(), deposit.getStartDate().getDayOfMonth()));
            Integer nextPayDay = Objects.equals(DepositInterestTypeEnum.PERIODIC.getValue(), nextIntType)
                    ? (command.getPayDay() != null ? command.getPayDay()
                    : (oldPayDayFollowedOldStart ? nextStart.getDayOfMonth() : deposit.getPayDay()))
                    : null;
            Integer nextDayCount = command.getDayCountType() != null ? command.getDayCountType() : deposit.getDayCountType();

            DepositSchedulePlan plan = scheduleCalculator.calculate(DepositScheduleCommand.builder()
                    .principal(nextPrincipal)
                    .annualRate(nextRate)
                    .startDate(nextStart)
                    .termMonths(nextTerm)
                    .interestType(nextIntType)
                    .payFrequency(nextFreq)
                    .payDay(nextPayDay)
                    .dayCountType(nextDayCount)
                    .currencyCode(currencyCode)
                    .fundingMode(nextFundingMode.getValue())
                    .markHistoricalInstallmentsSettled(command.getMarkHistoricalInstallmentsSettled())
                    .valuationToday(LocalDate.now())
                    .build());

            // 删除旧本金流水（自动回退旧总账与旧银行卡余额）
            removePrincipalInBillIfExists(deposit);
            installmentRepo.phyRemoveByDepositId(deposit.getDepositId());

            FortuneAccountEntity nextGlAccount = getOrCreateManagedDepositGlAccountInLockedGroup(
                    book.getGroupId(), currencyCode);

            String nextName = StringUtils.isNotBlank(command.getDepositName())
                    ? command.getDepositName().trim()
                    : resolveDepositName(deposit.getDepositName(), nextStart);

            deposit.setDepositName(nextName);
            deposit.setAccountId(nextGlAccount.getAccountId());
            deposit.setBankAccountId(bankAcc.getAccountId());
            deposit.setPayeeId(nextPayeeId);
            deposit.setInterestCategoryId(nextCatId);
            deposit.setFundingMode(nextFundingMode.getValue());
            deposit.setDayCountType(plan.getDayCountType());
            deposit.setPrincipal(nextPrincipal.setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING));
            deposit.setAnnualRate(nextRate.setScale(DepositConstants.RATE_SCALE, DepositConstants.ROUNDING));
            deposit.setStartDate(nextStart);
            deposit.setMaturityDate(plan.getMaturityDate());
            deposit.setTermMonths(nextTerm);
            deposit.setInterestType(nextIntType);
            deposit.setPayFrequency(nextFreq);
            deposit.setPayDay(nextPayDay);
            deposit.setInstallmentCount(plan.getInstallmentCount());
            deposit.setTotalInterest(plan.getTotalInterest());
            deposit.setCurrencyCode(currencyCode);
            if (command.getRemark() != null) {
                deposit.setRemark(command.getRemark().trim());
            }

            Long newPrincipalBillId = createPrincipalEntryBillInLockedGroup(
                    deposit, bankAcc, nextGlAccount, nextFundingMode);
            deposit.setPrincipalInBillId(newPrincipalBillId);
            depositRepo.updateById(deposit);

            persistInstallmentPlan(deposit, plan);
            return null;
        });
        return detail(command.getBookId(), command.getDepositId());
    }

    public void voidDeposit(Long bookId, Long depositId) {
        FortuneBookEntity preBook = requireUsableBook(bookId);
        executeInLockedGroup(preBook.getGroupId(), () -> {
            requireUsableBook(bookId);
            FortuneDepositEntity deposit = requireDeposit(bookId, depositId);
            List<FortuneDepositInstallmentEntity> insts = installmentRepo.listByDepositId(depositId);
            List<FortuneDepositExtraEntity> extras = extraRepo.listByDepositId(depositId);
            if (!isCleanDeposit(deposit, insts, extras)) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_CANNOT_VOID);
            }
            removePrincipalInBillIfExists(deposit);
            installmentRepo.remove(new LambdaQueryWrapper<FortuneDepositInstallmentEntity>()
                    .eq(FortuneDepositInstallmentEntity::getDepositId, depositId));
            depositRepo.removeById(depositId);
            return null;
        });
    }

    // ==================== 3. 分期派息确认、撤销（含兄弟单原子联删）与额外利息 ====================

    public FortuneDepositConfirmVo confirmInstallment(FortuneDepositConfirmCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        return executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            if (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), deposit.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }

            FortuneDepositInstallmentEntity inst = installmentRepo.getById(command.getInstallmentId());
            if (inst == null || !Objects.equals(inst.getDepositId(), deposit.getDepositId())
                    || !Objects.equals(inst.getBookId(), book.getBookId())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_FOUND);
            }
            if (Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), inst.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_ALREADY_CONFIRMED);
            }
            if (!Objects.equals(DepositInstallmentStatusEnum.PENDING.getValue(), inst.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_VOIDED);
            }

            LocalDate today = LocalDate.now();
            if (inst.getDueDate() != null
                    && inst.getDueDate().isAfter(today.plusDays(DepositConstants.CONFIRM_WINDOW_DAYS))) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_CONFIRM_TOO_EARLY);
            }

            FortuneAccountEntity bankAcc = validateAndLoadReceivingBankAccount(book.getGroupId(), deposit.getBankAccountId());
            Long categoryId = interestCategoryResolver.resolveForSettlementWithFallback(
                    book.getBookId(), deposit.getInterestCategoryId());
            Long safePayeeId = resolvePayeeWithFallback(book.getBookId(), deposit.getPayeeId());
            LocalDateTime confirmTime = command.getConfirmDate() != null
                    ? command.getConfirmDate().withNano(0)
                    : LocalDateTime.now().withNano(0);
            String remark = StringUtils.defaultIfBlank(command.getRemark(), "");

            Long interestBillId = null;
            BigDecimal plannedInterest = nvl(inst.getInterestAmount()).setScale(2, RoundingMode.HALF_UP);
            if (plannedInterest.compareTo(BigDecimal.ZERO) > 0) {
                FortuneBillAddCommand intBill = new FortuneBillAddCommand();
                intBill.setBookId(book.getBookId());
                intBill.setTitle(String.format(DepositConstants.BILL_TITLE_INTEREST_PERIODIC,
                        deposit.getDepositName(), inst.getSeq()));
                intBill.setTradeTime(confirmTime);
                intBill.setAccountId(bankAcc.getAccountId());
                intBill.setBillType(BillTypeEnum.INCOME.getValue());
                intBill.setPayeeId(safePayeeId);
                intBill.setConfirm(Boolean.TRUE);
                intBill.setInclude(Boolean.TRUE);
                intBill.setRemark(remark);
                intBill.setDepositId(deposit.getDepositId());
                intBill.setDepositBillRole(DepositBillRoleEnum.INTEREST_PERIODIC.getValue());
                CategoryAmountDTO pair = new CategoryAmountDTO();
                pair.setCategoryId(categoryId);
                pair.setAmount(plannedInterest);
                intBill.setCategoryAmountPair(List.of(pair));
                interestBillId = billService.addDepositDerivedBillInLockedGroup(intBill);
            }

            Long principalBillId = null;
            BigDecimal principalDue = nvl(inst.getPrincipalAmount()).setScale(2, RoundingMode.HALF_UP);
            if (principalDue.compareTo(BigDecimal.ZERO) > 0) {
                FortuneAccountEntity glAcc = getOrCreateManagedDepositGlAccountInLockedGroup(
                        book.getGroupId(), deposit.getCurrencyCode());
                FortuneBillAddCommand prinBill = new FortuneBillAddCommand();
                prinBill.setBookId(book.getBookId());
                prinBill.setTitle(String.format(DepositConstants.BILL_TITLE_PRINCIPAL_MATURITY, deposit.getDepositName()));
                prinBill.setTradeTime(confirmTime);
                prinBill.setAccountId(glAcc.getAccountId());
                prinBill.setToAccountId(bankAcc.getAccountId());
                prinBill.setBillType(BillTypeEnum.TRANSFER.getValue());
                prinBill.setAmount(principalDue);
                prinBill.setConvertedAmount(principalDue);
                prinBill.setConfirm(Boolean.TRUE);
                prinBill.setInclude(Boolean.FALSE);
                prinBill.setRemark(remark);
                prinBill.setCategoryAmountPair(List.of());
                prinBill.setDepositId(deposit.getDepositId());
                prinBill.setDepositBillRole(DepositBillRoleEnum.PRINCIPAL_MATURITY.getValue());
                principalBillId = billService.addDepositDerivedBillInLockedGroup(prinBill);
            }

            if (!installmentRepo.casConfirm(book.getBookId(), deposit.getDepositId(), inst.getInstallmentId(),
                    confirmTime, interestBillId, principalBillId)) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_ALREADY_CONFIRMED);
            }

            List<FortuneDepositInstallmentEntity> allInsts = installmentRepo.listByDepositId(deposit.getDepositId());
            boolean anyPending = allInsts.stream()
                    .anyMatch(item -> Objects.equals(DepositInstallmentStatusEnum.PENDING.getValue(), item.getStatus()));
            boolean maturedNow = false;
            Integer nextStatus = deposit.getStatus();
            if (!anyPending && principalDue.compareTo(BigDecimal.ZERO) > 0) {
                depositRepo.casUpdateStatus(book.getBookId(), deposit.getDepositId(),
                        DepositStatusEnum.ACTIVE.getValue(), DepositStatusEnum.MATURED.getValue());
                nextStatus = DepositStatusEnum.MATURED.getValue();
                maturedNow = true;
            }

            BigDecimal rolloverBase = nvl(deposit.getPrincipal()).setScale(2, RoundingMode.HALF_UP);
            return FortuneDepositConfirmVo.builder()
                    .depositId(deposit.getDepositId())
                    .installmentId(inst.getInstallmentId())
                    .depositStatus(nextStatus)
                    .interestBillId(interestBillId)
                    .principalBillId(principalBillId)
                    .matured(maturedNow)
                    .rolloverPrincipal(rolloverBase)
                    .rolloverPrincipalAndInterest(rolloverBase.add(plannedInterest).setScale(2, RoundingMode.HALF_UP))
                    .build();
        });
    }

    public FortuneDepositDetailVo removeInstallmentConfirm(FortuneDepositRemoveInstallmentCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            if (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), deposit.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }

            FortuneDepositInstallmentEntity inst = installmentRepo.getById(command.getInstallmentId());
            if (inst == null || !Objects.equals(inst.getDepositId(), deposit.getDepositId())
                    || !Objects.equals(inst.getBookId(), book.getBookId())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_FOUND);
            }
            if (!Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), inst.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_CONFIRMED);
            }

            Long intBillId = inst.getInterestBillId();
            Long prinBillId = inst.getPrincipalBillId();

            if (!installmentRepo.casResetToPending(book.getBookId(), deposit.getDepositId(), inst.getInstallmentId())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_INSTALLMENT_NOT_CONFIRMED);
            }

            // 原子联删兄弟单（末期利息单 + 末期本金回卡单同生共死，双向冲回余额）
            if (intBillId != null) {
                billService.removeDepositDerivedBillInLockedGroup(book.getBookId(), intBillId);
            }
            if (prinBillId != null) {
                billService.removeDepositDerivedBillInLockedGroup(book.getBookId(), prinBillId);
            }

            if (Objects.equals(DepositStatusEnum.MATURED.getValue(), deposit.getStatus())) {
                depositRepo.casUpdateStatus(book.getBookId(), deposit.getDepositId(),
                        DepositStatusEnum.MATURED.getValue(), DepositStatusEnum.ACTIVE.getValue());
            }
            return null;
        });
        return detail(command.getBookId(), command.getDepositId());
    }

    public FortuneDepositExtraVo addExtraInterest(FortuneDepositExtraCommand command) {
        if (command.getAmount() == null || command.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_AMOUNT_INVALID);
        }
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        return executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            if (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), deposit.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }

            FortuneAccountEntity extraAcc = accountRepo.getById(command.getAccountId());
            if (extraAcc == null
                    || !Objects.equals(extraAcc.getGroupId(), book.getGroupId())
                    || !Objects.equals(AccountTypeEnum.CURRENT.getValue(), extraAcc.getAccountType())
                    || !Boolean.TRUE.equals(extraAcc.getEnable())
                    || Boolean.TRUE.equals(extraAcc.getRecycleBin())
                    || !Boolean.TRUE.equals(extraAcc.getCanIncome())
                    || !StringUtils.equalsIgnoreCase(extraAcc.getCurrencyCode(), deposit.getCurrencyCode())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_EXTRA_ACCOUNT_INVALID);
            }

            Long categoryId = interestCategoryResolver.resolveForSettlementWithFallback(
                    book.getBookId(), deposit.getInterestCategoryId());
            Long safePayeeId = resolvePayeeWithFallback(book.getBookId(), deposit.getPayeeId());
            BigDecimal scaledAmt = command.getAmount().setScale(DepositConstants.AMOUNT_SCALE, DepositConstants.ROUNDING);
            LocalDateTime receivedTime = command.getReceivedDate().withNano(0);
            String remark = StringUtils.defaultIfBlank(command.getRemark(), "");

            FortuneBillAddCommand billCmd = new FortuneBillAddCommand();
            billCmd.setBookId(book.getBookId());
            billCmd.setTitle(String.format(DepositConstants.BILL_TITLE_INTEREST_EXTRA, deposit.getDepositName()));
            billCmd.setTradeTime(receivedTime);
            billCmd.setAccountId(extraAcc.getAccountId());
            billCmd.setBillType(BillTypeEnum.INCOME.getValue());
            billCmd.setPayeeId(safePayeeId);
            billCmd.setConfirm(Boolean.TRUE);
            billCmd.setInclude(Boolean.TRUE);
            billCmd.setRemark(remark);
            billCmd.setFileList(command.getFileList());
            billCmd.setDepositId(deposit.getDepositId());
            billCmd.setDepositBillRole(DepositBillRoleEnum.INTEREST_EXTRA.getValue());
            CategoryAmountDTO pair = new CategoryAmountDTO();
            pair.setCategoryId(categoryId);
            pair.setAmount(scaledAmt);
            billCmd.setCategoryAmountPair(List.of(pair));

            Long billId = billService.addDepositDerivedBillInLockedGroup(billCmd);

            FortuneDepositExtraEntity extra = new FortuneDepositExtraEntity();
            extra.setDepositId(deposit.getDepositId());
            extra.setBookId(book.getBookId());
            extra.setAmount(scaledAmt);
            extra.setReceivedDate(receivedTime);
            extra.setAccountId(extraAcc.getAccountId());
            extra.setBillId(billId);
            extra.setRemark(remark);
            extraRepo.save(extra);

            List<String> fileNames = fileRepo.getByBillId(billId).stream()
                    .map(FortuneFileEntity::getOriginalName)
                    .filter(Objects::nonNull)
                    .toList();

            return FortuneDepositExtraVo.builder()
                    .extraId(extra.getExtraId())
                    .depositId(deposit.getDepositId())
                    .amount(scaledAmt)
                    .billId(billId)
                    .receivedDate(receivedTime)
                    .accountId(extraAcc.getAccountId())
                    .accountName(extraAcc.getAccountName())
                    .remark(remark)
                    .fileNames(fileNames)
                    .build();
        });
    }

    public FortuneDepositDetailVo removeExtraInterest(FortuneDepositRemoveExtraCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            if (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), deposit.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }
            FortuneDepositExtraEntity extra = extraRepo.getById(command.getExtraId());
            if (extra == null || !Objects.equals(extra.getDepositId(), deposit.getDepositId())
                    || !Objects.equals(extra.getBookId(), book.getBookId())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_EXTRA_NOT_FOUND);
            }
            Long billId = extra.getBillId();
            extraRepo.removeById(extra.getExtraId());
            if (billId != null) {
                billService.removeDepositDerivedBillInLockedGroup(book.getBookId(), billId);
            }
            return null;
        });
        return detail(command.getBookId(), command.getDepositId());
    }

    // ==================== 4. 提前支取试算与确认 ====================

    public FortuneDepositEarlyWithdrawPreviewVo previewEarlyWithdraw(FortuneDepositEarlyWithdrawCommand command) {
        requireBook(command.getBookId());
        FortuneDepositEntity deposit = requireDeposit(command.getBookId(), command.getDepositId());
        if (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), deposit.getStatus())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
        }
        boolean recover = command.getRecoverPaidInterest() == null || Boolean.TRUE.equals(command.getRecoverPaidInterest());
        BigDecimal paidInterest = computeAlreadyPaidInterestForEarlyWithdraw(deposit, recover);
        EarlyWithdrawCalculation calc = earlyWithdrawCalculator.calculate(
                deposit.getPrincipal(),
                deposit.getCurrencyCode(),
                deposit.getStartDate(),
                command.getWithdrawDate(),
                command.getDemandAnnualRate(),
                deposit.getTotalInterest(),
                paidInterest,
                recover);

        return FortuneDepositEarlyWithdrawPreviewVo.builder()
                .heldDays(calc.getHeldDays())
                .demandYearDays(calc.getDemandYearDays())
                .currencyCode(deposit.getCurrencyCode())
                .plannedTotalInterest(calc.getPlannedTotalInterest())
                .demandInterest(calc.getDemandInterest())
                .lossInterest(calc.getLossInterest())
                .paidInterest(calc.getPaidInterest())
                .recoverAmount(calc.getRecoverAmount())
                .settlementInterestDelta(calc.getSettlementInterestDelta())
                .actualReceipt(calc.getActualReceipt())
                .build();
    }

    public FortuneDepositEarlyWithdrawVo earlyWithdraw(FortuneDepositEarlyWithdrawCommand command) {
        FortuneBookEntity preBook = requireUsableBook(command.getBookId());
        return executeInLockedGroup(preBook.getGroupId(), () -> {
            FortuneBookEntity book = requireUsableBook(command.getBookId());
            FortuneDepositEntity deposit = requireDeposit(book.getBookId(), command.getDepositId());
            if (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), deposit.getStatus())) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }

            boolean recover = command.getRecoverPaidInterest() == null || Boolean.TRUE.equals(command.getRecoverPaidInterest());
            BigDecimal paidInterest = computeAlreadyPaidInterestForEarlyWithdraw(deposit, recover);
            EarlyWithdrawCalculation calc = earlyWithdrawCalculator.calculate(
                    deposit.getPrincipal(),
                    deposit.getCurrencyCode(),
                    deposit.getStartDate(),
                    command.getWithdrawDate(),
                    command.getDemandAnnualRate(),
                    deposit.getTotalInterest(),
                    paidInterest,
                    recover);

            FortuneAccountEntity bankAcc = validateAndLoadReceivingBankAccount(book.getGroupId(), deposit.getBankAccountId());
            FortuneAccountEntity glAcc = getOrCreateManagedDepositGlAccountInLockedGroup(
                    book.getGroupId(), deposit.getCurrencyCode());

            LocalDateTime settleTime = command.getWithdrawDate().equals(LocalDate.now())
                    ? LocalDateTime.now().withNano(0)
                    : command.getWithdrawDate().atTime(12, 0, 0);
            String remark = StringUtils.defaultIfBlank(command.getRemark(), "");
            BigDecimal scaledPrincipal = deposit.getPrincipal().setScale(2, RoundingMode.HALF_UP);

            // 1. 本金回卡转账流水：固定存款总账 -> 关联储蓄卡
            FortuneBillAddCommand prinBill = new FortuneBillAddCommand();
            prinBill.setBookId(book.getBookId());
            prinBill.setTitle(String.format(DepositConstants.BILL_TITLE_PRINCIPAL_EARLY_WITHDRAW, deposit.getDepositName()));
            prinBill.setTradeTime(settleTime);
            prinBill.setAccountId(glAcc.getAccountId());
            prinBill.setToAccountId(bankAcc.getAccountId());
            prinBill.setBillType(BillTypeEnum.TRANSFER.getValue());
            prinBill.setAmount(scaledPrincipal);
            prinBill.setConvertedAmount(scaledPrincipal);
            prinBill.setConfirm(Boolean.TRUE);
            prinBill.setInclude(Boolean.FALSE);
            prinBill.setRemark(remark);
            prinBill.setCategoryAmountPair(List.of());
            prinBill.setDepositId(deposit.getDepositId());
            prinBill.setDepositBillRole(DepositBillRoleEnum.PRINCIPAL_EARLY_WITHDRAW.getValue());
            Long principalBillId = billService.addDepositDerivedBillInLockedGroup(prinBill);

            // 2. 利息结算/负收入冲回流水（Δ != 0 时落账；IncomeBillStrategy 原生支持负金额冲销扣款）
            Long interestBillId = null;
            BigDecimal delta = calc.getSettlementInterestDelta();
            if (delta.compareTo(BigDecimal.ZERO) != 0) {
                Long categoryId = interestCategoryResolver.resolveForSettlementWithFallback(
                        book.getBookId(), deposit.getInterestCategoryId());
                Long safePayeeId = resolvePayeeWithFallback(book.getBookId(), deposit.getPayeeId());

                FortuneBillAddCommand intBill = new FortuneBillAddCommand();
                intBill.setBookId(book.getBookId());
                intBill.setTitle(delta.compareTo(BigDecimal.ZERO) > 0
                        ? String.format(DepositConstants.BILL_TITLE_INTEREST_EARLY_POSITIVE, deposit.getDepositName())
                        : String.format(DepositConstants.BILL_TITLE_INTEREST_EARLY_RECOVER, deposit.getDepositName()));
                intBill.setTradeTime(settleTime);
                intBill.setAccountId(bankAcc.getAccountId());
                intBill.setBillType(BillTypeEnum.INCOME.getValue());
                intBill.setPayeeId(safePayeeId);
                intBill.setConfirm(Boolean.TRUE);
                intBill.setInclude(Boolean.TRUE);
                intBill.setRemark(remark);
                intBill.setDepositId(deposit.getDepositId());
                intBill.setDepositBillRole(DepositBillRoleEnum.INTEREST_EARLY_SETTLE.getValue());
                CategoryAmountDTO pair = new CategoryAmountDTO();
                pair.setCategoryId(categoryId);
                pair.setAmount(delta);
                intBill.setCategoryAmountPair(List.of(pair));
                interestBillId = billService.addDepositDerivedBillInLockedGroup(intBill);
            }

            if (!depositRepo.casMarkEarlyWithdrawn(
                    book.getBookId(),
                    deposit.getDepositId(),
                    DepositStatusEnum.ACTIVE.getValue(),
                    DepositStatusEnum.EARLY_WITHDRAWN.getValue(),
                    command.getWithdrawDate(),
                    command.getDemandAnnualRate().setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP),
                    calc.getDemandInterest(),
                    calc.getRecoverAmount(),
                    principalBillId,
                    interestBillId)) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_STATUS_INVALID);
            }

            installmentRepo.voidPendingByDepositId(book.getBookId(), deposit.getDepositId());

            return FortuneDepositEarlyWithdrawVo.builder()
                    .depositId(deposit.getDepositId())
                    .status(DepositStatusEnum.EARLY_WITHDRAWN.getValue())
                    .principalBillId(principalBillId)
                    .interestBillId(interestBillId)
                    .earlyInterest(calc.getDemandInterest())
                    .recoveredInterest(calc.getRecoverAmount())
                    .settlementInterestDelta(delta)
                    .actualReceipt(calc.getActualReceipt())
                    .build();
        });
    }

    // ==================== 5. 人读（Excel 防公式注入）与机读（JSON）导出 ====================

    public List<FortuneDepositEntity> listForExport(FortuneDepositQuery query) {
        requireBook(query.getBookId());
        IPage<FortuneDepositEntity> page = depositRepo.page(query.toPage(), query.addQueryCondition());
        return page.getRecords() != null ? page.getRecords() : List.of();
    }

    public List<FortuneDepositExportVo> toHumanExport(List<FortuneDepositEntity> entities) {
        if (CollectionUtils.isEmpty(entities)) {
            return List.of();
        }
        BatchRelatedContext batch = loadBatchRelatedContext(entities, false);
        List<FortuneDepositExportVo> rows = new ArrayList<>(entities.size());
        for (FortuneDepositEntity d : entities) {
            FortuneDepositListVo item = assembleListVo(d, batch);
            FortuneDepositExportVo vo = new FortuneDepositExportVo();
            vo.setDepositId(item.getDepositId());
            vo.setDepositName(safeExcelText(item.getDepositName()));
            vo.setStatusDesc(item.getStatusDesc());
            vo.setFundingModeDesc(item.getFundingModeDesc());
            vo.setCurrencyCode(item.getCurrencyCode());
            vo.setPrincipal(item.getPrincipal());
            vo.setAnnualRate(item.getAnnualRate());
            vo.setDayCountTypeDesc(item.getDayCountTypeDesc());
            vo.setStartDate(item.getStartDate() != null ? item.getStartDate().toString() : "");
            vo.setMaturityDate(item.getMaturityDate() != null ? item.getMaturityDate().toString() : "");
            vo.setTermMonths(item.getTermMonths());
            vo.setInterestTypeDesc(item.getInterestTypeDesc());
            vo.setPayeeName(safeExcelText(item.getPayeeName()));
            vo.setBankAccountName(safeExcelText(item.getBankAccountName()));
            vo.setInterestCategoryName(safeExcelText(item.getInterestCategoryName()));
            vo.setTotalInterest(item.getTotalInterest());
            vo.setReceivedInterest(item.getReceivedInterest());
            vo.setInstallmentCount(item.getInstallmentCount());
            vo.setRemainingInstallmentCount(item.getRemainingInstallmentCount());
            vo.setRemark(safeExcelText(item.getRemark()));
            rows.add(vo);
        }
        return rows;
    }

    public List<FortuneDepositMachineExportVo> toMachineExport(List<FortuneDepositEntity> entities) {
        if (CollectionUtils.isEmpty(entities)) {
            return List.of();
        }
        BatchRelatedContext batch = loadBatchRelatedContext(entities, false);
        return entities.stream().map(d -> {
            FortuneDepositDetailVo detailVo = assembleDetailVo(d, batch);
            return FortuneDepositMachineExportVo.builder()
                    .depositId(detailVo.getDepositId())
                    .bookId(detailVo.getBookId())
                    .depositName(detailVo.getDepositName())
                    .status(detailVo.getStatus())
                    .fundingMode(detailVo.getFundingMode())
                    .dayCountType(detailVo.getDayCountType())
                    .currencyCode(detailVo.getCurrencyCode())
                    .principal(detailVo.getPrincipal())
                    .annualRate(detailVo.getAnnualRate())
                    .startDate(detailVo.getStartDate())
                    .maturityDate(detailVo.getMaturityDate())
                    .termMonths(detailVo.getTermMonths())
                    .interestType(detailVo.getInterestType())
                    .payFrequency(detailVo.getPayFrequency())
                    .payDay(detailVo.getPayDay())
                    .bankAccountId(detailVo.getBankAccountId())
                    .payeeId(detailVo.getPayeeId())
                    .interestCategoryId(detailVo.getInterestCategoryId())
                    .totalInterest(detailVo.getTotalInterest())
                    .receivedInterest(detailVo.getReceivedInterest())
                    .installmentCount(detailVo.getInstallmentCount())
                    .remark(detailVo.getRemark())
                    .installments(detailVo.getInstallments())
                    .extras(detailVo.getExtras())
                    .build();
        }).toList();
    }

    /**
     * Excel CSV/XLSX 公式注入防御：以 =、+、-、@、Tab、CR 开头的自由文本前置单引号转义。
     */
    public static String safeExcelText(String raw) {
        if (StringUtils.isEmpty(raw)) {
            return "";
        }
        char first = raw.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + raw;
        }
        return raw;
    }

    // ==================== 6. 内部核心账务支撑与批量加载 ====================

    private <T> T executeInLockedGroup(Long groupId, Supplier<T> action) {
        return transactionTemplate.execute(status -> {
            scopeLock.lockGroup(groupId);
            scopeLock.ensureGroupEnabled(groupId);
            return action.get();
        });
    }

    /**
     * 按 (groupId, currencyCode) 懒加载或复用唯一托管总账账户「固定存款（{currencyCode}）」。
     * 调用方必须已持有该 groupId 的排他分组锁。
     */
    private FortuneAccountEntity getOrCreateManagedDepositGlAccountInLockedGroup(Long groupId, String currencyCode) {
        String normalizedCcy = currencyCode.trim().toUpperCase(Locale.ROOT);
        List<FortuneAccountEntity> existingList = accountRepo.list(
                new LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, groupId)
                        .eq(FortuneAccountEntity::getAccountType, AccountTypeEnum.DEPOSIT.getValue())
                        .orderByAsc(FortuneAccountEntity::getAccountId));

        for (FortuneAccountEntity acc : existingList) {
            if (normalizedCcy.equalsIgnoreCase(StringUtils.trimToEmpty(acc.getCurrencyCode()))) {
                boolean dirty = false;
                if (!Boolean.TRUE.equals(acc.getEnable())) {
                    acc.setEnable(Boolean.TRUE);
                    dirty = true;
                }
                if (Boolean.TRUE.equals(acc.getRecycleBin())) {
                    acc.setRecycleBin(Boolean.FALSE);
                    dirty = true;
                }
                if (!Boolean.TRUE.equals(acc.getCanTransferIn()) || !Boolean.TRUE.equals(acc.getCanTransferOut())) {
                    acc.setCanTransferIn(Boolean.TRUE);
                    acc.setCanTransferOut(Boolean.TRUE);
                    dirty = true;
                }
                if (dirty) {
                    accountRepo.updateById(acc);
                }
                return acc;
            }
        }

        FortuneAccountEntity created = new FortuneAccountEntity();
        created.setGroupId(groupId);
        created.setAccountName(String.format(DepositConstants.MANAGED_GL_ACCOUNT_NAME_TEMPLATE, normalizedCcy));
        created.setAccountType(AccountTypeEnum.DEPOSIT.getValue());
        created.setCurrencyCode(normalizedCcy);
        created.setIcon("ri:safe-2-line");
        created.setInitialBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        created.setBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        created.setInclude(Boolean.TRUE);
        created.setEnable(Boolean.TRUE);
        created.setRecycleBin(Boolean.FALSE);
        created.setCanExpense(Boolean.FALSE);
        created.setCanIncome(Boolean.FALSE);
        created.setCanTransferIn(Boolean.TRUE);
        created.setCanTransferOut(Boolean.TRUE);
        created.setSort(99);
        created.setRemark("系统按币种自动托管的固定存款总账账户，实时余额恒等于存续中存单本金之和");
        accountRepo.save(created);
        return created;
    }

    /**
     * 创建建单本金入账流水：
     * - fundingMode=1（新购划转）：TRANSFER（bankAccount -> DepositGL），双方余额由 TransferBillStrategy 自动划转；
     * - fundingMode=2（历史存量初始化补录）：ADJUST（单边作用于 DepositGL），
     *   【工程约束 / 防误报】因 AdjustBillStrategy.confirmBalance 为设计空实现（而 refuseBalance 会自动扣减 fromAccount），
     *   必须对齐 FortuneAccountService.balanceAdjust 在落单后显式调用一次 accountRepo.addBalanceAtomic(glId, +principal)，
     *   如此不仅初始化调增 DepositGL 余额且不扣减储蓄卡，后续作废/重建删除该 ADJUST 单时也会由 refuseBalance 自动冲平至 0！
     */
    private Long createPrincipalEntryBillInLockedGroup(FortuneDepositEntity deposit,
                                                       FortuneAccountEntity bankAcc,
                                                       FortuneAccountEntity depositGlAccount,
                                                       DepositFundingModeEnum fundingMode) {
        BigDecimal principal = deposit.getPrincipal().setScale(2, RoundingMode.HALF_UP);
        LocalDateTime tradeTime = deposit.getStartDate().equals(LocalDate.now())
                && fundingMode == DepositFundingModeEnum.TRANSFER_FROM_CARD
                ? LocalDateTime.now().withNano(0)
                : deposit.getStartDate().atStartOfDay();

        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(deposit.getBookId());
        cmd.setTradeTime(tradeTime);
        cmd.setAmount(principal);
        cmd.setConvertedAmount(principal);
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.FALSE);
        cmd.setRemark(StringUtils.defaultIfBlank(deposit.getRemark(), ""));
        cmd.setCategoryAmountPair(List.of());
        cmd.setDepositId(deposit.getDepositId());

        if (fundingMode == DepositFundingModeEnum.HISTORICAL_INIT) {
            cmd.setTitle(String.format(DepositConstants.BILL_TITLE_PRINCIPAL_INIT, deposit.getDepositName()));
            cmd.setBillType(BillTypeEnum.ADJUST.getValue());
            cmd.setAccountId(depositGlAccount.getAccountId());
            cmd.setDepositBillRole(DepositBillRoleEnum.PRINCIPAL_INIT.getValue());
            Long billId = billService.addDepositDerivedBillInLockedGroup(cmd);
            accountRepo.addBalanceAtomic(depositGlAccount.getAccountId(), principal);
            return billId;
        }

        cmd.setTitle(String.format(DepositConstants.BILL_TITLE_PRINCIPAL_TRANSFER_IN, deposit.getDepositName()));
        cmd.setBillType(BillTypeEnum.TRANSFER.getValue());
        cmd.setAccountId(bankAcc.getAccountId());
        cmd.setToAccountId(depositGlAccount.getAccountId());
        cmd.setDepositBillRole(DepositBillRoleEnum.PRINCIPAL_TRANSFER_IN.getValue());
        return billService.addDepositDerivedBillInLockedGroup(cmd);
    }

    private void removePrincipalInBillIfExists(FortuneDepositEntity deposit) {
        if (deposit.getPrincipalInBillId() != null) {
            billService.removeDepositDerivedBillInLockedGroup(deposit.getBookId(), deposit.getPrincipalInBillId());
            return;
        }
        // 兜底查找历史记录的本金入账流水
        List<FortuneBillEntity> candidates = billRepo.list(new LambdaQueryWrapper<FortuneBillEntity>()
                .eq(FortuneBillEntity::getBookId, deposit.getBookId())
                .eq(FortuneBillEntity::getDepositId, deposit.getDepositId())
                .in(FortuneBillEntity::getDepositBillRole,
                        DepositBillRoleEnum.PRINCIPAL_TRANSFER_IN.getValue(),
                        DepositBillRoleEnum.PRINCIPAL_INIT.getValue()));
        for (FortuneBillEntity bill : candidates) {
            billService.removeDepositDerivedBillInLockedGroup(deposit.getBookId(), bill.getBillId());
        }
    }

    private void persistInstallmentPlan(FortuneDepositEntity deposit, DepositSchedulePlan plan) {
        List<FortuneDepositInstallmentEntity> entities = new ArrayList<>(plan.getInstallments().size());
        for (DepositScheduleInstallment item : plan.getInstallments()) {
            FortuneDepositInstallmentEntity entity = new FortuneDepositInstallmentEntity();
            entity.setDepositId(deposit.getDepositId());
            entity.setBookId(deposit.getBookId());
            entity.setSeq(item.getSeq());
            entity.setPeriodStart(item.getPeriodStart());
            entity.setDueDate(item.getDueDate());
            entity.setDays(item.getDays());
            entity.setInterestAmount(item.getInterestAmount());
            entity.setPrincipalAmount(item.getPrincipalAmount());
            entity.setStatus(item.getInitialStatus() != null
                    ? item.getInitialStatus()
                    : DepositInstallmentStatusEnum.PENDING.getValue());
            entities.add(entity);
        }
        installmentRepo.saveBatch(entities);
    }

    private BigDecimal computeAlreadyPaidInterestForEarlyWithdraw(FortuneDepositEntity deposit,
                                                                  boolean includeHistoricalSettled) {
        List<FortuneDepositInstallmentEntity> insts = installmentRepo.listByDepositId(deposit.getDepositId());
        List<FortuneDepositExtraEntity> extras = extraRepo.listByDepositId(deposit.getDepositId());

        Set<Long> billIds = new LinkedHashSet<>();
        for (FortuneDepositInstallmentEntity inst : insts) {
            if (inst.getInterestBillId() != null) {
                billIds.add(inst.getInterestBillId());
            }
        }
        for (FortuneDepositExtraEntity extra : extras) {
            if (extra.getBillId() != null) {
                billIds.add(extra.getBillId());
            }
        }
        Map<Long, FortuneBillEntity> billMap = billIds.isEmpty() ? Map.of()
                : billRepo.listByIds(billIds).stream()
                .collect(Collectors.toMap(FortuneBillEntity::getBillId, Function.identity()));

        BigDecimal paid = BigDecimal.ZERO;
        for (FortuneDepositInstallmentEntity inst : insts) {
            if (Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), inst.getStatus())) {
                FortuneBillEntity bill = inst.getInterestBillId() == null ? null : billMap.get(inst.getInterestBillId());
                BigDecimal realAmt = (bill != null && !Boolean.TRUE.equals(bill.getRecycleBin()) && bill.getAmount() != null)
                        ? bill.getAmount()
                        : nvl(inst.getInterestAmount());
                paid = paid.add(realAmt);
            } else if (includeHistoricalSettled
                    && Objects.equals(DepositInstallmentStatusEnum.HISTORICAL_SETTLED.getValue(), inst.getStatus())) {
                paid = paid.add(nvl(inst.getInterestAmount()));
            }
        }
        for (FortuneDepositExtraEntity extra : extras) {
            FortuneBillEntity bill = extra.getBillId() == null ? null : billMap.get(extra.getBillId());
            BigDecimal realAmt = (bill != null && !Boolean.TRUE.equals(bill.getRecycleBin()) && bill.getAmount() != null)
                    ? bill.getAmount()
                    : nvl(extra.getAmount());
            paid = paid.add(realAmt);
        }
        return paid.setScale(2, RoundingMode.HALF_UP);
    }

    private boolean isCleanDeposit(FortuneDepositEntity deposit,
                                   List<FortuneDepositInstallmentEntity> installments,
                                   List<FortuneDepositExtraEntity> extras) {
        if (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), deposit.getStatus())) {
            return false;
        }
        if (CollectionUtils.isNotEmpty(extras)) {
            return false;
        }
        return installments.stream()
                .noneMatch(i -> Objects.equals(DepositInstallmentStatusEnum.CONFIRMED.getValue(), i.getStatus()));
    }

    private boolean hasFinancialParamChange(FortuneDepositEntity deposit, FortuneDepositModifyCommand cmd) {
        if (cmd.getBankAccountId() != null && !Objects.equals(cmd.getBankAccountId(), deposit.getBankAccountId())) {
            return true;
        }
        if (cmd.getFundingMode() != null && !Objects.equals(cmd.getFundingMode(), deposit.getFundingMode())) {
            return true;
        }
        if (cmd.getDayCountType() != null && !Objects.equals(cmd.getDayCountType(), deposit.getDayCountType())) {
            return true;
        }
        if (cmd.getPrincipal() != null && cmd.getPrincipal().compareTo(nvl(deposit.getPrincipal())) != 0) {
            return true;
        }
        if (cmd.getAnnualRate() != null && cmd.getAnnualRate().compareTo(nvl(deposit.getAnnualRate())) != 0) {
            return true;
        }
        if (cmd.getStartDate() != null && !Objects.equals(cmd.getStartDate(), deposit.getStartDate())) {
            return true;
        }
        if (cmd.getTermMonths() != null && !Objects.equals(cmd.getTermMonths(), deposit.getTermMonths())) {
            return true;
        }
        if (cmd.getInterestType() != null && !Objects.equals(cmd.getInterestType(), deposit.getInterestType())) {
            return true;
        }
        if (cmd.getPayFrequency() != null && !Objects.equals(cmd.getPayFrequency(), deposit.getPayFrequency())) {
            return true;
        }
        return cmd.getPayDay() != null && !Objects.equals(cmd.getPayDay(), deposit.getPayDay());
    }

    private BatchRelatedContext loadBatchRelatedContext(List<FortuneDepositEntity> deposits, boolean includeFullBillVos) {
        if (CollectionUtils.isEmpty(deposits)) {
            return BatchRelatedContext.empty();
        }
        List<Long> depositIds = deposits.stream().map(FortuneDepositEntity::getDepositId).toList();
        List<FortuneDepositInstallmentEntity> allInsts = installmentRepo.listByDepositIds(depositIds);
        List<FortuneDepositExtraEntity> allExtras = extraRepo.listByDepositIds(depositIds);

        Map<Long, List<FortuneDepositInstallmentEntity>> instByDep = allInsts.stream()
                .collect(Collectors.groupingBy(FortuneDepositInstallmentEntity::getDepositId));
        Map<Long, List<FortuneDepositExtraEntity>> extraByDep = allExtras.stream()
                .collect(Collectors.groupingBy(FortuneDepositExtraEntity::getDepositId));

        Set<Long> billIds = new LinkedHashSet<>();
        Set<Long> accountIds = new LinkedHashSet<>();
        Set<Long> payeeIds = new LinkedHashSet<>();
        Set<Long> categoryIds = new LinkedHashSet<>();

        for (FortuneDepositEntity d : deposits) {
            if (d.getBankAccountId() != null) {
                accountIds.add(d.getBankAccountId());
            }
            if (d.getAccountId() != null) {
                accountIds.add(d.getAccountId());
            }
            if (d.getPayeeId() != null) {
                payeeIds.add(d.getPayeeId());
            }
            if (d.getInterestCategoryId() != null) {
                categoryIds.add(d.getInterestCategoryId());
            }
            if (d.getEarlyInterestBillId() != null) {
                billIds.add(d.getEarlyInterestBillId());
            }
        }
        for (FortuneDepositInstallmentEntity inst : allInsts) {
            if (inst.getInterestBillId() != null) {
                billIds.add(inst.getInterestBillId());
            }
            if (inst.getPrincipalBillId() != null) {
                billIds.add(inst.getPrincipalBillId());
            }
        }
        for (FortuneDepositExtraEntity extra : allExtras) {
            if (extra.getBillId() != null) {
                billIds.add(extra.getBillId());
            }
            if (extra.getAccountId() != null) {
                accountIds.add(extra.getAccountId());
            }
        }

        Map<Long, FortuneBillEntity> billEntityMap = billIds.isEmpty() ? Map.of()
                : billRepo.listByIds(billIds).stream()
                .collect(Collectors.toMap(FortuneBillEntity::getBillId, Function.identity()));
        for (FortuneBillEntity b : billEntityMap.values()) {
            if (b.getAccountId() != null) {
                accountIds.add(b.getAccountId());
            }
        }

        Map<Long, FortuneAccountEntity> accountMap = accountIds.isEmpty() ? Map.of()
                : accountRepo.listByIds(accountIds).stream()
                .collect(Collectors.toMap(FortuneAccountEntity::getAccountId, Function.identity()));
        Map<Long, FortunePayeeEntity> payeeMap = payeeIds.isEmpty() ? Map.of()
                : payeeRepo.listByIds(payeeIds).stream()
                .collect(Collectors.toMap(FortunePayeeEntity::getPayeeId, Function.identity()));
        Map<Long, FortuneCategoryEntity> categoryMap = categoryIds.isEmpty() ? Map.of()
                : categoryRepo.listByIds(categoryIds).stream()
                .collect(Collectors.toMap(FortuneCategoryEntity::getCategoryId, Function.identity()));

        Map<Long, List<String>> fileNamesByBill = new HashMap<>();
        Map<Long, FortuneBillVo> fullBillVoMap = new HashMap<>();

        if (includeFullBillVos && !billIds.isEmpty()) {
            List<FortuneFileEntity> files = fileRepo.list(new LambdaQueryWrapper<FortuneFileEntity>()
                    .in(FortuneFileEntity::getBillId, billIds));
            for (FortuneFileEntity f : files) {
                if (f.getBillId() != null && f.getOriginalName() != null) {
                    fileNamesByBill.computeIfAbsent(f.getBillId(), k -> new ArrayList<>()).add(f.getOriginalName());
                }
            }
            Long bookId = deposits.get(0).getBookId();
            FortuneBillQuery bq = new FortuneBillQuery();
            bq.setBookId(bookId);
            bq.setBillIds(new ArrayList<>(billIds));
            bq.setPageNum(1);
            bq.setPageSize(Math.min(500, Math.max(20, billIds.size())));
            PageDTO<FortuneBillBo> billPage = billService.getPage(bq);
            for (FortuneBillBo bo : billPage.getRows()) {
                fullBillVoMap.put(bo.getBillId(), new FortuneBillVo(bo));
            }
        }

        return new BatchRelatedContext(instByDep, extraByDep, billEntityMap, accountMap,
                payeeMap, categoryMap, fileNamesByBill, fullBillVoMap);
    }

    private FortuneDepositListVo assembleListVo(FortuneDepositEntity d, BatchRelatedContext batch) {
        FortuneDepositListVo vo = new FortuneDepositListVo();
        populateBaseListVo(vo, d, batch);
        return vo;
    }

    private void populateBaseListVo(FortuneDepositListVo vo, FortuneDepositEntity d, BatchRelatedContext batch) {
        List<FortuneDepositInstallmentEntity> insts = batch.installmentsByDeposit.getOrDefault(d.getDepositId(), List.of());
        List<FortuneDepositExtraEntity> extras = batch.extrasByDeposit.getOrDefault(d.getDepositId(), List.of());

        DepositStatusEnum statusEnum = DepositStatusEnum.getEnumByValue(d.getStatus());
        DepositFundingModeEnum fundingEnum = DepositFundingModeEnum.resolveOrDefault(d.getFundingMode());
        DepositDayCountEnum dayCountEnum = DepositDayCountEnum.resolveOrDefault(d.getDayCountType(), d.getCurrencyCode());
        DepositInterestTypeEnum intTypeEnum = DepositInterestTypeEnum.getEnumByValue(
                d.getInterestType() == null ? 1 : d.getInterestType());
        String payFreqDesc = d.getPayFrequency() == null ? null
                : DepositPayFrequencyEnum.getEnumByValue(d.getPayFrequency()).getDescription();

        FortuneAccountEntity bankAcc = d.getBankAccountId() == null ? null : batch.accountMap.get(d.getBankAccountId());
        FortunePayeeEntity payee = d.getPayeeId() == null ? null : batch.payeeMap.get(d.getPayeeId());
        FortuneCategoryEntity cat = d.getInterestCategoryId() == null ? null : batch.categoryMap.get(d.getInterestCategoryId());

        int remainingCount = 0;
        LocalDate nextDue = null;
        BigDecimal nextIntAmt = null;
        for (FortuneDepositInstallmentEntity inst : insts) {
            if (Objects.equals(DepositInstallmentStatusEnum.PENDING.getValue(), inst.getStatus())) {
                remainingCount++;
                if (nextDue == null) {
                    nextDue = inst.getDueDate();
                    nextIntAmt = nvl(inst.getInterestAmount()).setScale(2, RoundingMode.HALF_UP);
                }
            }
        }

        vo.setDepositId(d.getDepositId());
        vo.setBookId(d.getBookId());
        vo.setDepositName(d.getDepositName());
        vo.setStatus(d.getStatus());
        vo.setStatusDesc(statusEnum.getDescription());
        vo.setFundingMode(fundingEnum.getValue());
        vo.setFundingModeDesc(fundingEnum.getDescription());
        vo.setDayCountType(dayCountEnum.getValue());
        vo.setDayCountTypeDesc(dayCountEnum.getDescription());
        vo.setCurrencyCode(d.getCurrencyCode());
        vo.setPrincipal(nvl(d.getPrincipal()).setScale(2, RoundingMode.HALF_UP));
        vo.setAnnualRate(nvl(d.getAnnualRate()).setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP));
        vo.setStartDate(d.getStartDate());
        vo.setMaturityDate(d.getMaturityDate());
        vo.setTermMonths(d.getTermMonths());
        vo.setInterestType(intTypeEnum.getValue());
        vo.setInterestTypeDesc(intTypeEnum.getDescription());
        vo.setPayFrequency(d.getPayFrequency());
        vo.setPayFrequencyDesc(payFreqDesc);
        vo.setPayDay(d.getPayDay());
        vo.setBankAccountId(d.getBankAccountId());
        vo.setBankAccountName(bankAcc != null ? bankAcc.getAccountName() : null);
        vo.setPayeeId(d.getPayeeId());
        vo.setPayeeName(payee != null ? payee.getPayeeName() : null);
        vo.setInterestCategoryId(d.getInterestCategoryId());
        vo.setInterestCategoryName(cat != null ? cat.getCategoryName() : DepositConstants.INTEREST_CATEGORY_NAME);
        vo.setDepositAccountId(d.getAccountId());
        vo.setInstallmentCount(d.getInstallmentCount());
        vo.setTotalInterest(nvl(d.getTotalInterest()).setScale(2, RoundingMode.HALF_UP));
        vo.setReceivedInterest(DepositShareSnapshotAssembler.computeNetReceivedInterest(
                d, insts, extras, batch.billEntityMap));
        vo.setRemainingInstallmentCount(remainingCount);
        vo.setNextDueDate(nextDue);
        vo.setNextInterestAmount(nextIntAmt);
        vo.setCleanEditable(isCleanDeposit(d, insts, extras));
        vo.setRemark(d.getRemark());
    }

    private FortuneDepositDetailVo assembleDetailVo(FortuneDepositEntity d, BatchRelatedContext batch) {
        FortuneDepositDetailVo vo = new FortuneDepositDetailVo();
        populateBaseListVo(vo, d, batch);

        LocalDate today = LocalDate.now();
        LocalDate endRef = Objects.equals(DepositStatusEnum.MATURED.getValue(), d.getStatus()) && d.getMaturityDate() != null
                ? d.getMaturityDate()
                : (Objects.equals(DepositStatusEnum.EARLY_WITHDRAWN.getValue(), d.getStatus()) && d.getEarlyWithdrawDate() != null
                ? d.getEarlyWithdrawDate() : today);

        long heldDays = d.getStartDate() == null ? 0L : Math.max(0L, ChronoUnit.DAYS.between(d.getStartDate(), endRef));
        long remainingDays = (!Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus()) || d.getMaturityDate() == null)
                ? 0L : Math.max(0L, ChronoUnit.DAYS.between(today, d.getMaturityDate()));

        vo.setMaturityPrincipal(Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus())
                ? vo.getPrincipal() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        vo.setHeldDays(heldDays);
        vo.setRemainingDays(remainingDays);
        vo.setEarlyWithdrawDate(d.getEarlyWithdrawDate());
        vo.setEarlyWithdrawRate(d.getEarlyWithdrawRate() == null ? null
                : d.getEarlyWithdrawRate().setScale(DepositConstants.RATE_SCALE, RoundingMode.HALF_UP));
        vo.setEarlyInterest(d.getEarlyInterest() == null ? null
                : d.getEarlyInterest().setScale(2, RoundingMode.HALF_UP));
        vo.setRecoveredInterest(d.getRecoveredInterest() == null ? null
                : d.getRecoveredInterest().setScale(2, RoundingMode.HALF_UP));

        LocalDate confirmWindowMax = today.plusDays(DepositConstants.CONFIRM_WINDOW_DAYS);
        List<FortuneDepositInstallmentEntity> insts = batch.installmentsByDeposit.getOrDefault(d.getDepositId(), List.of());
        List<FortuneDepositDetailVo.InstallmentVo> instVos = new ArrayList<>(insts.size());

        for (FortuneDepositInstallmentEntity inst : insts) {
            FortuneDepositDetailVo.InstallmentVo ivo = new FortuneDepositDetailVo.InstallmentVo();
            ivo.setInstallmentId(inst.getInstallmentId());
            ivo.setSeq(inst.getSeq());
            ivo.setPeriodStart(inst.getPeriodStart());
            ivo.setDueDate(inst.getDueDate());
            ivo.setDays(inst.getDays());
            ivo.setInterestAmount(nvl(inst.getInterestAmount()).setScale(2, RoundingMode.HALF_UP));
            ivo.setPrincipalAmount(nvl(inst.getPrincipalAmount()).setScale(2, RoundingMode.HALF_UP));
            ivo.setStatus(inst.getStatus());
            ivo.setStatusDesc(DepositInstallmentStatusEnum.getEnumByValue(inst.getStatus()).getDescription());
            ivo.setConfirmDate(inst.getConfirmDate());
            ivo.setInterestBillId(inst.getInterestBillId());
            ivo.setPrincipalBillId(inst.getPrincipalBillId());

            boolean canConfirm = Objects.equals(DepositStatusEnum.ACTIVE.getValue(), d.getStatus())
                    && Objects.equals(DepositInstallmentStatusEnum.PENDING.getValue(), inst.getStatus())
                    && (inst.getDueDate() == null || !inst.getDueDate().isAfter(confirmWindowMax));
            ivo.setCanConfirmNow(canConfirm);

            Long primaryBillId = inst.getInterestBillId() != null ? inst.getInterestBillId() : inst.getPrincipalBillId();
            if (primaryBillId != null) {
                FortuneBillEntity billEntity = batch.billEntityMap.get(primaryBillId);
                FortuneBillVo fullBill = batch.fullBillVoMap.get(primaryBillId);
                if (billEntity != null) {
                    if (inst.getInterestBillId() != null) {
                        ivo.setActualAmount(nvl(billEntity.getAmount()).setScale(2, RoundingMode.HALF_UP));
                    } else {
                        ivo.setActualAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                    }
                    FortuneAccountEntity acc = billEntity.getAccountId() == null
                            ? null : batch.accountMap.get(billEntity.getAccountId());
                    ivo.setAccountName(acc != null ? acc.getAccountName() : vo.getBankAccountName());
                    ivo.setTradeTime(billEntity.getTradeTime());
                    ivo.setRemark(billEntity.getRemark());
                }
                ivo.setFileNames(batch.fileNamesByBill.getOrDefault(primaryBillId, List.of()));
                if (inst.getInterestBillId() != null) {
                    ivo.setBill(fullBill);
                }
            }
            instVos.add(ivo);
        }
        vo.setInstallments(instVos);

        List<FortuneDepositExtraEntity> extras = batch.extrasByDeposit.getOrDefault(d.getDepositId(), List.of());
        List<FortuneDepositDetailVo.ExtraVo> extraVos = new ArrayList<>(extras.size());
        for (FortuneDepositExtraEntity extra : extras) {
            FortuneDepositDetailVo.ExtraVo evo = new FortuneDepositDetailVo.ExtraVo();
            evo.setExtraId(extra.getExtraId());
            FortuneBillEntity billEntity = extra.getBillId() == null ? null : batch.billEntityMap.get(extra.getBillId());
            BigDecimal actualAmt = (billEntity != null && billEntity.getAmount() != null)
                    ? billEntity.getAmount() : nvl(extra.getAmount());
            evo.setAmount(actualAmt.setScale(2, RoundingMode.HALF_UP));
            evo.setBillId(extra.getBillId());
            evo.setReceivedDate(billEntity != null && billEntity.getTradeTime() != null
                    ? billEntity.getTradeTime() : extra.getReceivedDate());
            evo.setAccountId(extra.getAccountId());
            FortuneAccountEntity acc = extra.getAccountId() == null ? null : batch.accountMap.get(extra.getAccountId());
            evo.setAccountName(acc != null ? acc.getAccountName() : null);
            evo.setRemark(billEntity != null ? billEntity.getRemark() : extra.getRemark());
            evo.setFileNames(extra.getBillId() == null ? List.of()
                    : batch.fileNamesByBill.getOrDefault(extra.getBillId(), List.of()));
            evo.setBill(extra.getBillId() == null ? null : batch.fullBillVoMap.get(extra.getBillId()));
            extraVos.add(evo);
        }
        vo.setExtras(extraVos);
        return vo;
    }

    private FortuneBookEntity requireBook(Long bookId) {
        if (bookId == null) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "账本ID不能为空");
        }
        FortuneBookEntity book = bookRepo.getById(bookId);
        if (book == null) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, bookId, "账本");
        }
        return book;
    }

    private FortuneBookEntity requireUsableBook(Long bookId) {
        FortuneBookEntity book = requireBook(bookId);
        if (!Boolean.TRUE.equals(book.getEnable()) || Boolean.TRUE.equals(book.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "账本已停用或处于回收站，无法操作存单");
        }
        return book;
    }

    private FortuneDepositEntity requireDeposit(Long bookId, Long depositId) {
        FortuneDepositEntity deposit = depositRepo.getByBookAndDepositId(bookId, depositId);
        if (deposit == null) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_NOT_FOUND);
        }
        return deposit;
    }

    private FortuneAccountEntity validateAndLoadBankAccount(Long groupId,
                                                            Long bankAccountId,
                                                            DepositFundingModeEnum fundingMode) {
        FortuneAccountEntity acc = accountRepo.getById(bankAccountId);
        if (acc == null
                || !Objects.equals(acc.getGroupId(), groupId)
                || !Objects.equals(AccountTypeEnum.CURRENT.getValue(), acc.getAccountType())
                || !Boolean.TRUE.equals(acc.getEnable())
                || Boolean.TRUE.equals(acc.getRecycleBin())
                || !Boolean.TRUE.equals(acc.getCanIncome())
                || !Boolean.TRUE.equals(acc.getCanTransferIn())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BANK_ACCOUNT_INVALID);
        }
        if (fundingMode == DepositFundingModeEnum.TRANSFER_FROM_CARD && !Boolean.TRUE.equals(acc.getCanTransferOut())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BANK_ACCOUNT_INVALID);
        }
        return acc;
    }

    private FortuneAccountEntity validateAndLoadReceivingBankAccount(Long groupId, Long bankAccountId) {
        FortuneAccountEntity acc = bankAccountId == null ? null : accountRepo.getById(bankAccountId);
        if (acc == null
                || !Objects.equals(acc.getGroupId(), groupId)
                || !Objects.equals(AccountTypeEnum.CURRENT.getValue(), acc.getAccountType())
                || !Boolean.TRUE.equals(acc.getEnable())
                || Boolean.TRUE.equals(acc.getRecycleBin())
                || !Boolean.TRUE.equals(acc.getCanIncome())
                || !Boolean.TRUE.equals(acc.getCanTransferIn())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_BANK_ACCOUNT_INVALID);
        }
        return acc;
    }

    private void validateOptionalPayee(Long bookId, Long payeeId) {
        if (payeeId == null) {
            return;
        }
        FortunePayeeEntity payee = payeeRepo.getById(payeeId);
        if (payee == null
                || !Objects.equals(bookId, payee.getBookId())
                || !Boolean.TRUE.equals(payee.getEnable())
                || Boolean.TRUE.equals(payee.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "所选发卡机构不存在、已停用或不属于当前账本");
        }
    }

    private Long resolvePayeeWithFallback(Long bookId, Long payeeId) {
        if (payeeId == null) {
            return null;
        }
        FortunePayeeEntity payee = payeeRepo.getById(payeeId);
        if (payee != null
                && Objects.equals(bookId, payee.getBookId())
                && Boolean.TRUE.equals(payee.getEnable())
                && !Boolean.TRUE.equals(payee.getRecycleBin())) {
            return payee.getPayeeId();
        }
        log.warn("[存单发卡机构软回退] 原绑定发卡机构不可用(bookId={}, payeeId={})，派生流水自动降级为空交易对象", bookId, payeeId);
        return null;
    }

    private static DepositFundingModeEnum parseFundingMode(Integer fundingMode) {
        try {
            return DepositFundingModeEnum.resolveOrDefault(fundingMode);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID, "不支持的存单入账方式");
        }
    }

    private static String resolveDepositName(String rawName, LocalDate startDate) {
        String trimmed = StringUtils.trimToNull(rawName);
        if (trimmed != null) {
            return trimmed;
        }
        return DepositConstants.DEFAULT_DEPOSIT_NAME_PREFIX + startDate;
    }

    private static String computeAddRequestHash(FortuneDepositAddCommand cmd) {
        String canonical = String.join("|",
                String.valueOf(cmd.getBookId()),
                StringUtils.trimToEmpty(cmd.getDepositName()),
                String.valueOf(cmd.getBankAccountId()),
                String.valueOf(cmd.getPayeeId()),
                String.valueOf(cmd.getInterestCategoryId()),
                String.valueOf(cmd.getFundingMode() == null ? 1 : cmd.getFundingMode()),
                String.valueOf(cmd.getMarkHistoricalInstallmentsSettled()),
                String.valueOf(cmd.getDayCountType()),
                cmd.getPrincipal() == null ? "" : cmd.getPrincipal().stripTrailingZeros().toPlainString(),
                cmd.getAnnualRate() == null ? "" : cmd.getAnnualRate().stripTrailingZeros().toPlainString(),
                String.valueOf(cmd.getStartDate()),
                String.valueOf(cmd.getTermMonths()),
                String.valueOf(cmd.getInterestType()),
                String.valueOf(cmd.getPayFrequency()),
                String.valueOf(cmd.getPayDay()),
                StringUtils.trimToEmpty(cmd.getRemark()));
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private BigDecimal tryConvertQuietly(BigDecimal amount,
                                         String sourceCurrency,
                                         String targetCurrency,
                                         List<CurrencyTemplateBo> rateList) {
        try {
            return FortuneCurrencyValidator.convertCurrency(amount, sourceCurrency, targetCurrency, rateList);
        } catch (ApiException ex) {
            if (Objects.equals(ex.getErrorCode(), ErrorCode.Business.APR_NOT_FOUND)
                    || Objects.equals(ex.getErrorCode(), ErrorCode.Business.INVALID_EXCHANGE_RATE)) {
                return null;
            }
            throw ex;
        }
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static class OverviewCurrencyAgg {
        int activeCount = 0;
        BigDecimal principal = BigDecimal.ZERO;
        BigDecimal expectedInterest = BigDecimal.ZERO;
        BigDecimal rateNumerator = BigDecimal.ZERO;
    }

    private record BatchRelatedContext(
            Map<Long, List<FortuneDepositInstallmentEntity>> installmentsByDeposit,
            Map<Long, List<FortuneDepositExtraEntity>> extrasByDeposit,
            Map<Long, FortuneBillEntity> billEntityMap,
            Map<Long, FortuneAccountEntity> accountMap,
            Map<Long, FortunePayeeEntity> payeeMap,
            Map<Long, FortuneCategoryEntity> categoryMap,
            Map<Long, List<String>> fileNamesByBill,
            Map<Long, FortuneBillVo> fullBillVoMap
    ) {
        static BatchRelatedContext empty() {
            return new BatchRelatedContext(Map.of(), Map.of(), Map.of(), Map.of(),
                    Map.of(), Map.of(), Map.of(), Map.of());
        }
    }
}
