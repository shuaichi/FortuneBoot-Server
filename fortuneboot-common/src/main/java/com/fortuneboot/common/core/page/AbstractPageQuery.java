package com.fortuneboot.common.core.page;

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * @author valarchie
 */
@EqualsAndHashCode(callSuper = true)
@Data
public abstract class AbstractPageQuery<T> extends AbstractQuery<T> {

    /**
     * 最大分页页数
     */
    public static final int MAX_PAGE_NUM = 200;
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

    @Min(1)
    @Max(MAX_PAGE_NUM)
    protected Integer pageNum;
    @Min(1)
    @Max(MAX_PAGE_SIZE)
    protected Integer pageSize;

    /**
     * 服务端显式授权的导出分页上限（无公开 setter，禁止外部 HTTP 参数绑定覆盖）
     */
    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient Integer authorizedExportPageSize;

    public void enableExportPageSize(int exportPageSize) {
        int clamped = Math.max(1, Math.min(exportPageSize, MAX_EXPORT_PAGE_SIZE));
        this.authorizedExportPageSize = clamped;
        this.pageSize = clamped;
    }

    /**
     * 【工程陷阱说明 / 防误报】：
     * 1. 普通列表查询即使 Controller 漏写 {@code @Valid}，此处也会强制将 {@code pageSize} 钳制在 {@link #MAX_PAGE_SIZE}（500）以内；
     * 2. 服务端导出接口（如 {@code FortuneBillRest} Excel 导出）必须显式调用 {@link #enableExportPageSize(int)} 才能放行至最高 10000 条，
     *    与 {@code MyBatisConfig} 中 {@code PaginationInnerInterceptor.maxLimit = 10000L} 构成双层防线，切勿将插件层 10000L 误改成 500L。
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
