package com.fortuneboot.domain.query.fortune.deposit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Objects;

@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneDepositQuery extends AbstractLambdaPageQuery<FortuneDepositEntity> {

    @NotNull(message = "账本ID不能为空")
    @Positive
    private Long bookId;

    private Integer status;

    @Size(max = 50, message = "存单名称长度不能超过50个字符")
    private String depositName;

    private Long payeeId;

    private Long bankAccountId;

    @Size(max = 16, message = "币种长度不能超过16个字符")
    private String currencyCode;

    @Size(max = 500, message = "单次指定存单ID数量不能超过500条")
    private List<Long> depositIds;

    @Override
    public LambdaQueryWrapper<FortuneDepositEntity> addQueryCondition() {
        LambdaQueryWrapper<FortuneDepositEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Objects.nonNull(bookId), FortuneDepositEntity::getBookId, bookId)
                .eq(Objects.nonNull(status), FortuneDepositEntity::getStatus, status)
                .eq(Objects.nonNull(payeeId), FortuneDepositEntity::getPayeeId, payeeId)
                .eq(Objects.nonNull(bankAccountId), FortuneDepositEntity::getBankAccountId, bankAccountId)
                .eq(StringUtils.isNotBlank(currencyCode), FortuneDepositEntity::getCurrencyCode,
                        StringUtils.trimToNull(currencyCode) == null ? null : currencyCode.trim().toUpperCase())
                .like(StringUtils.isNotBlank(depositName), FortuneDepositEntity::getDepositName, depositName)
                .in(CollectionUtils.isNotEmpty(depositIds), FortuneDepositEntity::getDepositId, depositIds)
                .orderByAsc(FortuneDepositEntity::getStatus)
                .orderByAsc(FortuneDepositEntity::getMaturityDate)
                .orderByDesc(FortuneDepositEntity::getDepositId);
        return wrapper;
    }
}
