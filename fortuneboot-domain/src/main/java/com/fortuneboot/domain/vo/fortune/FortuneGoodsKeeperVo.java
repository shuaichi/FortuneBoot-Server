package com.fortuneboot.domain.vo.fortune;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 归物
 *
 * @author zhangchi118
 * @date 2025/5/6 14:43
 **/
@Data
public class FortuneGoodsKeeperVo {

    public FortuneGoodsKeeperVo(FortuneGoodsKeeperEntity entity) {
        if (Objects.nonNull(entity)) {
            BeanUtils.copyProperties(entity, this);
        }
        this.useByTimes = entity != null && Boolean.TRUE.equals(entity.getUseByTimes());
        this.holdingTime = this.calculateHoldingTime();
        this.dailyAverageCost = this.calculateDailyAverageCost();
        this.useByTimesDesc = Boolean.TRUE.equals(this.useByTimes) ? "是" : "否";
        this.statusDesc = GoodsKeeperStatusEnum.getDescByIndex(this.status);
        this.isOverWarranty = this.calculateIsOverWarranty();
    }

    private Long calculateHoldingTime() {
        if (this.purchaseDate == null) {
            return 0L;
        }
        LocalDate endDate = Objects.equals(this.status, GoodsKeeperStatusEnum.ACTIVE.getValue())
                ? LocalDate.now()
                : (this.retiredDate != null ? this.retiredDate : LocalDate.now());
        return Math.max(0L, endDate.toEpochDay() - this.purchaseDate.toEpochDay() + 1);
    }

    /**
     * 计算平均使用成本
     */
    private BigDecimal calculateDailyAverageCost() {
        BigDecimal currentPrice = Optional.ofNullable(this.price).orElse(BigDecimal.ZERO);
        BigDecimal soldDeduction = Objects.equals(this.status, GoodsKeeperStatusEnum.SOLD.getValue())
                ? Optional.ofNullable(this.soldPrice).orElse(BigDecimal.ZERO)
                : BigDecimal.ZERO;
        BigDecimal netPrice = currentPrice.subtract(soldDeduction);
        BigDecimal between;
        if (Boolean.TRUE.equals(this.useByTimes)) {
            between = this.usageNum == null ? BigDecimal.ZERO : BigDecimal.valueOf(this.usageNum);
        } else {
            this.usageNum = null;
            between = this.holdingTime == null ? BigDecimal.ZERO : BigDecimal.valueOf(this.holdingTime);
        }
        if (between.compareTo(BigDecimal.ZERO) <= 0) {
            return netPrice.setScale(2, RoundingMode.HALF_UP);
        }
        // 计算公式：(价格 - 出二手价格（没有则是0）) / 使用次数(时间间隔)
        return netPrice.divide(between, 2, RoundingMode.HALF_UP);
    }

    /**
     * 是否过保
     *
     * @return
     */
    private String calculateIsOverWarranty() {
        if (Objects.nonNull(this.warrantyDate)) {
            return LocalDate.now().isAfter(this.warrantyDate) ? "已过保" : "未过保";
        } else {
            return StringUtils.EMPTY;
        }
    }

    /**
     * id
     */
    private Long goodsKeeperId;

    /**
     * 账本id
     */
    private Long bookId;

    /**
     * 物品名称
     */
    private String goodsName;

    /**
     * 分类id
     */
    private Long categoryId;

    /**
     * 分类名称
     */
    private String categoryName;

    /**
     * 标签id
     */
    private Long tagId;

    /**
     * 标签名称
     */
    private String tagName;

    /**
     * 价格
     */
    private BigDecimal price;

    /**
     * 购买日期
     */
    @NotNull
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    /**
     * 持有时间(天)
     */
    private Long holdingTime;

    /**
     * 保修日期
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate warrantyDate;

    /**
     * 是否过保
     */
    private String isOverWarranty;

    /**
     * 按次使用
     */
    private Boolean useByTimes;

    /**
     * 按次使用描述
     */
    private String useByTimesDesc;

    /**
     * 使用次数
     */
    private Long usageNum;

    /**
     * 状态
     *
     * @see com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum
     */
    private Integer status;

    /**
     * 状态描述
     */
    private String statusDesc;

    /**
     * 退役时间
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate retiredDate;

    /**
     * 出售价格
     */
    private BigDecimal soldPrice;

    /**
     * 备注
     */
    private String remark;

    /**
     * 是否存在附件
     */
    private Boolean hasFile;

    /**
     * 附件列表（按需填充，可 JSON 序列化）
     */
    private List<FortuneFileVo> fileList;

    /**
     * 日均成本
     */
    private BigDecimal dailyAverageCost;
}
