package com.fortuneboot.domain.vo.fortune.include;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 分类统计查询实体
 *
 * @author zhangchi118
 * @date 2025/2/28 16:23
 **/
@Data
public class CategoryIncludeQuery {

    /**
     * 账本id
     */
    @NotNull(message = "账本不能为空")
    @Positive(message = "账本ID必须是正数")
    private Long bookId;

    /**
     * 开始日期
     */
    private LocalDate startDate;

    /**
     * 结束日期
     */
    private LocalDate endDate;

    /**
     * 标题
     */
    private String title;

    /**
     * 分类
     */
    @Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Long> categoryIds;

    /**
     * 标签
     */
    @Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Long> tagIds;

    /**
     * 交易对象
     */
    @Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Long> payeeIds;

    /**
     * 账户
     */
    @Size(max = 500, message = "筛选集合元素数量不能超过500")
    private List<Long> accountIds;
}
