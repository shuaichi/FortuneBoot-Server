package com.fortuneboot.common.core.page;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * 分页模型类
 *
 * @author valarchie
 */
@Data
@NoArgsConstructor
public class PageDTO<T> {
    /**
     * 总记录数
     */
    private Long total;

    /**
     * 列表数据
     */
    private List<T> rows;

    /**
     * 当前账本流水单调修订水位号（M0-S4）
     */
    private Long bookRevision;

    /**
     * 实际生效的分页模式：KEYSET 或 OFFSET（M0-S4）
     */
    private String paginationMode;

    /**
     * 下一页时间排序键集游标（格式 yyyy-MM-dd HH:mm:ss，无游标时为 null）（M0-S4）
     */
    private String nextCursorTradeTime;

    /**
     * 下一页本币金额排序键集游标（无游标时为 null）（M0-S4）
     */
    private BigDecimal nextCursorAmount;

    /**
     * 下一页二级主键同向平局决胜游标（无游标时为 null）（M0-S4）
     */
    private Long nextCursorBillId;

    public PageDTO(List<T> list) {
        this.rows = list;
        this.total = (long) list.size();
    }

    public PageDTO(Page<T> page) {
        this.rows = page.getRecords();
        this.total = page.getTotal();
    }

    public PageDTO(List<T> list, Long count) {
        this.rows = list;
        this.total = count;
    }

    public static <T> PageDTO<T> empty() {
        return new PageDTO<>(Collections.emptyList());
    }

    /**
     * 映射行元素类型并完整保留 total、bookRevision、paginationMode 与四象限游标元数据（M0-S4）
     */
    public <R> PageDTO<R> mapRows(List<R> mappedRows) {
        PageDTO<R> target = new PageDTO<>(mappedRows, this.total);
        target.setBookRevision(this.bookRevision);
        target.setPaginationMode(this.paginationMode);
        target.setNextCursorTradeTime(this.nextCursorTradeTime);
        target.setNextCursorAmount(this.nextCursorAmount);
        target.setNextCursorBillId(this.nextCursorBillId);
        return target;
    }

}
