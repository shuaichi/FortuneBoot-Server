package com.fortuneboot.domain.query.fortune.deposit;

import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 存单分页查询。
 *
 * @author fortuneboot
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositQuery extends AbstractLambdaPageQuery<FortuneDepositEntity> {

    @NotNull @Positive
    private Long bookId;
    /** 状态过滤（可选）。 */
    private Integer status;

    @Override
    public com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FortuneDepositEntity> addQueryCondition() {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FortuneDepositEntity> w =
                com.fortuneboot.common.utils.mybatis.WrapperUtil.getLambdaQueryWrapper(FortuneDepositEntity.class);
        w.eq(FortuneDepositEntity::getBookId, bookId)
                .eq(status != null, FortuneDepositEntity::getStatus, status)
                .orderByDesc(FortuneDepositEntity::getDepositId);
        return w;
    }
}
