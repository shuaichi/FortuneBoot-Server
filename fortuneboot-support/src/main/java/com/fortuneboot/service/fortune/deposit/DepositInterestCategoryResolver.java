package com.fortuneboot.service.fortune.deposit;

import com.fortuneboot.common.constant.DepositConstants;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 解析（必要时创建）账本内名为「理财收益」的收入分类。
 *
 * @author fortuneboot
 */
@Component
@RequiredArgsConstructor
public class DepositInterestCategoryResolver {

    private final FortuneCategoryRepo fortuneCategoryRepo;
    private final FortuneCategoryService fortuneCategoryService;

    /** 返回账本内「理财收益」收入分类ID；不存在则建一个顶级收入分类。 */
    public Long resolveOrCreate(Long bookId) {
        List<FortuneCategoryEntity> incomeCategories =
                fortuneCategoryRepo.getEnableCategoryList(bookId, CategoryTypeEnum.INCOME.getValue());
        if (incomeCategories != null) {
            for (FortuneCategoryEntity category : incomeCategories) {
                if (DepositConstants.INTEREST_CATEGORY_NAME.equals(category.getCategoryName())) {
                    return category.getCategoryId();
                }
            }
        }
        FortuneCategoryAddCommand command = new FortuneCategoryAddCommand();
        command.setBookId(bookId);
        command.setCategoryName(DepositConstants.INTEREST_CATEGORY_NAME);
        command.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        command.setParentId(-1L);
        command.setEnable(Boolean.TRUE);
        FortuneCategoryEntity created = fortuneCategoryService.add(command);
        return Objects.requireNonNull(created).getCategoryId();
    }
}
