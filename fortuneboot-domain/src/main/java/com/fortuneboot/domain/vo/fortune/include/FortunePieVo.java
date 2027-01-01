package com.fortuneboot.domain.vo.fortune.include;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 饼图
 *
 * @author zhangchi118
 * @date 2025/2/22 22:14
 **/
@Data
public class FortunePieVo {

    /**
     * 维度实体主键（如 categoryId / payeeId，用于前端树节点无歧义映射）
     */
    private Long id;

    /**
     * 值
     */
    private BigDecimal value;

    /**
     * 名称
     */
    private String name;

    /**
     * 百分比
     */
    private BigDecimal percent;
}
