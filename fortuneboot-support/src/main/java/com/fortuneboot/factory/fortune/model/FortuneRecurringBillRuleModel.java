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

    private static final String[] IGNORED_MODIFY_FIELDS = {
            "ruleId", "bookId", "executedCount", "lastExecutedTime", "nextExecutionTime", "lastRecoveryCheck"
    };

    public void loadAddCommand(FortuneRecurringBillRuleAddCommand command) {
        if (Objects.nonNull(command)) {
            BeanUtil.copyProperties(command, this, IGNORED_RUNTIME_FIELDS);
            if (Objects.isNull(this.getEnable())) {
                this.setEnable(Boolean.TRUE);
            }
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
        Boolean previousEnable = this.getEnable();
        BeanUtil.copyProperties(command, this, IGNORED_MODIFY_FIELDS);
        if (Objects.isNull(command.getEnable())) {
            this.setEnable(Objects.requireNonNullElse(previousEnable, Boolean.TRUE));
        }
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
            java.util.Date cursor = cron.getNextValidTimeAfter(new java.util.Date());
            // 连续采样多组相邻触发间隔，防止诸如 '0 5,10 0 * * ?' 在 00:06 提交时仅比较跨天单对间隔而绕过 1 小时下限
            for (int i = 0; i < 5 && cursor != null; i++) {
                java.util.Date next = cron.getNextValidTimeAfter(cursor);
                if (next == null) {
                    break;
                }
                if ((next.getTime() - cursor.getTime()) < MIN_CRON_INTERVAL_MILLIS) {
                    throw new ApiException(ErrorCode.Business.RECURRING_BILL_CRON_ILLEGAL,
                            "周期记账触发间隔不能小于 1 小时: " + this.getCronExpression());
                }
                cursor = next;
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

    public void validateDateRange() {
        if (Objects.nonNull(this.getStartDate())
                && Objects.nonNull(this.getEndDate())
                && this.getStartDate().isAfter(this.getEndDate())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "周期记账开始日期不能晚于结束日期");
        }
    }

    public void ensureCanBeEnabled() {
        this.validateDateRange();
        if (Boolean.TRUE.equals(this.checkOverExecutions())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                    "该周期记账规则已达到最大执行次数，请先调整最大执行次数后再启用");
        }
        if (this.checkOverEndDate(LocalDate.now())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                    "该周期记账规则已超过结束日期，请先调整结束日期后再启用");
        }
    }
}
