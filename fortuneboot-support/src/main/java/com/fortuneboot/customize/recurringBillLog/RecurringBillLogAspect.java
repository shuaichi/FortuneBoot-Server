package com.fortuneboot.customize.recurringBillLog;

import com.fortuneboot.common.enums.fortune.RecurringBillLogStatusEnum;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillLogEntity;
import com.fortuneboot.repository.fortune.FortuneRecurringBillLogRepo;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * @author zhangchi118
 * @date 2025/7/10 09:30
 **/
@Slf4j
@Aspect
@Component
@Order(1)
@AllArgsConstructor
public class RecurringBillLogAspect {

    private final FortuneRecurringBillLogRepo fortuneRecurringBillLogRepo;

    @Around("@annotation(recurringBillLog)")
    public Object around(ProceedingJoinPoint joinPoint, RecurringBillLog recurringBillLog) throws Throwable {
        long startTime = System.currentTimeMillis();

        // 获取方法参数（优先记录被调度的真实账期时间，保证启动补偿与实时触发日志口径一致）
        Object[] args = joinPoint.getArgs();
        Long ruleId = this.extractRuleId(args);
        LocalDateTime executionTime = this.extractExecutionTime(args);

        String logDescription = recurringBillLog.value();

        try {
            // 执行目标方法
            Object result = joinPoint.proceed();

            // 记录成功日志（当返回值为 null 时代表未到开始日期/超期/未抢到槽位等幂等跳过，不落库无效日志）
            Long billId = this.extractBillId(result);
            Long duration = System.currentTimeMillis() - startTime;

            this.recordExecutionLog(ruleId, executionTime, RecurringBillLogStatusEnum.SUCCESS.getValue(),
                    billId, null, duration);

            if (Objects.nonNull(billId)) {
                log.info("{}成功，规则ID: {}, 执行时间: {}, 耗时: {}ms",
                        logDescription, ruleId, executionTime, duration);
            }

            return result;

        } catch (Exception e) {
            // 记录失败日志
            Long duration = System.currentTimeMillis() - startTime;
            String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();

            this.recordExecutionLog(ruleId, executionTime, RecurringBillLogStatusEnum.FAILURE.getValue(),
                    null, errorMsg, duration);

            log.error("{}失败，规则ID: {}, 执行时间: {}, 错误信息: {}, 耗时: {}ms",
                    logDescription, ruleId, executionTime, errorMsg, duration, e);

            throw e;
        }
    }

    /**
     * 从参数中提取规则ID
     */
    private Long extractRuleId(Object[] args) {
        if (Objects.nonNull(args) && args.length > 0 && args[0] instanceof Long ruleId) {
            return ruleId;
        }
        return null;
    }

    /**
     * 从参数中提取目标执行时间（若不存在则回退当前时间）
     */
    private LocalDateTime extractExecutionTime(Object[] args) {
        if (Objects.nonNull(args) && args.length > 1 && args[1] instanceof LocalDateTime scheduledTime) {
            return scheduledTime;
        }
        return LocalDateTime.now();
    }

    /**
     * 从返回值中提取账单ID
     */
    private Long extractBillId(Object result) {
        return switch (result) {
            case Long billId -> billId;
            case Number billId -> billId.longValue();
            case null, default -> null;
        };
    }

    /**
     * 记录执行日志
     */
    private void recordExecutionLog(Long ruleId, LocalDateTime executionTime, Integer status,
                                    Long billId, String errorMsg, Long duration) {
        if (Objects.isNull(ruleId)) {
            log.warn("规则ID为空，无法记录执行日志");
            return;
        }
        boolean isSuccess = Objects.equals(status, RecurringBillLogStatusEnum.SUCCESS.getValue());
        if (isSuccess && Objects.isNull(billId)) {
            return;
        }
        Long persistedBillId = Objects.nonNull(billId) ? billId : 0L;
        String persistedErrorMsg = (errorMsg != null && errorMsg.length() > 1024)
                ? errorMsg.substring(0, 1024)
                : errorMsg;

        try {
            FortuneRecurringBillLogEntity logEntity = new FortuneRecurringBillLogEntity();
            logEntity.setRuleId(ruleId);
            logEntity.setExecutionTime(executionTime);
            logEntity.setStatus(status);
            logEntity.setBillId(persistedBillId);
            logEntity.setErrorMsg(persistedErrorMsg);
            logEntity.setExecutionDuration(duration);

            fortuneRecurringBillLogRepo.save(logEntity);
        } catch (Exception e) {
            log.error("记录周期记账执行日志失败", e);
        }
    }
}