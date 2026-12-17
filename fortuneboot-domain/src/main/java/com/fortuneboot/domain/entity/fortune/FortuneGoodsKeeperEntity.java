package com.fortuneboot.domain.entity.fortune;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fortuneboot.common.core.base.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 归物实体类
 *
 * @author zhangchi118
 * @date 2025/5/6 10:34
 **/
@Data
@TableName("fortune_goods_keeper")
@EqualsAndHashCode(callSuper = true)
public class FortuneGoodsKeeperEntity extends BaseEntity<FortuneGoodsKeeperEntity> {

    @Schema(description = "主键")
    @TableId(value = "goods_keeper_id", type = IdType.AUTO)
    private Long goodsKeeperId;

    @Schema(description = "所属账本id")
    @TableField("book_id")
    private Long bookId;

    @Schema(description = "物品名称")
    @TableField("goods_name")
    private String goodsName;

    @Schema(description = "分类id")
    @TableField("category_id")
    private Long categoryId;

    @Schema(description = "标签id")
    @TableField(value = "tag_id", updateStrategy = FieldStrategy.ALWAYS)
    private Long tagId;

    @Schema(description = "价格")
    @TableField("price")
    private BigDecimal price;

    @Schema(description = "购买日期")
    @TableField("purchase_date")
    private LocalDate purchaseDate;

    @Schema(description = "保修日期")
    @TableField(value = "warranty_date", updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate warrantyDate;

    @Schema(description = "按次使用")
    @TableField("use_by_times")
    private Boolean useByTimes;

    @Schema(description = "使用次数")
    @TableField(value = "usage_num", updateStrategy = FieldStrategy.ALWAYS)
    private Long usageNum;

    @Schema(description = "状态")
    @TableField("status")
    private Integer status;

    @Schema(description = "退役日期")
    @TableField(value = "retired_date", updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate retiredDate;

    @Schema(description = "售出价格")
    @TableField(value = "sold_price", updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal soldPrice;

    @Schema(description = "备注")
    @TableField(value = "remark", updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

}
