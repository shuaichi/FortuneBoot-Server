package com.fortuneboot.common.core.page;

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/16 00:24
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class AbstractLambdaPageQuery<T> extends AbstractLambdaQuery<T> {

    /**
     * 最大分页页数（【工程陷阱说明 / 防误报】：好记账单列表支持跨多年深翻页，设为 10000 既满足数百万级账单翻页，
     * 又彻底阻断 Integer.MAX_VALUE 触发超大 OFFSET 全表扫描及 (pageNum - 1) * pageSize 整型乘法溢出）
     */
    public static final int MAX_PAGE_NUM = 10000;
    /**
     * 单页最大大小
     */
    public static final int MAX_PAGE_SIZE = 500;
    /**
     * 默认分页页数
     */
    public static final int DEFAULT_PAGE_NUM = 1;
    /**
     * 默认分页大小
     */
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_EXPORT_PAGE_SIZE = 10000;

    /**
     * 如果需要排序，需要重写getOrderField和getTimeRangeField两个方法
     * @return
     */
    @Override
    protected SFunction<T, ?> getOrderField() {
        return null;
    }

    @Override
    protected SFunction<T, Date> getTimeRangeField() {
        return null;
    }

    @Min(1)
    @Max(MAX_PAGE_NUM)
    protected Integer pageNum;

    @Min(1)
    @Max(MAX_PAGE_SIZE)
    protected Integer pageSize;

    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient Integer authorizedExportPageSize;

    public void enableExportPageSize(int exportPageSize) {
        int clamped = Math.max(1, Math.min(exportPageSize, MAX_EXPORT_PAGE_SIZE));
        this.authorizedExportPageSize = clamped;
        this.pageSize = clamped;
    }

    public boolean hasAuthorizedExportPageSize() {
        return this.authorizedExportPageSize != null;
    }

    public int resolveEffectivePageSize() {
        int effectiveMaxPageSize = authorizedExportPageSize != null ? authorizedExportPageSize : MAX_PAGE_SIZE;
        int resolved = ObjectUtil.defaultIfNull(pageSize, DEFAULT_PAGE_SIZE);
        if (resolved < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(resolved, effectiveMaxPageSize);
    }

    /**
     * 【工程陷阱说明 / 防误报】：
     * 普通分页查询一律钳制 {@code pageSize <= 500}，防止漏加 {@code @Valid} 时超大分页拖垮内存；
     * 仅服务端显式调用 {@link #enableExportPageSize(int)} 的导出流程允许最高 10000 条（与 {@code PaginationInnerInterceptor.maxLimit = 10000L} 对齐）。
     */
    public Page<T> toPage() {
        pageNum = ObjectUtil.defaultIfNull(pageNum, DEFAULT_PAGE_NUM);
        pageSize = ObjectUtil.defaultIfNull(pageSize, DEFAULT_PAGE_SIZE);
        if (pageNum < 1) {
            pageNum = DEFAULT_PAGE_NUM;
        } else if (pageNum > MAX_PAGE_NUM) {
            pageNum = MAX_PAGE_NUM;
        }
        int effectiveMaxPageSize = authorizedExportPageSize != null ? authorizedExportPageSize : MAX_PAGE_SIZE;
        if (pageSize < 1) {
            pageSize = DEFAULT_PAGE_SIZE;
        } else if (pageSize > effectiveMaxPageSize) {
            pageSize = effectiveMaxPageSize;
        }
        return new Page<>(pageNum, pageSize);
    }
}
