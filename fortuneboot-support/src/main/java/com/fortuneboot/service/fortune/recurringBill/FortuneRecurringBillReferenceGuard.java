package com.fortuneboot.service.fortune.recurringBill;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 周期记账规则关联档案引用保护。
 * <p>防止尚未产生历史账单但已被周期规则引用的账户、分类、标签、交易对象或成员被直接删除导致后台 Quartz 静默失败。
 */
@Component
@RequiredArgsConstructor
public class FortuneRecurringBillReferenceGuard {

    private final FortuneRecurringBillRuleRepo recurringBillRuleRepo;
    private final FortuneBookRepo fortuneBookRepo;

    public void ensureAccountNotReferenced(Long groupId, Long accountId, String accountName) {
        if (groupId == null || accountId == null) {
            return;
        }
        List<FortuneBookEntity> books = fortuneBookRepo.getByGroupId(groupId);
        if (CollectionUtils.isEmpty(books)) {
            return;
        }
        List<Long> bookIds = books.stream().map(FortuneBookEntity::getBookId).filter(Objects::nonNull).toList();
        if (bookIds.isEmpty()) {
            return;
        }
        List<FortuneRecurringBillRuleEntity> rules = new java.util.ArrayList<>();
        for (int start = 0; start < bookIds.size(); start += 500) {
            List<Long> chunk = bookIds.subList(start, Math.min(start + 500, bookIds.size()));
            rules.addAll(recurringBillRuleRepo.list(
                    new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                            .in(FortuneRecurringBillRuleEntity::getBookId, chunk)));
        }
        if (anyRuleMatches(rules, cmd -> Objects.equals(cmd.getAccountId(), accountId)
                || Objects.equals(cmd.getToAccountId(), accountId))) {
            throw new ApiException(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE, accountName);
        }
    }

    public void ensureCategoryNotReferenced(Long bookId, Long categoryId) {
        if (anyBookRuleMatches(bookId, cmd -> hasCategory(cmd, categoryId))) {
            throw new ApiException(ErrorCode.Business.CATEGORY_ALREADY_USED);
        }
    }

    public void ensureTagNotReferenced(Long bookId, Long tagId) {
        if (anyBookRuleMatches(bookId, cmd -> CollectionUtils.isNotEmpty(cmd.getTagIdList())
                && cmd.getTagIdList().contains(tagId))) {
            throw new ApiException(ErrorCode.Business.TAG_ALREADY_USED);
        }
    }

    public void ensurePayeeNotReferenced(Long bookId, Long payeeId) {
        if (anyBookRuleMatches(bookId, cmd -> Objects.equals(cmd.getPayeeId(), payeeId))) {
            throw new ApiException(ErrorCode.Business.PAYEE_ALREADY_USED);
        }
    }

    public void ensureMemberNotReferenced(Long bookId, Long memberId) {
        if (anyBookRuleMatches(bookId, cmd -> CollectionUtils.isNotEmpty(cmd.getMemberIdList())
                && cmd.getMemberIdList().contains(memberId))) {
            throw new ApiException(ErrorCode.Business.MEMBER_ALREADY_USED);
        }
    }

    private boolean hasCategory(FortuneBillAddCommand cmd, Long categoryId) {
        boolean inMain = CollectionUtils.isNotEmpty(cmd.getCategoryAmountPair())
                && cmd.getCategoryAmountPair().stream()
                .filter(Objects::nonNull)
                .map(CategoryAmountDTO::getCategoryId)
                .anyMatch(id -> Objects.equals(id, categoryId));
        if (inMain) {
            return true;
        }
        return CollectionUtils.isNotEmpty(cmd.getExtras())
                && cmd.getExtras().stream()
                .filter(Objects::nonNull)
                .map(FortuneBillExtraAddCommand::getCategoryId)
                .anyMatch(id -> Objects.equals(id, categoryId));
    }

    private boolean anyBookRuleMatches(Long bookId, Predicate<FortuneBillAddCommand> predicate) {
        if (bookId == null) {
            return false;
        }
        List<FortuneRecurringBillRuleEntity> rules = recurringBillRuleRepo.list(
                new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                        .eq(FortuneRecurringBillRuleEntity::getBookId, bookId));
        return anyRuleMatches(rules, predicate);
    }

    private boolean anyRuleMatches(List<FortuneRecurringBillRuleEntity> rules,
                                   Predicate<FortuneBillAddCommand> predicate) {
        if (CollectionUtils.isEmpty(rules)) {
            return false;
        }
        for (FortuneRecurringBillRuleEntity rule : rules) {
            if (rule == null || StringUtils.isBlank(rule.getBillRequest())) {
                continue;
            }
            FortuneBillAddCommand cmd = JacksonUtil.from(rule.getBillRequest(), FortuneBillAddCommand.class);
            if (cmd != null && predicate.test(cmd)) {
                return true;
            }
        }
        return false;
    }
}
