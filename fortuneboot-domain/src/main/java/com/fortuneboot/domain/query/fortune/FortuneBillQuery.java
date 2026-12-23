package com.fortuneboot.domain.query.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.common.enums.common.DeleteEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/12 23:04
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneBillQuery extends AbstractLambdaPageQuery<FortuneBillEntity> {

    /**
     * 账本id
     */
    @NotNull(message = "账本id不能为空")
    @Positive
    private Long bookId;

    /**
     * 账单ID批量筛选集合（M0-S6：单次上限 500）
     */
    @Size(max = 500, message = "单次批量查询账单ID数量不能超过500条")
    private List<Long> billIds;

    /**
     * 账户id
     */
    private Integer accountId;

    /**
     * 账单类型（单选兼容旧接口；若 billTypes 非空则优先使用 billTypes）
     */
    private Integer billType;

    /**
     * 账单类型多选集合（v1.8.2-compat P4：若非空则优先走 IN 条件并忽略单值 billType）
     */
    @jakarta.validation.constraints.Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Integer> billTypes;

    /**
     * 标题
     */
    private String title;

    /**
     * 交易开始时间
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private String tradeTimeStartTime;

    /**
     * 交易结束时间
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private String tradeTimeEndTime;

    /**
     * 最小金额
     */
    private BigDecimal amountMin;

    /**
     * 最大金额
     */
    private BigDecimal amountMax;

    /**
     * 单据ID
     */
    private Long orderId;

    /**
     * 分类id
     */
    @jakarta.validation.constraints.Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Integer> categoryIds;

    /**
     * 标签id
     */
    @jakarta.validation.constraints.Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Integer> tagIds;

    /**
     * 成员id
     */
    @jakarta.validation.constraints.Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Long> memberIds;

    /**
     * 交易对象
     */
    private Integer payeeId;

    /**
     * 是否确认
     */
    private Boolean confirm;

    /**
     * 是否统计
     */
    private Boolean include;

    /**
     * 是否作废；为空时不过滤，普通导出固定false
     */
    private Boolean recycleBin;

    /**
     * 是否有票据附件
     */
    private Boolean fileInclude;

    /**
     * 备注
     */
    private String remark;

    /**
     * 排序字段
     */
    private String orderColumn;

    /**
     * 服务端内部标志：仅查询可回导的账单子集（下推至 SQL 层执行，避免先按 LIMIT 10000 截断再内存过滤导致漏导）
     */
    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient boolean importExportableOnly;

    public void enableImportExportableFilter() {
        this.importExportableOnly = true;
    }

    @Override
    public void addSortCondition(LambdaQueryWrapper<FortuneBillEntity> queryWrapper) {
        // 排序已在 addQueryCondition 中通过带表前缀的 bill.* 列添加，避免 MySQL 多表 JOIN 下 create_time 歧义（Error 1052）
    }

    @Override
    protected SFunction<FortuneBillEntity, ?> getOrderField() {
        if ("convertedAmount".equals(orderColumn)) {
            return FortuneBillEntity::getConvertedAmount;
        } else if ("tradeTime".equals(orderColumn)) {
            return FortuneBillEntity::getTradeTime;
        }
        return FortuneBillEntity::getTradeTime;
    }

    @Override
    public LambdaQueryWrapper<FortuneBillEntity> addQueryCondition() {
        String normalizedStart = normalizeStartDateParam(tradeTimeStartTime);
        String exclusiveEnd = parseExclusiveEndDateParam(tradeTimeEndTime);
        List<Integer> resolvedBillTypes = normalizeAndValidateBillTypes(billTypes);

        QueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getQueryWrapper(FortuneBillEntity.class, Boolean.FALSE);
        queryWrapper.eq(Objects.nonNull(bookId), "bill.book_id", bookId);
        if (CollectionUtils.isNotEmpty(billIds)) {
            if (billIds.stream().anyMatch(id -> id == null || id <= 0L)) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "账单ID筛选列表包含非法值");
            }
            queryWrapper.in("bill.bill_id", billIds.stream().distinct().toList());
        }
        if (CollectionUtils.isNotEmpty(resolvedBillTypes)) {
            queryWrapper.in("bill.bill_type", resolvedBillTypes);
        } else {
            queryWrapper.eq(Objects.nonNull(billType), "bill.bill_type", billType);
        }
        queryWrapper.and(Objects.nonNull(accountId), wrapper -> wrapper
                        .eq("bill.account_id", accountId)
                        .or()
                        .eq("bill.to_account_id", accountId)
                )
                .like(StringUtils.isNotBlank(title), "bill.title", title)
                .ge(StringUtils.isNotBlank(normalizedStart), "bill.trade_time", normalizedStart)
                .lt(StringUtils.isNotBlank(exclusiveEnd), "bill.trade_time", exclusiveEnd)
                .ge(Objects.nonNull(amountMin), "bill.amount", amountMin)
                .le(Objects.nonNull(amountMax), "bill.amount", amountMax)
                .in(CollectionUtils.isNotEmpty(categoryIds), "fcr.category_id", categoryIds)
                .in(CollectionUtils.isNotEmpty(tagIds), "ftr.tag_id", tagIds)
                .in(CollectionUtils.isNotEmpty(memberIds), "fmr.member_id", memberIds)
                .eq(Objects.nonNull(payeeId), "bill.payee_id", payeeId)
                .eq(Objects.nonNull(confirm), "bill.confirm", confirm)
                .eq(Objects.nonNull(include), "bill.include", include)
                .eq(Objects.nonNull(recycleBin), "bill.recycle_bin", recycleBin)
                .eq(Objects.nonNull(orderId), "bill.order_id", orderId)
                .like(StringUtils.isNotBlank(remark), "bill.remark", remark)
                .eq("bill.deleted", DeleteEnum.VALID.getValue());

        if (Boolean.TRUE.equals(fileInclude)) {
            queryWrapper.apply("EXISTS (SELECT 1 FROM fortune_file ff WHERE ff.bill_id = bill.bill_id AND ff.deleted = 0)");
        } else if (Boolean.FALSE.equals(fileInclude)) {
            queryWrapper.apply("NOT EXISTS (SELECT 1 FROM fortune_file ff WHERE ff.bill_id = bill.bill_id AND ff.deleted = 0)");
        }

        if (importExportableOnly) {
            applyImportExportableCondition(queryWrapper);
        }

        applyOrderPipelineVisibility(queryWrapper);

        // 根据ID进行分组（使用表前缀避免多表 JOIN 时歧义）
        queryWrapper.groupBy("bill.bill_id");
        // 使用带表前缀的排序列，避免 MySQL 多表 JOIN 时 create_time 报 Error 1052 歧义
        Boolean sortDirection = this.convertSortDirection();
        boolean isAsc = sortDirection != null && sortDirection;
        String orderCol = "convertedAmount".equals(orderColumn) ? "bill.converted_amount" : "bill.trade_time";
        queryWrapper.orderBy(true, isAsc, orderCol);
        queryWrapper.orderByDesc("bill.create_time");
        return queryWrapper.lambda();
    }

    private List<Integer> normalizeAndValidateBillTypes(List<Integer> rawTypes) {
        if (CollectionUtils.isEmpty(rawTypes)) {
            return List.of();
        }
        if (rawTypes.stream().anyMatch(type -> type == null || !BillTypeEnum.isValidValue(type))) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "流水类型筛选列表包含非法值");
        }
        return rawTypes.stream().distinct().toList();
    }

    private void applyImportExportableCondition(QueryWrapper<FortuneBillEntity> queryWrapper) {
        queryWrapper.eq("bill.recycle_bin", Boolean.FALSE);
        queryWrapper.apply(
                "((bill.bill_type IN ({0}, {1}, {2}) AND bill.order_id IS NULL) "
                        + "OR (bill.bill_type IN ({3}, {4}) AND bill.order_id IS NOT NULL "
                        + "AND EXISTS (SELECT 1 FROM fortune_finance_order fo "
                        + "WHERE fo.order_id = bill.order_id AND fo.deleted = 0 "
                        + "AND fo.type = {5} AND fo.status IN ({6}, {7}) AND fo.reconciliation_status = {8})))",
                BillTypeEnum.EXPENSE.getValue(),
                BillTypeEnum.INCOME.getValue(),
                BillTypeEnum.TRANSFER.getValue(),
                BillTypeEnum.ADVANCE.getValue(),
                BillTypeEnum.REIMBURSE.getValue(),
                FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue(),
                FinanceOrderStatusEnum.INIT.getValue(),
                FinanceOrderStatusEnum.USING.getValue(),
                FinanceOrderReconciliationStatusEnum.READY.getValue());
    }

    private static final java.time.format.DateTimeFormatter SQL_DATETIME_FORMATTER =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private String normalizeStartDateParam(String rawStart) {
        if (StringUtils.isBlank(rawStart)) {
            return null;
        }
        String trimmed = rawStart.trim();
        try {
            if (trimmed.length() == 10) {
                return LocalDate.parse(trimmed).toString();
            }
            // SQLite 通过 SqliteLocalDateTimeTypeHandler 以空格分隔（yyyy-MM-dd HH:mm:ss）落盘并走字典序比较；
            // 全串严格解析本地时间戳或带时区偏移的 ISO-8601 时间戳（拒绝尾部脏字符），统一归一化为本地空格分隔格式。
            java.time.LocalDateTime parsed = parseStrictDateTimeParam(trimmed, "交易开始日期格式非法，需为 yyyy-MM-dd");
            if (parsed.getNano() > 0) {
                parsed = parsed.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusSeconds(1);
            }
            return SQL_DATETIME_FORMATTER.format(parsed);
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易开始日期格式非法，需为 yyyy-MM-dd");
        }
    }

    private String parseExclusiveEndDateParam(String rawEnd) {
        if (StringUtils.isBlank(rawEnd)) {
            return null;
        }
        String trimmed = rawEnd.trim();
        try {
            if (trimmed.length() == 10) {
                return LocalDate.parse(trimmed).plusDays(1).toString();
            }
            java.time.LocalDateTime parsed = parseStrictDateTimeParam(trimmed, "交易结束日期格式非法，需为 yyyy-MM-dd");
            java.time.LocalDateTime exclusiveEnd = hasExplicitSecondsInTimePart(trimmed)
                    ? parsed.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusSeconds(1)
                    : parsed.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusMinutes(1);
            return SQL_DATETIME_FORMATTER.format(exclusiveEnd);
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易结束日期格式非法，需为 yyyy-MM-dd");
        }
    }

    private java.time.LocalDateTime parseStrictDateTimeParam(String trimmed, String errorMessage) {
        if (trimmed.length() < 16) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, errorMessage);
        }
        char sep = trimmed.charAt(10);
        if (sep != ' ' && sep != 'T' && sep != 't') {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, errorMessage);
        }
        String isoCandidate = trimmed.substring(0, 10) + 'T' + trimmed.substring(11);
        try {
            return java.time.LocalDateTime.parse(isoCandidate, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (DateTimeParseException localEx) {
            try {
                return java.time.OffsetDateTime.parse(isoCandidate, java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                        .atZoneSameInstant(java.time.ZoneId.systemDefault())
                        .toLocalDateTime();
            } catch (DateTimeParseException offsetEx) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, errorMessage);
            }
        }
    }

    private boolean hasExplicitSecondsInTimePart(String trimmed) {
        String timeAndZone = trimmed.substring(11);
        int zonePos = timeAndZone.length();
        for (int i = 0; i < timeAndZone.length(); i++) {
            char c = timeAndZone.charAt(i);
            if (c == 'Z' || c == 'z' || c == '+' || c == '-') {
                zonePos = i;
                break;
            }
        }
        String timeOnly = timeAndZone.substring(0, zonePos);
        int firstColon = timeOnly.indexOf(':');
        return firstColon >= 0 && timeOnly.indexOf(':', firstColon + 1) > firstColon;
    }

    /**
     * 单据管线流水在账单列表的可见性条件：普通流水始终可见，关联流水必须是当前版本、
     * 未作废且已确认。include 只决定收支统计口径，只读的账单列表不得据此隐藏本金流水。
     */
    private void applyOrderPipelineVisibility(QueryWrapper<FortuneBillEntity> queryWrapper) {
        queryWrapper.apply(
                "(bill.order_id IS NULL OR (bill.order_ledger_version = {0} AND bill.recycle_bin = {1} "
                        + "AND bill.confirm = {2}))",
                FinanceOrderLedgerVersionEnum.CURRENT.getValue(),
                Boolean.FALSE,
                Boolean.TRUE);
    }
}
