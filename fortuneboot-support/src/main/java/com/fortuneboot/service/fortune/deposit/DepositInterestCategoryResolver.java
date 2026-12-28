package com.fortuneboot.service.fortune.deposit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 存单利息收入分类解析器（PRD v2.1 §1 #4）。
 * <p>
 * 1. 建单/改单显式传入 interestCategoryId 时，严格校验必须为同账本、启用且未在回收站中的收入分类（CategoryType=2）；
 * 2. 未指定或后续派息/提前支取时原绑定分类已被用户删除/停用的，自动软回退至同账本启用收入分类「理财收益」（不存在则自动创建）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DepositInterestCategoryResolver {

    private final FortuneCategoryRepo fortuneCategoryRepo;

    public Long validateExplicitOrResolveDefault(Long bookId, Long explicitCategoryId) {
        if (explicitCategoryId != null) {
            FortuneCategoryEntity category = fortuneCategoryRepo.getById(explicitCategoryId);
            if (!isUsableIncomeCategory(bookId, category)) {
                throw new ApiException(ErrorCode.Business.DEPOSIT_PARAM_INVALID,
                        "所选利息收益分类不存在、已停用或不属于该账本的收入分类");
            }
            return category.getCategoryId();
        }
        return resolveOrCreateDefaultIncomeCategory(bookId);
    }

    public Long resolveForSettlementWithFallback(Long bookId, Long boundCategoryId) {
        if (boundCategoryId != null) {
            FortuneCategoryEntity category = fortuneCategoryRepo.getById(boundCategoryId);
            if (isUsableIncomeCategory(bookId, category)) {
                return category.getCategoryId();
            }
            log.warn("[存单派息分类软回退] 存单原绑定分类不可用(bookId={}, categoryId={})，自动回退至默认「{}」分类",
                    bookId, boundCategoryId, DepositConstants.INTEREST_CATEGORY_NAME);
        }
        return resolveOrCreateDefaultIncomeCategory(bookId);
    }

    private Long resolveOrCreateDefaultIncomeCategory(Long bookId) {
        List<FortuneCategoryEntity> matches = fortuneCategoryRepo.list(
                new LambdaQueryWrapper<FortuneCategoryEntity>()
                        .eq(FortuneCategoryEntity::getBookId, bookId)
                        .eq(FortuneCategoryEntity::getCategoryType, CategoryTypeEnum.INCOME.getValue())
                        .eq(FortuneCategoryEntity::getCategoryName, DepositConstants.INTEREST_CATEGORY_NAME)
                        .orderByAsc(FortuneCategoryEntity::getCategoryId));

        for (FortuneCategoryEntity candidate : matches) {
            if (isUsableIncomeCategory(bookId, candidate)) {
                return candidate.getCategoryId();
            }
        }

        // 若存在同名但处于停用/回收站的分类，为避免破坏用户手工禁用意图或唯一性歧义，直接恢复或新建一条启用收入分类
        if (!matches.isEmpty()) {
            FortuneCategoryEntity existing = matches.get(0);
            existing.setEnable(Boolean.TRUE);
            existing.setRecycleBin(Boolean.FALSE);
            fortuneCategoryRepo.updateById(existing);
            return existing.getCategoryId();
        }

        FortuneCategoryEntity created = new FortuneCategoryEntity();
        created.setBookId(bookId);
        created.setParentId(-1L);
        created.setCategoryName(DepositConstants.INTEREST_CATEGORY_NAME);
        created.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        created.setIcon("ri:coins-line");
        created.setSort(99);
        created.setEnable(Boolean.TRUE);
        created.setRecycleBin(Boolean.FALSE);
        created.setRemark("存单利息默认收入分类");
        fortuneCategoryRepo.save(created);
        return created.getCategoryId();
    }

    private boolean isUsableIncomeCategory(Long bookId, FortuneCategoryEntity category) {
        return category != null
                && Objects.equals(bookId, category.getBookId())
                && Objects.equals(CategoryTypeEnum.INCOME.getValue(), category.getCategoryType())
                && Boolean.TRUE.equals(category.getEnable())
                && !Boolean.TRUE.equals(category.getRecycleBin());
    }
}
