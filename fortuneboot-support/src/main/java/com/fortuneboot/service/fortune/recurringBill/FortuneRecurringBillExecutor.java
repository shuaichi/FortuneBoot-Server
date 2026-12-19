package com.fortuneboot.service.fortune.recurringBill;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.customize.recurringBillLog.RecurringBillLog;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.service.fortune.FortuneBillService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 周期记账执行器
 *
 * @author zhangchi118
 * @date 2025/7/10 14:49
 **/
@Slf4j
@Service
public class FortuneRecurringBillExecutor {

    private final FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    private final FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    private final FortuneBillService fortuneBillService;
    private final FortuneRecurringBillScheduleService scheduleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.factory.fortune.factory.FortuneBookFactory fortuneBookFactory;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.service.fortune.order.FinanceOrderScopeLock financeOrderScopeLock;

    public FortuneRecurringBillExecutor(FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory,
                                        FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo,
                                        FortuneBillService fortuneBillService,
                                        FortuneRecurringBillScheduleService scheduleService) {
        this.fortuneRecurringBillRuleFactory = fortuneRecurringBillRuleFactory;
        this.fortuneRecurringBillRuleRepo = fortuneRecurringBillRuleRepo;
        this.fortuneBillService = fortuneBillService;
        this.scheduleService = scheduleService;
    }

    /**
     * 执行周期记账
     * <p>【工程陷阱说明 / 防误报】：
     * 必须在事务外完成 preCheck 快速过滤与 groupId 预解析；进入写事务后首条 SQL 先按全局锁序锁分组（group -> rule -> account）
     * 并执行 tryAcquireExecutionSlot（UPDATE 行锁），随后再执行 loadById 读取最新规则，
     * 彻底消除 MySQL REPEATABLE READ 下在加锁前普通 SELECT 冻结陈旧 MVCC ReadView 的问题。
     */
    @RecurringBillLog(value = "执行周期记账")
    public Long executeRecurringBill(Long ruleId, LocalDateTime executionTime) {
        if (ruleId == null || executionTime == null) {
            return null;
        }
        // 事务外快速预检：避免在 startDate 之前每次定时触发都开启写事务或抛异常写入虚假 FAILURE 执行日志
        FortuneRecurringBillRuleEntity preCheck = fortuneRecurringBillRuleRepo.getById(ruleId);
        if (preCheck == null || !Boolean.TRUE.equals(preCheck.getEnable())) {
            return null;
        }
        if (preCheck.getStartDate() != null && executionTime.toLocalDate().isBefore(preCheck.getStartDate())) {
            log.info("规则尚未到开始日期({})，跳过本次调度触发，规则ID: {}", preCheck.getStartDate(), ruleId);
            return null;
        }
        Long preGroupId = (fortuneBookFactory != null && preCheck.getBookId() != null)
                ? fortuneBookFactory.loadById(preCheck.getBookId()).getGroupId()
                : null;
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> executeInTransaction(ruleId, executionTime, preGroupId));
        }
        return executeInTransaction(ruleId, executionTime, preGroupId);
    }

    private Long executeInTransaction(Long ruleId, LocalDateTime executionTime, Long preGroupId) {
        if (financeOrderScopeLock != null && preGroupId != null) {
            financeOrderScopeLock.lockGroup(preGroupId);
        }
        // 先原子占槽（按 executionTime 去重并锁定规则行），再开启 MVCC ReadView 读取最新规则
        if (!fortuneRecurringBillRuleRepo.tryAcquireExecutionSlot(ruleId, executionTime)) {
            log.warn("规则未能获取执行名额（可能已禁用、已执行过该时间点或达到最大次数），规则ID: {}", ruleId);
            return null;
        }
        FortuneRecurringBillRuleModel rule = fortuneRecurringBillRuleFactory.loadById(ruleId);

        // 检查执行条件（注意 executedCount 已被当前事务 +1，这里校验日期边界）
        if (rule.checkOverEndDate(executionTime.toLocalDate())) {
            log.info("规则已超过结束日期，停止执行，规则ID: {}", rule.getRuleId());
            // 回退本次占槽计数并持久化停用状态，避免抛出异常导致 enable=false 回滚而 Quartz 任务已被删除
            long rollbackCount = Math.max(0L, Objects.requireNonNullElse(rule.getExecutedCount(), 1L) - 1L);
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                    .set(FortuneRecurringBillRuleEntity::getExecutedCount, rollbackCount)
                    .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE));
            scheduleService.deleteJob(rule.getRuleId());
            return null;
        }
        if (rule.checkBeforeStartDate(executionTime.toLocalDate())) {
            log.info("规则并发更新后尚未到开始日期，回退占槽并跳过执行，规则ID: {}", rule.getRuleId());
            long rollbackCount = Math.max(0L, Objects.requireNonNullElse(rule.getExecutedCount(), 1L) - 1L);
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                    .set(FortuneRecurringBillRuleEntity::getExecutedCount, rollbackCount));
            return null;
        }

        // 解析账单参数并执行
        String billRequestJson = rule.getBillRequest();
        FortuneBillAddCommand billRequest = JacksonUtil.from(billRequestJson, FortuneBillAddCommand.class);
        if (billRequest == null || BillTypeEnum.isOrderManagedValue(billRequest.getBillType()) || Objects.nonNull(billRequest.getOrderId())) {
            log.error("周期记账规则包含不支持的单据类流水配置，自动停用规则，规则ID: {}", rule.getRuleId());
            long rollbackCount = Math.max(0L, Objects.requireNonNullElse(rule.getExecutedCount(), 1L) - 1L);
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                    .set(FortuneRecurringBillRuleEntity::getExecutedCount, rollbackCount)
                    .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE));
            scheduleService.deleteJob(rule.getRuleId());
            return null;
        }
        // 强制绑定规则所属账本，防止历史或异常规则跨账本/跨分组注入账单
        billRequest.setBookId(rule.getBookId());
        billRequest.setTradeTime(executionTime);

        // 执行记账逻辑
        Long billId = fortuneBillService.add(billRequest);

        // 更新执行时间记录（executedCount 已在占槽时原子递增）
        updateExecutionRecord(rule, executionTime);

        // 达到最大执行次数后自动停用并卸载 Quartz 调度任务
        if (rule.getMaxExecutions() != null && rule.getMaxExecutions() > 0
                && rule.getExecutedCount() != null && rule.getExecutedCount() >= rule.getMaxExecutions()) {
            log.info("规则已达到最大执行次数({})，自动停用并卸载任务，规则ID: {}", rule.getMaxExecutions(), ruleId);
            disableRule(rule);
        }

        log.info("周期记账执行成功，规则ID: {}, 执行时间: {}", ruleId, executionTime);
        return billId;
    }

    /**
     * 更新执行记录
     */
    private void updateExecutionRecord(FortuneRecurringBillRuleModel rule, LocalDateTime executionTime) {
        LocalDateTime nextTime = scheduleService.calculateNextExecutionTime(rule.getCronExpression());
        LambdaUpdateWrapper<FortuneRecurringBillRuleEntity> wrapper = new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, executionTime)
                .set(Objects.nonNull(nextTime), FortuneRecurringBillRuleEntity::getNextExecutionTime, nextTime);
        fortuneRecurringBillRuleRepo.update(null, wrapper);
    }

    /**
     * 禁用规则
     */
    private void disableRule(FortuneRecurringBillRuleModel rule) {
        scheduleService.deleteJob(rule.getRuleId());
        LambdaUpdateWrapper<FortuneRecurringBillRuleEntity> wrapper = new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE);
        fortuneRecurringBillRuleRepo.update(null, wrapper);
    }
}
