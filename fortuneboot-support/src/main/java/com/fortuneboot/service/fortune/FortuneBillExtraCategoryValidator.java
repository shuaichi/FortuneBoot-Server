package com.fortuneboot.service.fortune;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Objects;

/**
 * 账单结构、附加费用语义与净额不变量校验器。
 *
 * @author fortuneboot
 */
@Component
public class FortuneBillExtraCategoryValidator {

    private static final int EXTRA_TYPE_FEE = 1;
    private static final int EXTRA_TYPE_DISCOUNT = 2;
    private static final int ACCOUNT_SIDE_FROM = 1;
    private static final int ACCOUNT_SIDE_TO = 2;

    /**
     * 校验非转账账单附加费用的必填分类（保持既有单元测试签名与行为不变）。
     */
    public void validate(FortuneBillAddCommand command) {
        if (command == null || isTransfer(command) || isEmpty(command.getExtras())) {
            return;
        }
        boolean hasMissingCategory = command.getExtras().stream()
                .anyMatch(extra -> extra == null || extra.getCategoryId() == null);
        if (hasMissingCategory) {
            throw new ApiException(ErrorCode.Business.BILL_EXTRA_CATEGORY_REQUIRED);
        }
    }

    /**
     * 校验普通账单与周期账单请求的结构完整性及附加费用类型/方向语义：
     * 1. 转账账单必须同时指定不同的转出/转入账户与非零金额，且不得携带收支分类明细；
     * 2. 非转账账单禁止携带 toAccountId；支出/收入/盈利/关联退款账单必须包含合法的分类金额明细；
     * 3. 关联退款账单（REFUND）每条分类金额必须 &gt; 0；
     * 4. 仅支出(EXPENSE)与转账(TRANSFER)允许携带附加费用(extras)。
     */
    public void validateCommandSemantics(FortuneBillAddCommand command) {
        if (command == null) {
            return;
        }
        Integer billType = command.getBillType();
        if (isTransfer(command)) {
            if (command.getAccountId() == null
                    || command.getToAccountId() == null
                    || Objects.equals(command.getAccountId(), command.getToAccountId())
                    || command.getAmount() == null
                    || command.getAmount().compareTo(BigDecimal.ZERO) == 0
                    || CollectionUtils.isNotEmpty(command.getCategoryAmountPair())) {
                throw new ApiException(ErrorCode.Business.BILL_TRANSFER_PARAMETER_ERROR);
            }
        } else {
            if (command.getToAccountId() != null) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "非转账账单不允许设置转入账户");
            }
            if (Objects.equals(billType, BillTypeEnum.ADJUST.getValue())) {
                if (CollectionUtils.isNotEmpty(command.getCategoryAmountPair())) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "余额调整账单不支持设置收支分类明细");
                }
            } else if (Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())
                    || Objects.equals(billType, BillTypeEnum.INCOME.getValue())
                    || Objects.equals(billType, BillTypeEnum.PROFIT.getValue())
                    || Objects.equals(billType, BillTypeEnum.REFUND.getValue())) {
                if (CollectionUtils.isEmpty(command.getCategoryAmountPair())) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "非转账账单必须至少包含一个分类金额明细");
                }
                boolean isRefund = Objects.equals(billType, BillTypeEnum.REFUND.getValue());
                for (CategoryAmountDTO pair : command.getCategoryAmountPair()) {
                    if (pair == null || pair.getCategoryId() == null || pair.getAmount() == null) {
                        throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "分类金额明细不能为空");
                    }
                    if (isRefund && pair.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                        throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "关联退款金额必须大于0");
                    }
                }
            }
        }

        if (isEmpty(command.getExtras())) {
            return;
        }

        boolean supportsExtras = Objects.equals(billType, BillTypeEnum.EXPENSE.getValue())
                || Objects.equals(billType, BillTypeEnum.TRANSFER.getValue());
        if (!supportsExtras) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "仅支出与转账账单支持附加费用或优惠");
        }

        for (FortuneBillExtraAddCommand extra : command.getExtras()) {
            if (extra == null) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "附加费用明细不能为空");
            }
            Integer extraType = extra.getExtraType();
            if (!Objects.equals(extraType, EXTRA_TYPE_FEE) && !Objects.equals(extraType, EXTRA_TYPE_DISCOUNT)) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "附加费用类型非法，仅支持手续费(1)或优惠(2)");
            }
            if (extra.getAmount() == null || extra.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "附加费用金额必须大于0");
            }
            Integer accountSide = extra.getAccountSide();
            if (isTransfer(command)) {
                if (!Objects.equals(accountSide, ACCOUNT_SIDE_FROM) && !Objects.equals(accountSide, ACCOUNT_SIDE_TO)) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "转账账单附加费用必须指定转出侧(1)或转入侧(2)");
                }
            } else {
                if (accountSide == null) {
                    extra.setAccountSide(ACCOUNT_SIDE_FROM);
                } else if (!Objects.equals(accountSide, ACCOUNT_SIDE_FROM)) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "支出账单附加费用账户侧仅支持主账户(1)");
                }
            }
        }
    }

    public void validateNetAmount(FortuneBillAddCommand command, BigDecimal billAmount, BigDecimal convertedAmount) {
        if (command == null || isEmpty(command.getExtras())) {
            return;
        }
        BigDecimal safeAmount = Objects.requireNonNullElse(billAmount, BigDecimal.ZERO);
        if (Objects.equals(command.getBillType(), BillTypeEnum.EXPENSE.getValue())) {
            BigDecimal fee = sumExtras(command, EXTRA_TYPE_FEE, null);
            BigDecimal discount = sumExtras(command, EXTRA_TYPE_DISCOUNT, null);
            BigDecimal netExpense = safeAmount.add(fee).subtract(discount);
            if (safeAmount.compareTo(BigDecimal.ZERO) > 0 && netExpense.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "优惠金额不能大于或等于账单金额与手续费合计");
            }
            if (safeAmount.compareTo(BigDecimal.ZERO) < 0 && netExpense.compareTo(BigDecimal.ZERO) >= 0) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "退款账单附加费用调整后净额必须仍小于0");
            }
            if (safeAmount.compareTo(BigDecimal.ZERO) == 0 && discount.compareTo(fee) > 0) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                        "零金额支出账单的优惠金额不能大于手续费");
            }
        } else if (Objects.equals(command.getBillType(), BillTypeEnum.TRANSFER.getValue())) {
            BigDecimal fromFee = sumExtras(command, EXTRA_TYPE_FEE, ACCOUNT_SIDE_FROM);
            BigDecimal fromDiscount = sumExtras(command, EXTRA_TYPE_DISCOUNT, ACCOUNT_SIDE_FROM);
            BigDecimal fromNet = safeAmount.add(fromFee).subtract(fromDiscount);

            BigDecimal effectiveConverted = Objects.requireNonNullElse(convertedAmount, safeAmount);
            BigDecimal toFee = sumExtras(command, EXTRA_TYPE_FEE, ACCOUNT_SIDE_TO);
            BigDecimal toDiscount = sumExtras(command, EXTRA_TYPE_DISCOUNT, ACCOUNT_SIDE_TO);
            BigDecimal toNet = effectiveConverted.subtract(toFee).add(toDiscount);

            if (safeAmount.compareTo(BigDecimal.ZERO) > 0) {
                if (fromNet.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "转出账户侧优惠金额不能大于或等于转账金额与手续费合计");
                }
                if (toNet.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "转入账户侧手续费不能大于或等于转入金额与优惠合计");
                }
            } else if (safeAmount.compareTo(BigDecimal.ZERO) < 0) {
                if (fromNet.compareTo(BigDecimal.ZERO) >= 0) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "冲正转账转出侧附加费用调整后净额必须仍小于0");
                }
                if (toNet.compareTo(BigDecimal.ZERO) >= 0) {
                    throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID,
                            "冲正转账转入侧附加费用调整后净额必须仍小于0");
                }
            }
        }
    }

    private BigDecimal sumExtras(FortuneBillAddCommand command, Integer extraType, Integer accountSide) {
        return command.getExtras().stream()
                .filter(Objects::nonNull)
                .filter(extra -> Objects.equals(extra.getExtraType(), extraType))
                .filter(extra -> Objects.isNull(accountSide) || Objects.equals(extra.getAccountSide(), accountSide))
                .map(FortuneBillExtraAddCommand::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean isTransfer(FortuneBillAddCommand command) {
        return BillTypeEnum.TRANSFER.getValue().equals(command.getBillType());
    }

    private boolean isEmpty(Collection<FortuneBillExtraAddCommand> extras) {
        return extras == null || extras.isEmpty();
    }
}
