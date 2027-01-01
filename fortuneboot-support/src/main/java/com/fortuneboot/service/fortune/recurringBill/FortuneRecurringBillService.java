package com.fortuneboot.service.fortune.recurringBill;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleModifyCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillLogEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.query.fortune.FortuneRecurringBillRuleQuery;
import com.fortuneboot.factory.fortune.factory.FortuneAccountFactory;
import com.fortuneboot.factory.fortune.factory.FortuneBillFactory;
import com.fortuneboot.factory.fortune.factory.FortuneBookFactory;
import com.fortuneboot.factory.fortune.factory.FortuneCategoryFactory;
import com.fortuneboot.factory.fortune.factory.FortuneMemberFactory;
import com.fortuneboot.factory.fortune.factory.FortunePayeeFactory;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.factory.FortuneTagFactory;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneMemberModel;
import com.fortuneboot.factory.fortune.model.FortunePayeeModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.repository.fortune.FortuneRecurringBillLogRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.service.fortune.FortuneBillExtraCategoryValidator;
import com.fortuneboot.service.fortune.FortuneCurrencyValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.quartz.CronExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 周期记账服务
 *
 * @author zhangchi118
 * @date 2025/6/30 20:49
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneRecurringBillService {

    private final FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    private final FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    private final FortuneRecurringBillLogRepo fortuneRecurringBillLogRepo;

    private final FortuneRecurringBillScheduleService scheduleService;
    private final FortuneRecurringBillRecoveryService recoveryService;
    private final FortuneBillExtraCategoryValidator extraCategoryValidator;
    private final FortuneBookFactory fortuneBookFactory;
    private final FortuneAccountFactory fortuneAccountFactory;
    private final FortuneCategoryFactory fortuneCategoryFactory;
    private final FortunePayeeFactory fortunePayeeFactory;
    private final FortuneTagFactory fortuneTagFactory;
    private final FortuneMemberFactory fortuneMemberFactory;
    private final FortuneBillFactory fortuneBillFactory;
    private final ApplicationScopeBo applicationScopeBo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.service.fortune.order.FinanceOrderScopeLock financeOrderScopeLock;

    public IPage<FortuneRecurringBillRuleEntity> getRulePage(FortuneRecurringBillRuleQuery query) {
        return fortuneRecurringBillRuleRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneRecurringBillLogEntity> getLogByRuleId(Long bookId, Long ruleId) {
        FortuneRecurringBillRuleModel ruleModel = fortuneRecurringBillRuleFactory.loadById(ruleId);
        ruleModel.checkBookId(bookId);
        return fortuneRecurringBillLogRepo.getByRuleId(ruleId);
    }

    private static final long MAX_RULES_PER_BOOK = 100L;

    private Long resolveGroupIdOrNull(Long bookId) {
        if (bookId == null || fortuneBookFactory == null) {
            return null;
        }
        return fortuneBookFactory.loadById(bookId).getGroupId();
    }

    /**
     * 事务外预解析 groupId，进入写事务首条 SQL 先获取分组排他行锁，
     * 消除 MySQL REPEATABLE READ 下与删除账户/分类（FortuneRecurringBillReferenceGuard）、百条配额上限及定时执行器的并发竞态
     */
    private void executeWithGroupLock(Long preGroupId, Runnable action) {
        Runnable lockedAction = () -> {
            if (financeOrderScopeLock != null && preGroupId != null) {
                financeOrderScopeLock.lockGroup(preGroupId);
            }
            action.run();
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> lockedAction.run());
        } else {
            lockedAction.run();
        }
    }

    public void addNewRule(FortuneRecurringBillRuleAddCommand addCommand) {
        Long preGroupId = resolveGroupIdOrNull(addCommand.getBookId());
        executeWithGroupLock(preGroupId, () -> {
            validateBillRequest(addCommand.getBookId(), addCommand.getBillRequest(), preGroupId);
            long existingCount = fortuneRecurringBillRuleRepo.count(
                    new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                            .eq(FortuneRecurringBillRuleEntity::getBookId, addCommand.getBookId())
            );
            if (existingCount >= MAX_RULES_PER_BOOK) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "单个账本最多允许创建 " + MAX_RULES_PER_BOOK + " 条周期记账规则");
            }
            FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.create();
            rule.loadAddCommand(addCommand);
            rule.validateDateRange();
            rule.checkCronValid();
            if (Boolean.TRUE.equals(rule.getEnable())) {
                rule.ensureCanBeEnabled();
                rule.setLastRecoveryCheck(LocalDateTime.now());
            }
            rule.insert();
            if (Boolean.TRUE.equals(rule.getEnable())) {
                scheduleService.scheduleJob(rule);
            }
            log.info("[周期记账] 新增周期规则成功, bookId={}, ruleId={}, ruleName={}, cron={}, enable={}",
                    rule.getBookId(), rule.getRuleId(), rule.getRuleName(), rule.getCronExpression(), rule.getEnable());
        });
    }

    public void modifyRule(FortuneRecurringBillRuleModifyCommand modifyCommand) {
        Long preGroupId = resolveGroupIdOrNull(modifyCommand.getBookId());
        executeWithGroupLock(preGroupId, () -> {
            validateBillRequest(modifyCommand.getBookId(), modifyCommand.getBillRequest(), preGroupId);
            FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(modifyCommand.getRuleId());
            rule.checkBookId(modifyCommand.getBookId());
            boolean wasEnabled = Boolean.TRUE.equals(rule.getEnable());
            String previousCron = rule.getCronExpression();
            java.time.LocalDate previousStartDate = rule.getStartDate();
            rule.loadModifyCommand(modifyCommand);
            rule.validateDateRange();
            rule.checkCronValid();
            if (Boolean.TRUE.equals(rule.getEnable())) {
                rule.ensureCanBeEnabled();
            }
            boolean scheduleChanged = !Objects.equals(previousCron, rule.getCronExpression())
                    || !Objects.equals(previousStartDate, rule.getStartDate());
            // 置空运行态字段防覆盖；当规则从“停用 -> 启用”切换，或在启用态下修改了 Cron 周期 / 开始日期时，
            // 必须同步将 lastRecoveryCheck 推进至当前时刻，防止下次服务重启按新 Cron 回放历史区间造成误补账扣款
            rule.setExecutedCount(null);
            rule.setLastExecutedTime(null);
            rule.setNextExecutionTime(null);
            rule.setLastRecoveryCheck(Boolean.TRUE.equals(rule.getEnable()) && (!wasEnabled || scheduleChanged)
                    ? LocalDateTime.now() : null);
            rule.updateById();
            if (Objects.isNull(rule.getStartDate())
                    || Objects.isNull(rule.getEndDate())
                    || Objects.isNull(rule.getMaxExecutions())
                    || Objects.isNull(rule.getRecoveryStrategy())
                    || Objects.isNull(rule.getMaxRecoveryCount())
                    || Objects.isNull(rule.getRemark())) {
                fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                        .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                        .set(Objects.isNull(rule.getStartDate()), FortuneRecurringBillRuleEntity::getStartDate, null)
                        .set(Objects.isNull(rule.getEndDate()), FortuneRecurringBillRuleEntity::getEndDate, null)
                        .set(Objects.isNull(rule.getMaxExecutions()), FortuneRecurringBillRuleEntity::getMaxExecutions, null)
                        .set(Objects.isNull(rule.getRecoveryStrategy()), FortuneRecurringBillRuleEntity::getRecoveryStrategy, null)
                        .set(Objects.isNull(rule.getMaxRecoveryCount()), FortuneRecurringBillRuleEntity::getMaxRecoveryCount, null)
                        .set(Objects.isNull(rule.getRemark()), FortuneRecurringBillRuleEntity::getRemark, ""));
            }
            if (Boolean.TRUE.equals(rule.getEnable())) {
                scheduleService.scheduleJob(rule);
            } else {
                scheduleService.deleteJob(rule.getRuleId());
            }
            log.info("[周期记账] 修改周期规则成功, bookId={}, ruleId={}, ruleName={}, cron={}, enable={}",
                    rule.getBookId(), rule.getRuleId(), rule.getRuleName(), rule.getCronExpression(), rule.getEnable());
        });
    }

    public void removeRule(Long bookId, Long ruleId) {
        Long preGroupId = resolveGroupIdOrNull(bookId);
        executeWithGroupLock(preGroupId, () -> {
            FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
            rule.checkBookId(bookId);
            rule.deleteById();
            scheduleService.deleteJob(ruleId);
            log.info("[周期记账] 删除周期规则成功, bookId={}, ruleId={}", bookId, ruleId);
        });
    }

    public void enableRule(Long bookId, Long ruleId) {
        Long preGroupId = resolveGroupIdOrNull(bookId);
        executeWithGroupLock(preGroupId, () -> {
            FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
            rule.checkBookId(bookId);
            FortuneBookModel bookModel = fortuneBookFactory.loadById(bookId);
            if (preGroupId != null) {
                bookModel.checkGroupId(preGroupId);
            }
            bookModel.checkUsable();
            rule.ensureCanBeEnabled();
            boolean wasEnabled = Boolean.TRUE.equals(rule.getEnable());
            LocalDateTime now = LocalDateTime.now();
            rule.setEnable(Boolean.TRUE);
            if (!wasEnabled) {
                rule.setLastRecoveryCheck(now);
            }
            // 从停用状态重新启用时同步推进 lastRecoveryCheck，避免后续服务重启把停用期周期追溯补生账单
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, ruleId)
                    .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.TRUE)
                    .set(!wasEnabled, FortuneRecurringBillRuleEntity::getLastRecoveryCheck, now));
            scheduleService.scheduleJob(rule);
            log.info("[周期记账] 启用周期规则成功, bookId={}, ruleId={}, wasEnabled={}", bookId, ruleId, wasEnabled);
        });
    }

    public void disableRule(Long bookId, Long ruleId) {
        Long preGroupId = resolveGroupIdOrNull(bookId);
        executeWithGroupLock(preGroupId, () -> {
            FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
            rule.checkBookId(bookId);
            rule.setEnable(Boolean.FALSE);
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, ruleId)
                    .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE));
            scheduleService.deleteJob(ruleId);
            log.info("[周期记账] 停用周期规则成功, bookId={}, ruleId={}", bookId, ruleId);
        });
    }

    /**
     * 当所属分组或账本从停用/回收站状态重新恢复可用时，同步将下属已启用周期规则的补偿水位线推进至当前时刻，
     * 防止后续服务重启把分组/账本停用窗口期内的历史账期一次性追溯扣款。
     */
    public void advanceRecoveryBaselineByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<Long> cleanBookIds = bookIds.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanBookIds.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .in(FortuneRecurringBillRuleEntity::getBookId, chunk)
                    .eq(FortuneRecurringBillRuleEntity::getEnable, Boolean.TRUE)
                    .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, now));
        }
    }

    /**
     * 应用启动时初始化
     */
    @Async(com.fortuneboot.config.AsyncConfig.ASYNC_EXECUTOR_NAME)
    @EventListener(ApplicationReadyEvent.class)
    public void initRecurringBills() {
        log.info("开始初始化周期记账任务...");

        List<FortuneRecurringBillRuleModel> rules = fortuneRecurringBillRuleFactory.loadAllEnable();
        int successCount = 0;

        for (FortuneRecurringBillRuleModel rule : rules) {
            try {
                // 补偿与调度异常隔离：补偿失败不应阻断正常定时任务注册
                try {
                    recoveryService.performRecovery(rule);
                    updateRecoveryCheckTime(rule.getRuleId(), LocalDateTime.now());
                } catch (Exception recoveryEx) {
                    log.error("周期记账补偿失败，仍继续尝试注册定时任务，规则ID: {}", rule.getRuleId(), recoveryEx);
                }
                FortuneRecurringBillRuleModel latest = fortuneRecurringBillRuleFactory.loadById(rule.getRuleId());
                if (Boolean.TRUE.equals(latest.getEnable())) {
                    scheduleService.scheduleJob(latest);
                } else {
                    scheduleService.deleteJob(latest.getRuleId());
                }
                successCount++;
            } catch (ApiException apiEx) {
                if (ErrorCode.Business.COMMON_OBJECT_NOT_FOUND.equals(apiEx.getErrorCode())) {
                    scheduleService.deleteJob(rule.getRuleId());
                    log.info("初始化周期记账期间规则已被并发删除，已清理残留调度并跳过，规则ID: {}", rule.getRuleId());
                } else {
                    log.error("初始化周期记账规则失败，规则ID: {}", rule.getRuleId(), apiEx);
                }
            } catch (Exception e) {
                log.error("初始化周期记账规则失败，规则ID: {}", rule.getRuleId(), e);
            }
        }

        log.info("周期记账任务初始化完成，共加载{}个任务，成功{}个", rules.size(), successCount);
    }

    private void updateRecoveryCheckTime(Long ruleId, LocalDateTime checkTime) {
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, ruleId)
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, checkTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeByBookIds(List<Long> bookIds) {
        if (CollectionUtils.isEmpty(bookIds)) {
            return;
        }
        List<Long> cleanBookIds = bookIds.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanBookIds.isEmpty()) {
            return;
        }
        List<FortuneRecurringBillRuleEntity> rules = new java.util.ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            rules.addAll(fortuneRecurringBillRuleRepo.list(
                    new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                            .in(FortuneRecurringBillRuleEntity::getBookId, chunk)));
        }
        if (CollectionUtils.isEmpty(rules)) {
            return;
        }
        List<Long> ruleIds = rules.stream().map(FortuneRecurringBillRuleEntity::getRuleId).filter(Objects::nonNull).distinct().toList();
        for (Long ruleId : ruleIds) {
            scheduleService.deleteJob(ruleId);
        }
        for (int start = 0; start < ruleIds.size(); start += 500) {
            List<Long> chunk = ruleIds.subList(start, Math.min(start + 500, ruleIds.size()));
            fortuneRecurringBillLogRepo.remove(
                    new LambdaQueryWrapper<FortuneRecurringBillLogEntity>()
                            .in(FortuneRecurringBillLogEntity::getRuleId, chunk));
            fortuneRecurringBillRuleRepo.removeBatchByIds(chunk);
        }
    }

    private void validateBillRequest(Long ruleBookId, FortuneBillAddCommand billRequest, Long expectedGroupId) {
        if (Objects.isNull(billRequest)) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "周期记账账单请求参数不能为空");
        }
        if (Objects.equals(billRequest.getBillType(), BillTypeEnum.REFUND.getValue())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "周期记账不支持关联退款类型");
        }
        validateBillRequestBookId(ruleBookId, billRequest);

        FortuneBookModel bookModel = fortuneBookFactory.loadById(ruleBookId);
        if (expectedGroupId != null) {
            bookModel.checkGroupId(expectedGroupId);
        }
        bookModel.checkUsable();

        extraCategoryValidator.validate(billRequest);
        extraCategoryValidator.validateCommandSemantics(billRequest);

        FortuneBillModel billProbe = fortuneBillFactory.create();
        billProbe.loadAddCommand(billRequest);
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billRequest.getBillType());

        FortuneAccountModel fromAccount = null;
        if (Objects.nonNull(billRequest.getAccountId())) {
            fromAccount = fortuneAccountFactory.loadById(billRequest.getAccountId());
            fromAccount.checkGroupId(bookModel.getGroupId());
            fromAccount.checkEnable();
            if (billTypeEnum == BillTypeEnum.EXPENSE) {
                fromAccount.checkCanExpense();
            } else if (billTypeEnum == BillTypeEnum.INCOME || billTypeEnum == BillTypeEnum.PROFIT) {
                fromAccount.checkCanIncome();
            } else if (billTypeEnum == BillTypeEnum.TRANSFER) {
                fromAccount.checkCanTransferOut();
            }
        }

        FortuneAccountModel toAccount = null;
        if (Objects.nonNull(billRequest.getToAccountId())) {
            toAccount = fortuneAccountFactory.loadById(billRequest.getToAccountId());
            toAccount.checkGroupId(bookModel.getGroupId());
            toAccount.checkEnable();
            if (billTypeEnum == BillTypeEnum.TRANSFER) {
                toAccount.checkCanTransferIn();
            }
        }

        if (billTypeEnum == BillTypeEnum.TRANSFER) {
            if (fromAccount == null || toAccount == null
                    || StringUtils.isBlank(fromAccount.getCurrencyCode())
                    || StringUtils.isBlank(toAccount.getCurrencyCode())) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "转账周期记账必须同时指定有效的转出账户与转入账户");
            }
            BigDecimal amount = billRequest.getAmount();
            BigDecimal converted = FortuneCurrencyValidator.convertCurrency(
                    amount,
                    fromAccount.getCurrencyCode(),
                    toAccount.getCurrencyCode(),
                    applicationScopeBo.getCurrencyTemplateBoList()
            );
            if (converted != null && !fromAccount.getCurrencyCode().trim().equalsIgnoreCase(toAccount.getCurrencyCode().trim())) {
                converted = converted.setScale(2, RoundingMode.HALF_UP);
            }
            extraCategoryValidator.validateNetAmount(billRequest, amount, converted);
        } else if (CollectionUtils.isNotEmpty(billRequest.getCategoryAmountPair())) {
            if (billRequest.getCategoryAmountPair().stream()
                    .anyMatch(p -> p == null || p.getCategoryId() == null || p.getAmount() == null)) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "周期记账分类明细存在空项");
            }
            BigDecimal amount = billRequest.getCategoryAmountPair().stream()
                    .map(CategoryAmountDTO::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            extraCategoryValidator.validateNetAmount(billRequest, amount, amount);

            List<Long> distinctCategoryIds = billRequest.getCategoryAmountPair().stream()
                    .map(CategoryAmountDTO::getCategoryId)
                    .distinct()
                    .toList();
            List<FortuneCategoryModel> categoryModels = fortuneCategoryFactory.loadByIds(distinctCategoryIds);
            if (categoryModels.size() != distinctCategoryIds.size()
                    || categoryModels.stream().anyMatch(c -> !Objects.equals(c.getBookId(), ruleBookId))) {
                throw new ApiException(ErrorCode.Business.BILL_CATEGORY_NOT_EXIST);
            }
            Integer expectedCategoryType = billTypeEnum == BillTypeEnum.EXPENSE
                    ? CategoryTypeEnum.EXPENSE.getValue()
                    : CategoryTypeEnum.INCOME.getValue();
            if (categoryModels.stream().anyMatch(c -> !Objects.equals(c.getCategoryType(), expectedCategoryType))) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "账单分类类型与账单收支类型不匹配");
            }
            billProbe.checkCategoryListEnable(categoryModels);
        }

        if (CollectionUtils.isNotEmpty(billRequest.getExtras())) {
            List<Long> extraCatIds = billRequest.getExtras().stream()
                    .map(FortuneBillExtraAddCommand::getCategoryId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (CollectionUtils.isNotEmpty(extraCatIds)) {
                List<FortuneCategoryModel> extraCats = fortuneCategoryFactory.loadByIds(extraCatIds);
                if (extraCats.size() != extraCatIds.size()
                        || extraCats.stream().anyMatch(c -> !Objects.equals(c.getBookId(), ruleBookId))) {
                    throw new ApiException(ErrorCode.Business.BILL_CATEGORY_NOT_EXIST);
                }
                billProbe.checkCategoryListEnable(extraCats);
            }
        }

        if (Objects.nonNull(billRequest.getPayeeId())) {
            FortunePayeeModel payee = fortunePayeeFactory.loadById(billRequest.getPayeeId());
            billProbe.checkPayeeExist(payee);
            if (!Objects.equals(payee.getBookId(), ruleBookId)) {
                throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
            }
            billProbe.checkPayeeEnable(payee);
        }

        if (CollectionUtils.isNotEmpty(billRequest.getTagIdList())) {
            if (billRequest.getTagIdList().stream().anyMatch(Objects::isNull)) {
                throw new ApiException(ErrorCode.Business.BILL_TAG_NOT_EXIST);
            }
            List<Long> distinctTagIds = billRequest.getTagIdList().stream().distinct().toList();
            List<FortuneTagModel> tagModels = fortuneTagFactory.loadByIds(distinctTagIds);
            if (tagModels.size() != distinctTagIds.size()
                    || tagModels.stream().anyMatch(t -> !Objects.equals(t.getBookId(), ruleBookId))) {
                throw new ApiException(ErrorCode.Business.BILL_TAG_NOT_EXIST);
            }
            billProbe.checkTagListEnable(tagModels);
        }

        if (CollectionUtils.isNotEmpty(billRequest.getMemberIdList())) {
            if (billRequest.getMemberIdList().stream().anyMatch(Objects::isNull)) {
                throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billRequest.getMemberIdList(), "家庭成员");
            }
            List<Long> distinctMemberIds = billRequest.getMemberIdList().stream().distinct().toList();
            List<FortuneMemberModel> memberModels = fortuneMemberFactory.loadByIds(distinctMemberIds);
            if (memberModels.size() != distinctMemberIds.size()
                    || memberModels.stream().anyMatch(m -> !Objects.equals(m.getBookId(), ruleBookId))) {
                throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, distinctMemberIds, "家庭成员");
            }
            billProbe.checkMemberListEnable(memberModels);
        }
    }

    private void validateBillRequestBookId(Long ruleBookId, FortuneBillAddCommand billRequest) {
        if (Objects.isNull(billRequest)) {
            return;
        }
        BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(billRequest.getBillType());
        if (billTypeEnum == null || billTypeEnum == BillTypeEnum.ADJUST || billTypeEnum == BillTypeEnum.LOSS) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_ILLEGAL, String.valueOf(billRequest.getBillType()));
        }
        if (BillTypeEnum.isOrderManagedValue(billRequest.getBillType()) || Objects.nonNull(billRequest.getOrderId())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "周期记账不支持单据类流水");
        }
        if (Objects.isNull(billRequest.getBookId())) {
            billRequest.setBookId(ruleBookId);
            return;
        }
        if (!Objects.equals(ruleBookId, billRequest.getBookId())) {
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_BOOK_NOT_MATCH);
        }
    }

    public Boolean checkCronExpression(String cronExpression) {
        return CronExpression.isValidExpression(cronExpression);
    }
}