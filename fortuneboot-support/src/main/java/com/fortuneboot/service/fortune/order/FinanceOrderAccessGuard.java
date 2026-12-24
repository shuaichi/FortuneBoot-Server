package com.fortuneboot.service.fortune.order;

import com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.rule.fortune.order.FinanceOrderFieldRule;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.service.fortune.FortuneBillExtraCategoryValidator;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class FinanceOrderAccessGuard {

    private final FortuneBookRepo fortuneBookRepo;
    private final FortuneFinanceOrderRepo financeOrderRepo;
    private final FortuneBillRepo fortuneBillRepo;
    private final FortuneAccountRepo fortuneAccountRepo;
    private final FortuneCategoryRepo fortuneCategoryRepo;
    private final FortuneTagRepo fortuneTagRepo;
    private final FortuneMemberRepo fortuneMemberRepo;
    private final FortunePayeeRepo fortunePayeeRepo;
    private final FortuneBillExtraCategoryValidator extraCategoryValidator;

    public FortuneBookEntity loadBook(Long bookId) {
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        if (book == null || Boolean.TRUE.equals(book.getDeleted())) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, bookId, "账本");
        }
        return book;
    }

    public void checkBookUsable(FortuneBookEntity book) {
        if (Boolean.TRUE.equals(book.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.BOOK_PLEASE_MOVE_OUT_RECYCLE_BIN_FIRST);
        }
        if (Boolean.FALSE.equals(book.getEnable())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                    "账本已停用，无法执行该操作：" + book.getBookName());
        }
    }

    public FortuneFinanceOrderEntity loadOrder(Long bookId, Long orderId) {
        FortuneFinanceOrderEntity order = financeOrderRepo.getById(orderId);
        if (order == null || Boolean.TRUE.equals(order.getDeleted())) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, orderId, "单据");
        }
        if (!Objects.equals(order.getBookId(), bookId)) {
            throw new ApiException(ErrorCode.Business.ORDER_BOOK_NOT_MATCH);
        }
        return order;
    }

    public void validateOrderType(Integer type) {
        if (!orderTypeValid(type)) {
            throw new ApiException(ErrorCode.Business.ORDER_TYPE_MISMATCH, String.valueOf(type));
        }
    }

    public String resolveCounterpartyName(Long bookId, Long counterpartyId, String fallbackName) {
        if (counterpartyId == null) {
            String normalized = StringUtils.trimToEmpty(fallbackName);
            if (!FinanceOrderFieldRule.isValidCounterpartyName(normalized)) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "交易对象名称必须为1到64个字符");
            }
            return normalized;
        }
        FortunePayeeEntity payee = fortunePayeeRepo.getById(counterpartyId);
        if (payee == null || !Objects.equals(payee.getBookId(), bookId)
                || !Boolean.TRUE.equals(payee.getEnable())
                || Boolean.TRUE.equals(payee.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "交易对象不存在或不可用");
        }
        return payee.getPayeeName();
    }

    public FortuneFinanceOrderEntity loadMutableOrder(FortuneBookEntity book, Long orderId,
                                                       boolean allowDraft) {
        FortuneFinanceOrderEntity order = loadOrder(book.getBookId(), orderId);
        if (!Objects.equals(order.getStatus(), FinanceOrderStatusEnum.USING.getValue())
                && !(allowDraft && Objects.equals(order.getStatus(), FinanceOrderStatusEnum.INIT.getValue()))) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        checkReconciliationReady(order);
        if (order.getCurrencyCode() == null) {
            order.setCurrencyCode(book.getDefaultCurrency());
        }
        if (!orderTypeValid(order.getType())) {
            throw new ApiException(ErrorCode.Business.ORDER_TYPE_MISMATCH);
        }
        return order;
    }

    public void checkReconciliationReady(FortuneFinanceOrderEntity order) {
        if (!FinanceOrderReconciliationStatusEnum.isReadyValue(order.getReconciliationStatus())) {
            throw new ApiException(ErrorCode.Business.ORDER_RECONCILIATION_REQUIRED);
        }
    }

    public FinanceOrderEntryCommand normalizeCommand(FortuneFinanceOrderEntity order,
                                                     FinanceOrderEntryCommand command) {
        if (command == null || command.getBillType() == null || !orderTypeValid(order.getType())) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "流水内容不能为空");
        }
        if (!Objects.equals(command.getBookId(), order.getBookId())
                || !Objects.equals(command.getOrderId(), order.getOrderId())) {
            throw new ApiException(ErrorCode.Business.ORDER_BOOK_NOT_MATCH);
        }
        // 【工程约束 / 防误报】M0-S4：允许单据分录请求省略 tradeTime，由下游 FinanceOrderBillFactory 区分
        // ADD（补服务端标准时区当前整秒）与 MODIFY（100% 保留数据库历史原值），避免阻塞空 tradeTime 入参。
        if (!FinanceOrderFieldRule.isValidTitle(command.getTitle()) || command.getConfirm() == null) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "标题和确认状态必填");
        }
        FinanceOrderComponentEnum component = FinanceOrderComponentEnum.getByValue(command.getOrderComponent());
        if (component == null) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "单据组件非法");
        }
        command.setBookId(order.getBookId());
        command.setOrderId(order.getOrderId());
        command.setAmount(normalizeAmount(resolveAmount(command, component)));
        command.setConvertedAmount(command.getAmount());
        command.setInclude(Objects.requireNonNullElse(command.getInclude(), Boolean.TRUE));
        if (component == FinanceOrderComponentEnum.WRITE_OFF && command.getAccountId() != null) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "差额结清不能选择账户");
        }
        if (component != FinanceOrderComponentEnum.WRITE_OFF && command.getAccountId() == null) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "现金流水必须选择账户");
        }
        if (command.getToAccountId() != null) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "单据流水不支持转入账户");
        }
        if (CollectionUtils.isNotEmpty(command.getExtras())) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "单据流水暂不支持附加费用或优惠");
        }
        extraCategoryValidator.validate(command);
        validateRelations(command);
        return command;
    }

    public FortuneBillEntity loadBill(FortuneFinanceOrderEntity order, Long billId) {
        FortuneBillEntity bill = fortuneBillRepo.getById(billId);
        if (bill == null || Boolean.TRUE.equals(bill.getDeleted())) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, billId, "流水");
        }
        if (!Objects.equals(bill.getBookId(), order.getBookId())
                || !Objects.equals(bill.getOrderId(), order.getOrderId())) {
            throw new ApiException(ErrorCode.Business.ORDER_BOOK_NOT_MATCH);
        }
        if (!FinanceOrderLedgerVersionEnum.isCurrentValue(bill.getOrderLedgerVersion())) {
            throw new ApiException(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE);
        }
        return bill;
    }

    private boolean orderTypeValid(Integer type) {
        return FinanceOrderTypeEnum.getByValue(type) != null;
    }

    public FortuneAccountEntity validateTargetAccount(FortuneBookEntity book,
                                                       FortuneFinanceOrderEntity order,
                                                       Long accountId,
                                                       BigDecimal directionAmount,
                                                       boolean requireUsable) {
        FortuneAccountEntity account = fortuneAccountRepo.getById(accountId);
        if (account == null || Boolean.TRUE.equals(account.getDeleted())) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, accountId, "账户");
        }
        if (!Objects.equals(account.getGroupId(), book.getGroupId())) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "账户不属于当前分组");
        }
        String accountCurrency = StringUtils.trimToNull(account.getCurrencyCode());
        String orderCurrency = StringUtils.trimToNull(order.getCurrencyCode());
        if (accountCurrency == null || !StringUtils.equalsIgnoreCase(accountCurrency, orderCurrency)) {
            throw new ApiException(ErrorCode.Business.ORDER_CURRENCY_MISMATCH);
        }
        if (requireUsable) {
            if (!Boolean.TRUE.equals(account.getEnable()) || Boolean.TRUE.equals(account.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.BILL_ACCOUNT_DISABLE, account.getAccountName());
            }
            if (directionAmount.compareTo(BigDecimal.ZERO) > 0 && !Boolean.TRUE.equals(account.getCanIncome())) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_CANNOT_INCOME, account.getAccountName());
            }
            if (directionAmount.compareTo(BigDecimal.ZERO) < 0 && !Boolean.TRUE.equals(account.getCanExpense())) {
                throw new ApiException(ErrorCode.Business.ACCOUNT_CANNOT_EXPENSE, account.getAccountName());
            }
        }
        return account;
    }

    private BigDecimal resolveAmount(FinanceOrderEntryCommand command, FinanceOrderComponentEnum component) {
        List<CategoryAmountDTO> categories = command.getCategoryAmountPair();
        if (CollectionUtils.isNotEmpty(categories)) {
            for (CategoryAmountDTO item : categories) {
                if (item == null || !FinanceOrderAmountRule.isValid(item.getAmount())) {
                    throw new ApiException(ErrorCode.Business.ORDER_AMOUNT_INVALID,
                            FinanceOrderAmountRule.text(item == null ? null : item.getAmount()));
                }
            }
        }
        if (component == FinanceOrderComponentEnum.PRINCIPAL
                && BillTypeEnum.isLoanValue(command.getBillType())) {
            if (CollectionUtils.isNotEmpty(categories)) {
                BigDecimal categorySum = categories.stream()
                        .map(CategoryAmountDTO::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                if (command.getAmount() == null || categorySum.compareTo(command.getAmount()) != 0) {
                    throw new ApiException(ErrorCode.Business.ORDER_AMOUNT_INVALID,
                            FinanceOrderAmountRule.text(categorySum));
                }
            }
            return command.getAmount();
        }
        if (CollectionUtils.isEmpty(categories)) {
            throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "分类金额不能为空");
        }
        return categories.stream()
                .map(CategoryAmountDTO::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal normalizeAmount(BigDecimal amount) {
        if (!FinanceOrderAmountRule.isValid(amount)) {
            throw new ApiException(ErrorCode.Business.ORDER_AMOUNT_INVALID, FinanceOrderAmountRule.text(amount));
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private void validateRelations(FinanceOrderEntryCommand command) {
        if (Objects.nonNull(command.getPayeeId())) {
            FortunePayeeEntity payee = fortunePayeeRepo.getById(command.getPayeeId());
            if (payee == null || !Objects.equals(payee.getBookId(), command.getBookId())
                    || !Boolean.TRUE.equals(payee.getEnable())
                    || Boolean.TRUE.equals(payee.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "交易对象不存在或不可用");
            }
        }
        List<CategoryAmountDTO> categories = command.getCategoryAmountPair();
        if (CollectionUtils.isNotEmpty(categories)) {
            if (categories.stream().anyMatch(item -> item == null || item.getCategoryId() == null)) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "分类不存在或不可用");
            }
            List<Long> distinctCategoryIds = categories.stream()
                    .map(CategoryAmountDTO::getCategoryId)
                    .distinct()
                    .toList();
            var categoryList = fortuneCategoryRepo.listByIds(distinctCategoryIds);
            if (categoryList.size() != distinctCategoryIds.size() || categoryList.stream().anyMatch(category ->
                    !Objects.equals(category.getBookId(), command.getBookId())
                            || !Boolean.TRUE.equals(category.getEnable())
                            || Boolean.TRUE.equals(category.getRecycleBin()))) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "分类不存在或不可用");
            }
            BillTypeEnum billTypeEnum = BillTypeEnum.getByValue(command.getBillType());
            var expectedCategoryType = billTypeEnum == null ? null : billTypeEnum.getCategoryType();
            if (expectedCategoryType != null && categoryList.stream()
                    .anyMatch(category -> !Objects.equals(category.getCategoryType(), expectedCategoryType.getValue()))) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "流水分类收支类型与单据流水类型不匹配");
            }
        }
        if (CollectionUtils.isNotEmpty(command.getTagIdList())) {
            if (command.getTagIdList().stream().anyMatch(Objects::isNull)) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "标签不存在或不可用");
            }
            List<Long> distinctTagIds = command.getTagIdList().stream()
                    .distinct()
                    .toList();
            var tagList = fortuneTagRepo.listByIds(distinctTagIds);
            if (tagList.size() != distinctTagIds.size() || tagList.stream().anyMatch(tag ->
                    !Objects.equals(tag.getBookId(), command.getBookId())
                            || !Boolean.TRUE.equals(tag.getEnable())
                            || Boolean.TRUE.equals(tag.getRecycleBin()))) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "标签不存在或不可用");
            }
            command.setTagIdList(distinctTagIds);
        }
        if (CollectionUtils.isNotEmpty(command.getMemberIdList())) {
            if (command.getMemberIdList().stream().anyMatch(Objects::isNull)) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "成员不存在或不可用");
            }
            List<Long> distinctMemberIds = command.getMemberIdList().stream()
                    .distinct()
                    .toList();
            var memberList = fortuneMemberRepo.listByIds(distinctMemberIds);
            if (memberList.size() != distinctMemberIds.size() || memberList.stream().anyMatch(member ->
                    !Objects.equals(member.getBookId(), command.getBookId())
                            || !Boolean.TRUE.equals(member.getEnable())
                            || Boolean.TRUE.equals(member.getRecycleBin()))) {
                throw new ApiException(ErrorCode.Business.ORDER_REFERENCE_INVALID, "成员不存在或不可用");
            }
            command.setMemberIdList(distinctMemberIds);
        }
    }
}
