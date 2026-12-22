package com.fortuneboot.domain.query.fortune.order;

import java.util.ArrayList;
import java.util.List;

/**
 * 单据分页参数工具。
 * <p>分页默认值与上限只在此处定义，供各查询对象、Repository和Service复用。
 *
 * @author work.chi.zhang@gmail.com
 * @date 2026/10/9
 */
public final class FinanceOrderPageUtil {

    public static final int DEFAULT_PAGE_NUM = 1;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private FinanceOrderPageUtil() {
    }

    public static int pageNum(Integer pageNum) {
        return pageNum == null || pageNum < DEFAULT_PAGE_NUM ? DEFAULT_PAGE_NUM : pageNum;
    }

    public static int pageSize(Integer pageSize) {
        return pageSize == null || pageSize < 1 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
    }

    /**
     * 内存分页，用于必须先做业务过滤的列表。
     * <p>【工程陷阱说明 / 防误报】：
     * 必须使用 64 位 {@code long} 计算起始偏移量 {@code from}，防止超大 {@code pageNum} 与 {@code pageSize}
     * 在 32 位 {@code int} 乘法中发生有符号溢出变为负数，进而触发 {@code List.subList} 越界异常导致 HTTP 500。
     */
    public static <T> List<T> paginate(List<T> rows, Integer pageNum, Integer pageSize) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        int resolvedPageNum = pageNum(pageNum);
        int resolvedPageSize = pageSize(pageSize);
        long from = (long) (resolvedPageNum - 1) * resolvedPageSize;
        if (from >= rows.size()) {
            return List.of();
        }
        int fromIndex = (int) from;
        int toIndex = (int) Math.min(from + resolvedPageSize, (long) rows.size());
        return new ArrayList<>(rows.subList(fromIndex, toIndex));
    }
}
