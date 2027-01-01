package com.fortuneboot.factory.fortune.model;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.apache.commons.collections4.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2025/1/12 22:43
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneBillModel extends FortuneBillEntity {

    private final FortuneBillRepo fortuneBillRepo;

    public FortuneBillModel(FortuneBillRepo repository) {
        this.fortuneBillRepo = repository;
    }

    public FortuneBillModel(FortuneBillEntity entity, FortuneBillRepo repository) {
        if (Objects.nonNull(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
        this.fortuneBillRepo = repository;
    }

    public void loadAddCommand(FortuneBillAddCommand addCommand) {
        if (Objects.nonNull(addCommand)) {
            // 排除 amount 和 convertedAmount：由后端策略统一计算，不信任前端传入的值
            BeanUtil.copyProperties(addCommand, this, "billId", "amount", "convertedAmount");
            if (Objects.isNull(this.getConfirm())) {
                this.setConfirm(Boolean.FALSE);
            }
            if (Objects.isNull(this.getInclude())) {
                this.setInclude(Boolean.TRUE);
            }
            if (Objects.isNull(this.getRefundedAmount())) {
                this.setRefundedAmount(BigDecimal.ZERO);
            }
        }
    }

    public void loadModifyCommand(FortuneBillModifyCommand modifyCommand) {
        if (Objects.isNull(modifyCommand)) {
            return;
        }
        LocalDateTime originalTradeTime = this.getTradeTime();
        Long originalDepositId = this.getDepositId();
        String originalDepositBillRole = this.getDepositBillRole();
        Long originalRefundOfBillId = this.getRefundOfBillId();
        BigDecimal originalRefundedAmount = this.getRefundedAmount();
        this.loadAddCommand(modifyCommand);
        // 【工程约束 / 防误报】M0-S4 编辑流水空 tradeTime 严格保原值，且严禁外部修改覆盖存单派生身份或关联退款归属
        this.setDepositId(originalDepositId);
        this.setDepositBillRole(originalDepositBillRole);
        this.setRefundOfBillId(originalRefundOfBillId);
        this.setRefundedAmount(Objects.requireNonNullElse(originalRefundedAmount, BigDecimal.ZERO));
        if (Objects.isNull(modifyCommand.getTradeTime())) {
            this.setTradeTime(originalTradeTime);
        }
    }

    public void checkBookId(Long bookId) {
        if (!Objects.equals(bookId, this.getBookId())) {
            throw new ApiException(ErrorCode.Business.BILL_NOT_MATCH_BOOK);
        }
    }

    public void checkNotInRecycleBin() {
        if (Boolean.TRUE.equals(this.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "回收站中的账单不允许直接修改或变更状态");
        }
    }

    public void checkPayeeExist(FortunePayeeModel fortunePayeeModel) {
        if (Objects.isNull(fortunePayeeModel)) {
            throw new ApiException(ErrorCode.Business.BILL_PAYEE_NOT_EXIST);
        }
    }

    public void checkPayeeEnable(FortunePayeeModel payee) {
        if (Boolean.FALSE.equals(payee.getEnable()) || Boolean.TRUE.equals(payee.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.BILL_PAYEE_DISABLE, payee.getPayeeName());
        }
    }

    public void checkTagListEnable(List<FortuneTagModel> fortuneTagModels) {
        List<String> disables = fortuneTagModels.stream()
                .filter(model -> Boolean.FALSE.equals(model.getEnable()) || Boolean.TRUE.equals(model.getRecycleBin()))
                .map(FortuneTagModel::getTagName)
                .toList();
        if (CollectionUtils.isNotEmpty(disables)) {
            throw new ApiException(ErrorCode.Business.BILL_TAG_DISABLE, disables.toString());
        }
    }

    public void checkCategoryListEnable(List<FortuneCategoryModel> fortuneCategoryModels) {
        List<String> disables = fortuneCategoryModels.stream()
                .filter(model -> Boolean.FALSE.equals(model.getEnable()) || Boolean.TRUE.equals(model.getRecycleBin()))
                .map(FortuneCategoryModel::getCategoryName)
                .toList();
        if (CollectionUtils.isNotEmpty(disables)) {
            throw new ApiException(ErrorCode.Business.BILL_CATEGORY_DISABLE, disables.toString());
        }
    }

    public void checkAccountEnable(FortuneAccountModel account) {
        if (Boolean.FALSE.equals(account.getEnable()) || Boolean.TRUE.equals(account.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.BILL_ACCOUNT_DISABLE, account.getAccountName());
        }
    }

    public void checkBillTypeConfirmAndInclude() {
        if (Objects.equals(this.getBillType(), BillTypeEnum.ADJUST.getValue())) {
            throw new ApiException(ErrorCode.Business.BILL_TYPE_CAN_NOT_ADJUST);
        }
    }

    public void checkOrderId() {
        if (Objects.isNull(this.getOrderId())) {
            throw new ApiException(ErrorCode.Business.BILL_ORDER_ID_CAN_NOT_NULL);
        }
    }

    public void checkMemberListEnable(List<FortuneMemberModel> memberModels) {
        List<String> disables = memberModels.stream()
                .filter(model -> Boolean.FALSE.equals(model.getEnable()) || Boolean.TRUE.equals(model.getRecycleBin()))
                .map(FortuneMemberModel::getMemberName)
                .toList();
        if (CollectionUtils.isNotEmpty(disables)) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "包含已停用或已在回收站的成员：" + disables);
        }
    }
}
