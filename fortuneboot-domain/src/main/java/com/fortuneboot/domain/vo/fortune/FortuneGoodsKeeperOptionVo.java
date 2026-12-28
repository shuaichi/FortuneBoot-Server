package com.fortuneboot.domain.vo.fortune;

import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

/**
 * 归物下拉选项（附实时多币种折算后的关联净投入与综合净成本）
 */
@Data
@NoArgsConstructor
public class FortuneGoodsKeeperOptionVo {

    private Long goodsKeeperId;

    private String goodsName;

    private Integer status;

    private BigDecimal price;

    private BigDecimal accumulatedCost;

    private BigDecimal netTotalCost;

    public FortuneGoodsKeeperOptionVo(FortuneGoodsKeeperEntity entity, BigDecimal accumulatedCost) {
        if (entity != null) {
            this.goodsKeeperId = entity.getGoodsKeeperId();
            this.goodsName = entity.getGoodsName();
            this.status = entity.getStatus();
            this.price = Optional.ofNullable(entity.getPrice()).orElse(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal acc = Optional.ofNullable(accumulatedCost).orElse(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            this.accumulatedCost = acc;
            BigDecimal soldDeduction = Objects.equals(entity.getStatus(), GoodsKeeperStatusEnum.SOLD.getValue())
                    ? Optional.ofNullable(entity.getSoldPrice()).orElse(BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            this.netTotalCost = this.price.add(acc).subtract(soldDeduction).setScale(2, RoundingMode.HALF_UP);
        }
    }
}
