package com.fortuneboot.domain.vo.fortune.include;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 柱状图
 *
 * @author zhangchi118
 * @date 2025/3/2 16:14
 **/
@Data
public class FortuneBarVo {

    /**
     * 维度实体主键（如 tagId / memberId，用于前端树节点无歧义映射）
     */
    private Long id;

    /**
     * 名称
     */
    private String name;

    /**
     * 值
     */
    private BigDecimal value;
}
