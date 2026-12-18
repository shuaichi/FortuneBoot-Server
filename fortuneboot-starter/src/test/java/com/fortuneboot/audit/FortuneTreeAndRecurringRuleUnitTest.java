package com.fortuneboot.audit;

import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.factory.fortune.model.FortuneAccountModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("原子单元测试：分类/标签 3 层高度边界、账户类型异常转换与周期记账启用守卫")
class FortuneTreeAndRecurringRuleUnitTest {

    @Test
    @DisplayName("分类与标签树：允许第 3 层节点，精确拦截第 4 层节点与回收站/已停用父节点")
    void categoryAndTagHeight_allowsLevel3AndBlocksLevel4() {
        FortuneCategoryRepo catRepo = mock(FortuneCategoryRepo.class);
        FortuneCategoryEntity l1 = buildCat(1L, -1L, 100L, true, false);
        FortuneCategoryEntity l2 = buildCat(2L, 1L, 100L, true, false);
        FortuneCategoryEntity l3 = buildCat(3L, 2L, 100L, false, false);
        when(catRepo.getById(1L)).thenReturn(l1);
        when(catRepo.getById(2L)).thenReturn(l2);
        when(catRepo.getById(3L)).thenReturn(l3);

        FortuneCategoryModel validL3 = new FortuneCategoryModel(catRepo);
        validL3.setBookId(100L);
        validL3.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        validL3.setParentId(2L);
        assertThatCode(validL3::checkHeight).doesNotThrowAnyException();

        FortuneCategoryModel invalidL4 = new FortuneCategoryModel(catRepo);
        invalidL4.setBookId(100L);
        invalidL4.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        invalidL4.setParentId(3L);
        assertThatThrownBy(invalidL4::checkHeight)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.TAG_HEIGHT_EXCEEDS_THREE);

        // 父级 l3 已停用时，子节点 checkParentDisabled 必须拦截
        FortuneCategoryModel childOfDisabled = new FortuneCategoryModel(catRepo);
        childOfDisabled.setParentId(3L);
        assertThatThrownBy(childOfDisabled::checkParentDisabled).isInstanceOf(ApiException.class);

        FortuneTagRepo tagRepo = mock(FortuneTagRepo.class);
        when(tagRepo.getById(11L)).thenReturn(buildTag(11L, -1L, 100L));
        when(tagRepo.getById(12L)).thenReturn(buildTag(12L, 11L, 100L));
        when(tagRepo.getById(13L)).thenReturn(buildTag(13L, 12L, 100L));

        FortuneTagModel tagL4 = new FortuneTagModel(tagRepo);
        tagL4.setBookId(100L);
        tagL4.setParentId(13L);
        assertThatThrownBy(tagL4::checkHeight)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.TAG_HEIGHT_EXCEEDS_THREE);
    }

    @Test
    @DisplayName("未知账户类型返回业务 ApiException(ACCOUNT_TYPE_ERROR) 而非未捕获 IllegalArgumentException")
    void checkAccountType_convertsUnknownTypeToApiException() {
        FortuneAccountModel accountModel = new FortuneAccountModel(mock(FortuneAccountRepo.class));
        accountModel.setAccountType(999);
        assertThatThrownBy(accountModel::checkAccountType)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_TYPE_ERROR);
    }

    @Test
    @DisplayName("周期记账规则：拦截 startDate > endDate、超最大执行次数启用与超结束日期启用")
    void recurringRule_guardsDateRangeAndExhaustedEnable() {
        FortuneRecurringBillRuleRepo repo = mock(FortuneRecurringBillRuleRepo.class);

        FortuneRecurringBillRuleModel invertedDates = new FortuneRecurringBillRuleModel(repo);
        invertedDates.setStartDate(LocalDate.of(2026, 6, 10));
        invertedDates.setEndDate(LocalDate.of(2026, 6, 1));
        assertThatThrownBy(invertedDates::validateDateRange)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        FortuneRecurringBillRuleModel exhausted = new FortuneRecurringBillRuleModel(repo);
        exhausted.setMaxExecutions(5L);
        exhausted.setExecutedCount(5L);
        assertThatThrownBy(exhausted::ensureCanBeEnabled).isInstanceOf(ApiException.class);

        FortuneRecurringBillRuleModel expired = new FortuneRecurringBillRuleModel(repo);
        expired.setEndDate(LocalDate.now().minusDays(1));
        assertThatThrownBy(expired::ensureCanBeEnabled).isInstanceOf(ApiException.class);
    }

    private FortuneCategoryEntity buildCat(Long id, Long parentId, Long bookId, boolean enable, boolean recycle) {
        FortuneCategoryEntity e = new FortuneCategoryEntity();
        e.setCategoryId(id);
        e.setParentId(parentId);
        e.setBookId(bookId);
        e.setCategoryName("C" + id);
        e.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        e.setEnable(enable);
        e.setRecycleBin(recycle);
        return e;
    }

    private FortuneTagEntity buildTag(Long id, Long parentId, Long bookId) {
        FortuneTagEntity e = new FortuneTagEntity();
        e.setTagId(id);
        e.setParentId(parentId);
        e.setBookId(bookId);
        e.setTagName("T" + id);
        e.setEnable(Boolean.TRUE);
        e.setRecycleBin(Boolean.FALSE);
        return e;
    }
}
