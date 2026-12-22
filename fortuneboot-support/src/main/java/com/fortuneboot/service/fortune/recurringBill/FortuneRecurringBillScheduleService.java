package com.fortuneboot.service.fortune.recurringBill;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.job.FortuneRecurringBillJob;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.quartz.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.text.ParseException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * 周期记账调度服务
 *
 * @author zhangchi118
 * @date 2025/7/10 15:20
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneRecurringBillScheduleService {

    private static final String GROUP_NAME = "RecurringBillGroup";
    private static final String JOB_NAME_PREFIX = "RecurringBill_";
    private static final int LOCK_STRIPES = 256;
    private static final int MAX_SAME_RULE_SYNC_ATTEMPTS = 8;

    private final Scheduler scheduler;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FortuneRecurringBillRuleRepo ruleRepo;

    private final Object[] ruleScheduleLocks = IntStream.range(0, LOCK_STRIPES)
            .mapToObj(i -> new Object())
            .toArray();
    private final ConcurrentHashMap<Long, RuleSyncState> ruleSyncStates = new ConcurrentHashMap<>();

    private static final class RuleSyncState {
        long nextSeq;
        long appliedSeq;
        int inFlight;
    }

    private int ruleStripeIndex(Long ruleId) {
        return Math.floorMod(Objects.hashCode(ruleId), LOCK_STRIPES);
    }

    /**
     * 创建或更新定时任务（若处于活跃数据库事务中，延迟至 afterCommit 按 ruleId 加锁并重读 DB 最新状态同步，防止并发提交乱序导致内存 RAMJobStore 脑裂）
     */
    public void scheduleJob(FortuneRecurringBillRuleModel rule) {
        if (rule == null || rule.getRuleId() == null) {
            return;
        }
        Long ruleId = rule.getRuleId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new PostCommitScheduleSync(this, ruleId, rule, true));
            return;
        }
        // 非事务上下文（如 @Async 启动补偿 initRecurringBills）同样在分片锁内回读 DB 最新规则状态，防止用陈旧快照复活刚被并发停用/删除的任务
        syncAuthoritativeState(ruleId, rule, true);
    }

    private void syncAuthoritativeState(Long ruleId, FortuneRecurringBillRuleModel fallbackRule, boolean fallbackSchedule) {
        int stripe = ruleStripeIndex(ruleId);
        if (ruleRepo == null) {
            synchronized (ruleScheduleLocks[stripe]) {
                if (fallbackSchedule && fallbackRule != null) {
                    doScheduleJob(fallbackRule);
                } else {
                    doDeleteJob(ruleId);
                }
            }
            return;
        }
        // 【并发安全边界说明 / 防误报】：
        // 1. Spring TransactionSynchronization.afterCommit() 执行时尚未释放当前线程绑定的 JDBC 连接；
        //    严禁在 ruleScheduleLocks 内执行 ruleRepo.getById(ruleId)，否则在 SQLite 单连接池下与非事务补偿线程形成锁序反转死锁。
        // 2. 序号状态按精确 ruleId 独立维护（而非按 256 分片共享计数），彻底消除哈希同槽不同规则并发同步时的误判丢弃；
        //    且仅当同一 ruleId 已有更晚发起的 DB 回读成功落地 Quartz（state.appliedSeq >= readSeq）才跳过旧快照，
        //    若更晚线程尚未落地或中途异常失败，当前线程会升级序号重读最新 DB 状态兜底应用，并在 inFlight 归零时回收内存条目。
        RuleSyncState state;
        long readSeq;
        synchronized (ruleScheduleLocks[stripe]) {
            state = ruleSyncStates.computeIfAbsent(ruleId, key -> new RuleSyncState());
            state.inFlight++;
            readSeq = ++state.nextSeq;
        }
        try {
            for (int attempt = 0; attempt < MAX_SAME_RULE_SYNC_ATTEMPTS; attempt++) {
                FortuneRecurringBillRuleEntity latest = ruleRepo.getById(ruleId);
                synchronized (ruleScheduleLocks[stripe]) {
                    if (state.appliedSeq >= readSeq) {
                        // 同一 ruleId 已有严格更晚发起的 DB 快照成功写入 Quartz，安全丢弃当前陈旧快照
                        return;
                    }
                    if (state.nextSeq > readSeq && attempt + 1 < MAX_SAME_RULE_SYNC_ATTEMPTS) {
                        // 同一 ruleId 存在并发后到的同步请求尚未完成应用，升级序号重读最新已提交 DB 状态
                        readSeq = ++state.nextSeq;
                        continue;
                    }
                    if (latest == null || Boolean.TRUE.equals(latest.getDeleted()) || !Boolean.TRUE.equals(latest.getEnable())) {
                        doDeleteJob(ruleId);
                    } else {
                        doScheduleJob(new FortuneRecurringBillRuleModel(latest, ruleRepo));
                    }
                    state.appliedSeq = Math.max(state.appliedSeq, readSeq);
                    return;
                }
            }
        } finally {
            synchronized (ruleScheduleLocks[stripe]) {
                state.inFlight--;
                if (state.inFlight == 0) {
                    ruleSyncStates.remove(ruleId, state);
                }
            }
        }
    }

    private void syncFromDbAfterCommit(Long ruleId, FortuneRecurringBillRuleModel fallbackRule, boolean fallbackSchedule) {
        try {
            syncAuthoritativeState(ruleId, fallbackRule, fallbackSchedule);
        } catch (Exception ex) {
            log.error("[周期记账] 事务提交后同步 Quartz 任务状态失败，规则ID: {}", ruleId, ex);
        }
    }

    private static final class PostCommitScheduleSync implements TransactionSynchronization {
        private final FortuneRecurringBillScheduleService target;
        private final Long ruleId;
        private final FortuneRecurringBillRuleModel fallbackRule;
        private final boolean fallbackSchedule;

        private PostCommitScheduleSync(FortuneRecurringBillScheduleService target,
                                       Long ruleId,
                                       FortuneRecurringBillRuleModel fallbackRule,
                                       boolean fallbackSchedule) {
            this.target = target;
            this.ruleId = ruleId;
            this.fallbackRule = fallbackRule;
            this.fallbackSchedule = fallbackSchedule;
        }

        @Override
        public void afterCommit() {
            target.syncFromDbAfterCommit(ruleId, fallbackRule, fallbackSchedule);
        }
    }

    private void doScheduleJob(FortuneRecurringBillRuleModel rule) {
        try {
            String jobName = JOB_NAME_PREFIX + rule.getRuleId();
            JobKey jobKey = new JobKey(jobName, GROUP_NAME);

            // 删除已存在的任务
            if (scheduler.checkExists(jobKey)) {
                scheduler.deleteJob(jobKey);
            }

            // 检查是否需要延迟启动
            LocalDate today = LocalDate.now();
            if (rule.checkBeforeStartDate(today)) {
                scheduleDelayedJob(rule);
                return;
            }

            // 检查是否已经过了结束日期
            if (rule.checkOverEndDate(today)) {
                log.info("规则已过结束日期，不创建任务，规则ID: {}", rule.getRuleId());
                return;
            }

            // 正常创建任务
            createImmediateJob(rule);

        } catch (Exception e) {
            log.error("创建周期记账任务失败，规则ID: {}", rule.getRuleId(), e);
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_CREATE_JOB_FAILED, rule.getRuleId());
        }
    }

    /**
     * 删除定时任务（若处于活跃数据库事务中，延迟至 afterCommit 按 ruleId 加锁并重读 DB 最新状态同步，防止并发提交乱序导致内存 RAMJobStore 脑裂）
     */
    public void deleteJob(Long ruleId) {
        if (ruleId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new PostCommitScheduleSync(this, ruleId, null, false));
            return;
        }
        syncAuthoritativeState(ruleId, null, false);
    }

    private void doDeleteJob(Long ruleId) {
        try {
            String jobName = JOB_NAME_PREFIX + ruleId;
            JobKey jobKey = new JobKey(jobName, GROUP_NAME);
            scheduler.deleteJob(jobKey);
            log.info("删除定时任务成功，规则ID: {}", ruleId);
        } catch (SchedulerException e) {
            log.error("删除定时任务失败，规则ID: {}", ruleId, e);
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_REMOVE_JOB_FAILED, ruleId);
        }
    }

    /**
     * 计算下次执行时间
     */
    public LocalDateTime calculateNextExecutionTime(String cronExpression) {
        try {
            CronExpression cronExpr = new CronExpression(cronExpression);
            // TODO 这里返回的是Date对象，可能存在不同时区环境下出现执行时间偏差，但该问题应该可以接受。
            Date nextTime = cronExpr.getNextValidTimeAfter(new Date());
            return Objects.nonNull(nextTime) ?
                    nextTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime() : null;
        } catch (ParseException e) {
            log.error("计算下次执行时间失败，Cron表达式: {}", cronExpression, e);
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_CALCULATE_NEXT_EXECUTION_TIME_FAILED);
        }
    }

    /**
     * 创建延迟启动的任务
     */
    private void scheduleDelayedJob(FortuneRecurringBillRuleModel rule) throws SchedulerException, ParseException {
        String jobName = JOB_NAME_PREFIX + rule.getRuleId();

        JobDetail jobDetail = createJobDetail(jobName, rule.getRuleId());

        // 从 startDate 00:00:00 的前一秒开始计算，避免零点 cron 跳过 startDate 当天
        LocalDateTime startDateTime = rule.getStartDate().atStartOfDay().minusSeconds(1);
        CronExpression cronExpr = new CronExpression(rule.getCronExpression());
        Date firstExecutionAfterStart = cronExpr.getNextValidTimeAfter(
                Date.from(startDateTime.atZone(ZoneId.systemDefault()).toInstant())
        );
        if (firstExecutionAfterStart == null) {
            log.warn("规则在 startDate 之后无有效触发时间，跳过调度，规则ID: {}", rule.getRuleId());
            return;
        }

        Date endAt = rule.getEndDate() != null
                ? Date.from(rule.getEndDate().atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant())
                : null;
        if (endAt != null && firstExecutionAfterStart.after(endAt)) {
            log.info("规则在 [startDate, endDate] 区间内无有效触发时间，跳过调度，规则ID: {}", rule.getRuleId());
            return;
        }

        TriggerBuilder<CronTrigger> triggerBuilder = TriggerBuilder.newTrigger()
                .withIdentity(jobName + "_Trigger", GROUP_NAME)
                .startAt(firstExecutionAfterStart)
                .withSchedule(CronScheduleBuilder.cronSchedule(rule.getCronExpression()));
        if (endAt != null) {
            triggerBuilder.endAt(endAt);
        }
        Trigger trigger = triggerBuilder.build();

        scheduler.scheduleJob(jobDetail, trigger);
    }

    /**
     * 创建立即启动的任务
     */
    private void createImmediateJob(FortuneRecurringBillRuleModel rule) throws SchedulerException, ParseException {
        String jobName = JOB_NAME_PREFIX + rule.getRuleId();

        Date endAt = rule.getEndDate() != null
                ? Date.from(rule.getEndDate().atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant())
                : null;
        CronExpression cronExpr = new CronExpression(rule.getCronExpression());
        Date nextFire = cronExpr.getNextValidTimeAfter(new Date());
        if (nextFire == null || (endAt != null && nextFire.after(endAt))) {
            log.info("规则在结束日期前已无有效触发时间，跳过调度，规则ID: {}", rule.getRuleId());
            return;
        }

        JobDetail jobDetail = createJobDetail(jobName, rule.getRuleId());

        TriggerBuilder<CronTrigger> triggerBuilder = TriggerBuilder.newTrigger()
                .withIdentity(jobName + "_Trigger", GROUP_NAME)
                .withSchedule(CronScheduleBuilder.cronSchedule(rule.getCronExpression()));
        if (endAt != null) {
            triggerBuilder.endAt(endAt);
        }
        Trigger trigger = triggerBuilder.build();

        scheduler.scheduleJob(jobDetail, trigger);
    }

    /**
     * 创建JobDetail
     */
    private JobDetail createJobDetail(String jobName, Long ruleId) {
        return JobBuilder.newJob(FortuneRecurringBillJob.class)
                .withIdentity(jobName, GROUP_NAME)
                .usingJobData("ruleId", ruleId)
                .build();
    }
}