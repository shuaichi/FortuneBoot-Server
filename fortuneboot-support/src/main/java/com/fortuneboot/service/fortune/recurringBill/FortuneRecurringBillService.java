package com.fortuneboot.service.fortune.recurringBill;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillLogEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.query.fortune.FortuneRecurringBillRuleQuery;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.repository.fortune.FortuneRecurringBillLogRepo;
import com.fortuneboot.service.fortune.FortuneBillExtraCategoryValidator;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.quartz.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
@AllArgsConstructor
public class FortuneRecurringBillService {

    private final FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    private final FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    private final FortuneRecurringBillLogRepo fortuneRecurringBillLogRepo;

    private final FortuneRecurringBillScheduleService scheduleService;
    private final FortuneRecurringBillRecoveryService recoveryService;
    private final FortuneBillExtraCategoryValidator extraCategoryValidator;

    public IPage<FortuneRecurringBillRuleEntity> getRulePage(FortuneRecurringBillRuleQuery query) {
        return fortuneRecurringBillRuleRepo.page(query.toPage(), query.addQueryCondition());
    }

    public List<FortuneRecurringBillLogEntity> getLogByRuleId(Long bookId, Long ruleId) {
        FortuneRecurringBillRuleModel ruleModel = fortuneRecurringBillRuleFactory.loadById(ruleId);
        ruleModel.checkBookId(bookId);
        return fortuneRecurringBillLogRepo.getByRuleId(ruleId);
    }

    private static final long MAX_RULES_PER_BOOK = 100L;

    @Transactional(rollbackFor = Exception.class)
    public void addNewRule(FortuneRecurringBillRuleAddCommand addCommand) {
        validateBillRequestBookId(addCommand.getBookId(), addCommand.getBillRequest());
        extraCategoryValidator.validate(addCommand.getBillRequest());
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
        }
        rule.insert();
        if (Boolean.TRUE.equals(rule.getEnable())) {
            scheduleService.scheduleJob(rule);
        }
        log.info("[周期记账] 新增周期规则成功, bookId={}, ruleId={}, ruleName={}, cron={}, enable={}",
                rule.getBookId(), rule.getRuleId(), rule.getRuleName(), rule.getCronExpression(), rule.getEnable());
    }

    @Transactional(rollbackFor = Exception.class)
    public void modifyRule(FortuneRecurringBillRuleModifyCommand modifyCommand) {
        validateBillRequestBookId(modifyCommand.getBookId(), modifyCommand.getBillRequest());
        extraCategoryValidator.validate(modifyCommand.getBillRequest());
        FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(modifyCommand.getRuleId());
        rule.checkBookId(modifyCommand.getBookId());
        rule.loadModifyCommand(modifyCommand);
        rule.validateDateRange();
        rule.checkCronValid();
        if (Boolean.TRUE.equals(rule.getEnable())) {
            rule.ensureCanBeEnabled();
        }
        // 置空运行态字段防覆盖，并通过显式 LambdaUpdateWrapper 允许清空 startDate/endDate/maxExecutions/maxRecoveryCount 等可空配置
        rule.setExecutedCount(null);
        rule.setLastExecutedTime(null);
        rule.setNextExecutionTime(null);
        rule.setLastRecoveryCheck(null);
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
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeRule(Long bookId, Long ruleId) {
        FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
        rule.checkBookId(bookId);
        rule.deleteById();
        scheduleService.deleteJob(ruleId);
        log.info("[周期记账] 删除周期规则成功, bookId={}, ruleId={}", bookId, ruleId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void enableRule(Long bookId, Long ruleId) {
        FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
        rule.checkBookId(bookId);
        rule.ensureCanBeEnabled();
        rule.setEnable(Boolean.TRUE);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, ruleId)
                .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.TRUE));
        scheduleService.scheduleJob(rule);
        log.info("[周期记账] 启用周期规则成功, bookId={}, ruleId={}", bookId, ruleId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void disableRule(Long bookId, Long ruleId) {
        FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);
        rule.checkBookId(bookId);
        rule.setEnable(Boolean.FALSE);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, ruleId)
                .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE));
        scheduleService.deleteJob(ruleId);
        log.info("[周期记账] 停用周期规则成功, bookId={}, ruleId={}", bookId, ruleId);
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
        List<FortuneRecurringBillRuleEntity> rules = fortuneRecurringBillRuleRepo.list(
                new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                        .in(FortuneRecurringBillRuleEntity::getBookId, bookIds));
        if (CollectionUtils.isEmpty(rules)) {
            return;
        }
        List<Long> ruleIds = rules.stream().map(FortuneRecurringBillRuleEntity::getRuleId).toList();
        for (Long ruleId : ruleIds) {
            scheduleService.deleteJob(ruleId);
        }
        fortuneRecurringBillLogRepo.remove(
                new LambdaQueryWrapper<FortuneRecurringBillLogEntity>()
                        .in(FortuneRecurringBillLogEntity::getRuleId, ruleIds));
        fortuneRecurringBillRuleRepo.removeBatchByIds(ruleIds);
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