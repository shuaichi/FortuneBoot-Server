package com.fortuneboot.factory.fortune.model;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.quartz.CronExpression;

import java.time.LocalDate;
import java.util.Objects;

/**
 * @author zhangchi118
 * @date 2025/7/3 17:02
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneRecurringBillRuleModel extends FortuneRecurringBillRuleEntity {

    private final FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;

    public FortuneRecurringBillRuleModel(FortuneRecurringBillRuleRepo repository) {
        this.fortuneRecurringBillRuleRepo = repository;
    }

    public FortuneRecurringBillRuleModel(FortuneRecurringBillRuleEntity entity, FortuneRecurringBillRuleRepo repository) {
        if (Objects.nonNull(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
        this.fortuneRecurringBillRuleRepo = repository;
    }

    private static final String[] IGNORED_RUNTIME_FIELDS = {
            "ruleId", "executedCount", "lastExecutedTime", "nextExecutionTime", "lastRecoveryCheck"
    };

    public void loadAddCommand(FortuneRecurringBillRuleAddCommand command) {
        if (Objects.nonNull(command)) {
            BeanUtil.copyProperties(command, this, IGNORED_RUNTIME_FIELDS);
            this.setExecutedCount(0L);
            this.setLastExecutedTime(null);
            this.setNextExecutionTime(null);
            this.setLastRecoveryCheck(null);
            // 将billRequest设置为json字符串
            this.setBillRequest(JacksonUtil.to(command.getBillRequest()));
        }
    }

    public void loadModifyCommand(FortuneRecurringBillRuleModifyCommand command) {
        if (Objects.isNull(command)) {
            return;
        }
        BeanUtil.copyProperties(command, this, IGNORED_RUNTIME_FIELDS);
        this.setBillRequest(JacksonUtil.to(command.getBillRequest()));
    }

    /**
     * 最小允许的周期执行间隔（1 小时），防止高频 Cron 导致数据库和调度器 DoS
     */
    private static final long MIN_CRON_INTERVAL_MILLIS = 60L * 60L * 1000L;

    public void checkCronValid() {
        if (!CronExpression.isValidExpression(this.getCronExpression())) {
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_CRON_ILLEGAL, this.getCronExpression());
        }
        try {
            CronExpression cron = new CronExpression(this.getCronExpression());
            java.util.Date first = cron.getNextValidTimeAfter(new java.util.Date());
            if (first != null) {
                java.util.Date second = cron.getNextValidTimeAfter(first);
                if (second != null && (second.getTime() - first.getTime()) < MIN_CRON_INTERVAL_MILLIS) {
                    throw new ApiException(ErrorCode.Business.RECURRING_BILL_CRON_ILLEGAL,
                            "周期记账触发间隔不能小于 1 小时: " + this.getCronExpression());
                }
            }
        } catch (java.text.ParseException e) {
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_CRON_ILLEGAL, this.getCronExpression());
        }
    }

    public void checkBookId(Long bookId) {
        if (!Objects.equals(bookId, this.getBookId())) {
            throw new ApiException(ErrorCode.Business.RECURRING_BILL_BOOK_NOT_MATCH);
        }
    }

    public Boolean checkOverExecutions() {
        long executed = Objects.requireNonNullElse(this.getExecutedCount(), 0L);
        return Objects.nonNull(this.getMaxExecutions())
                && this.getMaxExecutions() > 0
                && executed >= this.getMaxExecutions();
    }


    public boolean checkOverEndDate(LocalDate localDate) {
        return Objects.nonNull(this.getEndDate()) && localDate.isAfter(this.getEndDate());
    }

    /**
     * 检查是否在开始日期之前
     */
    public boolean checkBeforeStartDate(LocalDate localDate) {
        return Objects.nonNull(this.getStartDate()) && localDate.isBefore(this.getStartDate());
    }

    /**
     * 检查当前是否可以执行
     */
    public boolean canExecuteNow() {
        LocalDate today = LocalDate.now();
        return !checkBeforeStartDate(today) && !checkOverEndDate(today);
    }
}
