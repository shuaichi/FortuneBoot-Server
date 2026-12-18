package com.fortuneboot.domain.query.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.common.enums.common.DeleteEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;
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
     * 账户id
     */
    private Integer accountId;

    /**
     * 账单类型
     */
    private Integer billType;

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
    private List<Integer> categoryIds;

    /**
     * 标签id
     */
    private List<Integer> tagIds;

    /**
     * 成员id
     */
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
     * 是否有文件
     * TODO 待开发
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
        QueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getQueryWrapper(FortuneBillEntity.class, Boolean.FALSE);
        queryWrapper.eq(Objects.nonNull(bookId), "bill.book_id", bookId)
                .eq(Objects.nonNull(billType), "bill.bill_type", billType)
                .and(Objects.nonNull(accountId), wrapper -> wrapper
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

    private String normalizeStartDateParam(String rawStart) {
        if (StringUtils.isBlank(rawStart)) {
            return null;
        }
        String trimmed = rawStart.trim();
        if (trimmed.length() < 10) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易开始日期格式非法，需为 yyyy-MM-dd");
        }
        try {
            LocalDate.parse(trimmed.substring(0, 10));
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易开始日期格式非法，需为 yyyy-MM-dd");
        }
        return trimmed;
    }

    private String parseExclusiveEndDateParam(String rawEnd) {
        if (StringUtils.isBlank(rawEnd)) {
            return null;
        }
        String trimmed = rawEnd.trim();
        if (trimmed.length() < 10) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易结束日期格式非法，需为 yyyy-MM-dd");
        }
        try {
            return LocalDate.parse(trimmed.substring(0, 10)).plusDays(1).toString();
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "交易结束日期格式非法，需为 yyyy-MM-dd");
        }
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
