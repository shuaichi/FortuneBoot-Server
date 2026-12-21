package com.fortuneboot.service.fortune.recurringBill;

import com.fortuneboot.common.enums.fortune.RecoveryStrategyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.quartz.CronExpression;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 周期记账补偿服务
 *
 * @author zhangchi118
 * @date 2025/7/10 14:47
 **/
@Slf4j
@Service
@AllArgsConstructor
public class FortuneRecurringBillRecoveryService {

    private final FortuneRecurringBillExecutor fortuneRecurringBillExecutor;

    /**
     * 执行补偿逻辑
     */
    public void performRecovery(FortuneRecurringBillRuleModel rule) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime lastCheck = rule.getLastRecoveryCheck();

        if (Objects.isNull(lastCheck)) {
            lastCheck = rule.getCreateTime();
        }

        // 以最后一次真实执行时间为基准，避免重复补偿
        LocalDateTime baseline = lastCheck;
        LocalDateTime lastExecuted = rule.getLastExecutedTime();
        if (Objects.nonNull(lastExecuted) && lastExecuted.isAfter(baseline)) {
            baseline = lastExecuted;
        }

        RecoveryStrategyEnum strategy = RecoveryStrategyEnum.getEnumByValue(rule.getRecoveryStrategy());
        if (Objects.equals(strategy, RecoveryStrategyEnum.NO_RECOVERY)) {
            return;
        }

        // 如果基准时间不早于当前时间，则无需补偿
        if (!baseline.isBefore(now)) {
            return;
        }

        // 计算应该执行但未执行的时间点
        List<LocalDateTime> missedExecutions = calculateMissedExecutions(rule, baseline, now);

        if (missedExecutions.isEmpty()) {
            return;
        }

        // 根据策略过滤需要补偿的执行点
        List<LocalDateTime> toRecover = filterRecoveryExecutions(missedExecutions, strategy, rule.getMaxRecoveryCount());

        log.info("规则[{}]需要补偿{}次执行", rule.getRuleName(), toRecover.size());

        // 执行补偿
        for (LocalDateTime executionTime : toRecover) {
            fortuneRecurringBillExecutor.executeRecurringBill(rule.getRuleId(), executionTime);
        }
    }

    /**
     * 计算错过的执行时间点
     */
    private List<LocalDateTime> calculateMissedExecutions(FortuneRecurringBillRuleModel rule, LocalDateTime from, LocalDateTime to) {
        List<LocalDateTime> missed = new ArrayList<>();

        try {
            CronExpression cronExpr = new CronExpression(rule.getCronExpression());

            // 确保from不早于startDate（减 1 秒避免 00:00:00 零点 Cron 在 startDate 当天被 getNextValidTimeAfter 跳过）
            LocalDateTime effectiveFrom = from;
            if (Objects.nonNull(rule.getStartDate())) {
                LocalDateTime startDateTime = rule.getStartDate().atStartOfDay().minusSeconds(1);
                if (effectiveFrom.isBefore(startDateTime)) {
                    effectiveFrom = startDateTime;
                }
            }

            // 确保to不晚于endDate
            LocalDateTime effectiveTo = to;
            if (Objects.nonNull(rule.getEndDate())) {
                LocalDateTime endDateTime = rule.getEndDate().atTime(23, 59, 59);
                if (effectiveTo.isAfter(endDateTime)) {
                    effectiveTo = endDateTime;
                }
            }

            RecoveryStrategyEnum strategy = RecoveryStrategyEnum.getEnumByValue(rule.getRecoveryStrategy());
            boolean slidingRecentWindow = Objects.equals(strategy, RecoveryStrategyEnum.RECENT_N_RECOVERY)
                    && Objects.nonNull(rule.getMaxRecoveryCount())
                    && rule.getMaxRecoveryCount() > 0;
            int fullRecoveryCap = 1000;
            long remainingLimit = Long.MAX_VALUE;
            if (rule.getMaxExecutions() != null && rule.getMaxExecutions() > 0) {
                long executed = Objects.requireNonNullElse(rule.getExecutedCount(), 0L);
                remainingLimit = Math.max(0L, rule.getMaxExecutions() - executed);
                fullRecoveryCap = (int) Math.min(fullRecoveryCap, remainingLimit);
            }
            int recentWindowCap = slidingRecentWindow
                    ? (int) Math.min(1000L, Math.min(rule.getMaxRecoveryCount(), remainingLimit))
                    : 0;
            if (slidingRecentWindow && recentWindowCap <= 0) {
                return Collections.emptyList();
            }
            java.util.ArrayDeque<LocalDateTime> recentWindow = slidingRecentWindow
                    ? new java.util.ArrayDeque<>(recentWindowCap)
                    : null;
            int maxIterations = slidingRecentWindow ? 100_000 : fullRecoveryCap;
            int iterations = 0;
            LocalDateTime current = effectiveFrom;
            while (current.isBefore(effectiveTo) && iterations < maxIterations) {
                if (!slidingRecentWindow && missed.size() >= fullRecoveryCap) {
                    break;
                }
                Date nextTime = cronExpr.getNextValidTimeAfter(Date.from(current.atZone(ZoneId.systemDefault()).toInstant()));
                if (Objects.isNull(nextTime)) {
                    break;
                }

                LocalDateTime nextExecution = nextTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();

                if (nextExecution.isAfter(effectiveTo)) {
                    break;
                }

                // 检查是否在有效期内
                if (isInValidPeriod(rule, nextExecution)) {
                    if (slidingRecentWindow) {
                        if (recentWindow.size() >= recentWindowCap) {
                            recentWindow.pollFirst();
                        }
                        recentWindow.addLast(nextExecution);
                    } else {
                        missed.add(nextExecution);
                    }
                }

                current = nextExecution;
                iterations++;
            }
            if (slidingRecentWindow) {
                return new ArrayList<>(recentWindow);
            }
        } catch (ParseException e) {
            log.error("解析Cron表达式失败: {}", rule.getCronExpression(), e);
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_CRON_EXPRESSION_PARSE_FAILED, rule.getCronExpression());
        }

        return missed;
    }

    /**
     * 根据策略过滤需要补偿的执行点
     */
    private List<LocalDateTime> filterRecoveryExecutions(List<LocalDateTime> missed, RecoveryStrategyEnum strategy, Long maxCount) {
        if (Objects.equals(strategy, RecoveryStrategyEnum.FULL_RECOVERY)) {
            return missed;
        } else if (Objects.equals(strategy, RecoveryStrategyEnum.RECENT_N_RECOVERY) && Objects.nonNull(maxCount) && maxCount > 0) {
            return missed.stream()
                    .sorted(Comparator.reverseOrder())
                    .limit(maxCount)
                    // 截断最近 N 次后必须重新按时间升序执行，确保 lastExecutedTime 单调推进
                    .sorted(Comparator.naturalOrder())
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    /**
     * 检查时间是否在有效期内
     */
    private boolean isInValidPeriod(FortuneRecurringBillRuleModel rule, LocalDateTime time) {
        LocalDate timeDate = time.toLocalDate();

        if (Objects.nonNull(rule.getStartDate()) && timeDate.isBefore(rule.getStartDate())) {
            return Boolean.FALSE;
        }

        if (Objects.nonNull(rule.getEndDate()) && timeDate.isAfter(rule.getEndDate())) {
            return Boolean.FALSE;
        }

        long executed = Objects.requireNonNullElse(rule.getExecutedCount(), 0L);
        return Objects.isNull(rule.getMaxExecutions())
                || rule.getMaxExecutions() <= 0
                || executed < rule.getMaxExecutions();
    }
}