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
 * 归物视图对象（支持无状态实时注入关联净投入 accumulatedCost 与综合净成本 netTotalCost）
 *
 * @author zhangchi118
 * @date 2025/5/6 14:43
 **/
@Data
public class FortuneGoodsKeeperVo {

    public FortuneGoodsKeeperVo(FortuneGoodsKeeperEntity entity) {
        this(entity, BigDecimal.ZERO, 0L, 0L);
    }

    public FortuneGoodsKeeperVo(FortuneGoodsKeeperEntity entity,
                                BigDecimal accumulatedCost,
                                Long linkedBillCount,
                                Long linkedIncomeCount) {
        if (Objects.nonNull(entity)) {
            BeanUtils.copyProperties(entity, this);
        }
        this.useByTimes = entity != null && Boolean.TRUE.equals(entity.getUseByTimes());
        this.holdingTime = this.calculateHoldingTime();
        this.useByTimesDesc = Boolean.TRUE.equals(this.useByTimes) ? "是" : "否";
        this.statusDesc = GoodsKeeperStatusEnum.getDescByIndex(this.status);
        this.isOverWarranty = this.calculateIsOverWarranty();
        this.applyCostAggregation(accumulatedCost, linkedBillCount, linkedIncomeCount);
    }

    /**
     * 应用批量聚合后的关联账单净投入，统一重算综合净成本与日均/次均成本
     */
    public void applyCostAggregation(BigDecimal accumulatedCost,
                                     Long linkedBillCount,
                                     Long linkedIncomeCount) {
        BigDecimal scaledAcc = Optional.ofNullable(accumulatedCost).orElse(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        this.accumulatedCost = scaledAcc;
        this.linkedBillCount = Optional.ofNullable(linkedBillCount).orElse(0L);
        this.hasLinkedIncome = Optional.ofNullable(linkedIncomeCount).orElse(0L) > 0L;
        this.netTotalCost = this.calculateNetTotalCost();
        this.dailyAverageCost = this.calculateDailyAverageCost();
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

    private BigDecimal calculateNetTotalCost() {
        BigDecimal currentPrice = Optional.ofNullable(this.price).orElse(BigDecimal.ZERO);
        BigDecimal accCost = Optional.ofNullable(this.accumulatedCost).orElse(BigDecimal.ZERO);
        BigDecimal soldDeduction = Objects.equals(this.status, GoodsKeeperStatusEnum.SOLD.getValue())
                ? Optional.ofNullable(this.soldPrice).orElse(BigDecimal.ZERO)
                : BigDecimal.ZERO;
        return currentPrice.add(accCost).subtract(soldDeduction).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 计算日均 / 次均综合净成本
     */
    private BigDecimal calculateDailyAverageCost() {
        BigDecimal netCost = this.calculateNetTotalCost();
        BigDecimal between;
        if (Boolean.TRUE.equals(this.useByTimes)) {
            between = this.usageNum == null ? BigDecimal.ZERO : BigDecimal.valueOf(this.usageNum);
        } else {
            this.usageNum = null;
            between = this.holdingTime == null ? BigDecimal.ZERO : BigDecimal.valueOf(this.holdingTime);
        }
        if (between.compareTo(BigDecimal.ZERO) <= 0) {
            return netCost.setScale(2, RoundingMode.HALF_UP);
        }
        return netCost.divide(between, 2, RoundingMode.HALF_UP);
    }

    private String calculateIsOverWarranty() {
        if (Objects.nonNull(this.warrantyDate)) {
            return LocalDate.now().isAfter(this.warrantyDate) ? "已过保" : "未过保";
        } else {
            return StringUtils.EMPTY;
        }
    }

    private Long goodsKeeperId;

    private Long bookId;

    private String goodsName;

    private Long categoryId;

    private String categoryName;

    private Long tagId;

    private String tagName;

    /**
     * 购入原价
     */
    private BigDecimal price;

    /**
     * 关联有效已确认流水折算净投入（Σ支出 - Σ收入）
     */
    private BigDecimal accumulatedCost;

    /**
     * 物品全周期综合净成本（price + accumulatedCost - soldDeduction）
     */
    private BigDecimal netTotalCost;

    /**
     * 关联有效已确认流水笔数
     */
    private Long linkedBillCount;

    /**
     * 是否已关联收入类回血流水（供前端切换 SOLD 填写售出价时防双计提示）
     */
    private Boolean hasLinkedIncome;

    @NotNull
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    private Long holdingTime;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate warrantyDate;

    private String isOverWarranty;

    private Boolean useByTimes;

    private String useByTimesDesc;

    private Long usageNum;

    private Integer status;

    private String statusDesc;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate retiredDate;

    private BigDecimal soldPrice;

    private String remark;

    private Boolean hasFile;

    private List<FortuneFileVo> fileList;

    private BigDecimal dailyAverageCost;
}
