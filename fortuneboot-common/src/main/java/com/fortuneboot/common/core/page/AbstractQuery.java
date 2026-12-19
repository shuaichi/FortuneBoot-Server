package com.fortuneboot.common.core.page;

import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.utils.time.DatePickUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonFormat.Shape;
import java.util.Date;
import lombok.Data;

/**
 * 如果是简单的排序 和 时间范围筛选  可以使用内置的这几个字段
 * @author valarchie
 */
@Data
public abstract class AbstractQuery<T> {

    protected String orderColumn;

    protected String orderDirection;

    protected String timeRangeColumn;

    @JsonFormat(shape = Shape.STRING, pattern = "yyyy-MM-dd")
    private Date beginTime;

    @JsonFormat(shape = Shape.STRING, pattern = "yyyy-MM-dd")
    private Date endTime;

    private static final String ASC = "ascending";
    private static final String DESC = "descending";
    private static final int MAX_COLUMN_LENGTH = 128;

    /**
     * 生成query conditions
     *
     * @return 添加条件后的QueryWrapper
     */
    public QueryWrapper<T> toQueryWrapper() {
        QueryWrapper<T> queryWrapper = addQueryCondition();
        addSortCondition(queryWrapper);
        addTimeCondition(queryWrapper);

        return queryWrapper;
    }

    public abstract QueryWrapper<T> addQueryCondition();

    public void addSortCondition(QueryWrapper<T> queryWrapper) {
        if (queryWrapper == null || StrUtil.isEmpty(orderColumn)) {
            return;
        }
        // 白名单校验，仅允许字母、数字和下划线，以防SQL注入与ReDoS
        if (!isSafeIdentifier(orderColumn, false)) {
            throw new IllegalArgumentException("非法的排序参数");
        }

        Boolean sortDirection = convertSortDirection();
        if (sortDirection != null) {
            queryWrapper.orderBy(StrUtil.isNotEmpty(orderColumn), sortDirection,
                StrUtil.toUnderlineCase(orderColumn));
        }
    }

    public void addTimeCondition(QueryWrapper<T> queryWrapper) {
        if (queryWrapper != null
            && StrUtil.isNotEmpty(this.timeRangeColumn)
            && (beginTime != null || endTime != null)) {
            if (!isSafeIdentifier(this.timeRangeColumn, true)) {
                throw new IllegalArgumentException("非法的时间筛选参数");
            }
            String column;
            int dotIndex = this.timeRangeColumn.indexOf('.');
            if (dotIndex > 0) {
                String alias = this.timeRangeColumn.substring(0, dotIndex);
                String field = this.timeRangeColumn.substring(dotIndex + 1);
                column = alias + "." + StrUtil.toUnderlineCase(field);
            } else {
                column = StrUtil.toUnderlineCase(this.timeRangeColumn);
            }
            queryWrapper
                .ge(beginTime != null, column, DatePickUtil.getBeginOfTheDay(beginTime))
                .le(endTime != null, column, DatePickUtil.getEndOfTheDay(endTime));
        }
    }

    private static boolean isSafeIdentifier(String value, boolean allowSingleDot) {
        if (value == null || value.isEmpty() || value.length() > MAX_COLUMN_LENGTH) {
            return false;
        }
        int dotIndex = -1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') {
                continue;
            }
            if (allowSingleDot && c == '.' && dotIndex < 0 && i > 0 && i < value.length() - 1) {
                dotIndex = i;
                continue;
            }
            return false;
        }
        return true;
    }

    /**
     * 获取前端传来的排序方向  转换成MyBatisPlus所需的排序参数 boolean=isAsc
     * @return 排序顺序， null为无排序
     */
    public Boolean convertSortDirection() {
        Boolean isAsc = null;
        if (StrUtil.isEmpty(this.orderDirection)) {
            return isAsc;
        }

        if (ASC.equals(this.orderDirection)) {
            isAsc = true;
        }
        if (DESC.equals(this.orderDirection)) {
            isAsc = false;
        }

        return isAsc;
    }

}
