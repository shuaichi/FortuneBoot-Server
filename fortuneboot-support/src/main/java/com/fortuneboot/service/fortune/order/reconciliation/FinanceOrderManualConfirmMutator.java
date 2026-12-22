package com.fortuneboot.service.fortune.order.reconciliation;

import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.enums.fortune.FinanceOrderAuditActionEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationIssueEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderReconciliationConfirmCommand;
import com.fortuneboot.domain.dto.fortune.order.FinanceOrderLedgerSnapshot;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.rule.fortune.order.FinanceOrderFieldRule;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderAccessGuard;
import com.fortuneboot.service.fortune.order.FinanceOrderMutationAuditRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.Objects;

/**
 * 历史单据人工确认写入器。
 * <p>用户确认的是报告中的金额语义；本组件只更新核对元数据与可选账本快照，绝不回放现金。
 *
 * @author work.chi.zhang@gmail.com
 * @date 2026/10/15
 */
@Component
@RequiredArgsConstructor
public class FinanceOrderManualConfirmMutator {

    private final FinanceOrderReconciliationScanner scanner;
    private final FortuneFinanceOrderRepo orderRepo;
    private final FortuneBillRepo billRepo;
    private final FinanceOrderAccessGuard accessGuard;
    private static final Set<String> CONFIRM_BLOCKING_ISSUES = Set.of(
            FinanceOrderReconciliationIssueEnum.UNKNOWN_ORDER_TYPE.name(),
            FinanceOrderReconciliationIssueEnum.UNKNOWN_STATUS.name(),
            FinanceOrderReconciliationIssueEnum.CROSS_BOOK.name(),
            FinanceOrderReconciliationIssueEnum.UNKNOWN_LEDGER_VERSION.name(),
            FinanceOrderReconciliationIssueEnum.UNKNOWN_COMPONENT.name(),
            FinanceOrderReconciliationIssueEnum.UNKNOWN_BILL_TYPE.name(),
            FinanceOrderReconciliationIssueEnum.CURRENCY_MISMATCH.name(),
            FinanceOrderReconciliationIssueEnum.CALCULATION_INVALID.name()
    );

    private final FinanceOrderMutationAuditRecorder auditRecorder;

    public FinanceOrderMutationVo confirm(FinanceOrderReconciliationConfirmCommand command,
                                          FortuneFinanceOrderEntity order, String requestHash) {
        if (!FinanceOrderReconciliationStatusEnum.isReviewRequiredValue(order.getReconciliationStatus())) {
            return confirmNoOp(command, order, requestHash);
        }

        FinanceOrderReconciliationOrderScan orderScan = currentOrderScan(order);
        if (orderScan != null && orderScan.getIssueCodes() != null
                && orderScan.getIssueCodes().stream().anyMatch(CONFIRM_BLOCKING_ISSUES::contains)) {
            throw new ApiException(ErrorCode.Business.ORDER_RECONCILIATION_REQUIRED);
        }
        FinanceOrderLedgerSnapshot snapshot = orderScan == null ? null : orderScan.getSnapshot();
        if (snapshot == null && order.getOutAmount() == null && order.getInAmount() == null) {
            throw new ApiException(ErrorCode.Business.ORDER_RECONCILIATION_REQUIRED);
        }

        long expectedVersion = Objects.requireNonNullElse(command.getExpectedVersion(), order.getVersion());
        Map<String, Object> before = auditRecorder.reconciliationAuditSnapshot(order);
        if (orderRepo.compareAndIncrementVersion(order.getOrderId(), order.getBookId(), expectedVersion) != 1) {
            throw new ApiException(ErrorCode.Business.ORDER_VERSION_CONFLICT);
        }
        order.setVersion(expectedVersion + 1);
        normalizeDisplayFields(order);
        applySnapshot(order, snapshot);
        upgradeLegacyClaimBills(order, orderScan);

        order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.READY.getValue());
        order.setReconciliationNote(null);
        orderRepo.updateById(order);
        orderRepo.update(null, new LambdaUpdateWrapper<FortuneFinanceOrderEntity>()
                .eq(FortuneFinanceOrderEntity::getOrderId, order.getOrderId())
                .set(FortuneFinanceOrderEntity::getReconciliationNote, null));

        FinanceOrderMutationVo result = new FinanceOrderMutationVo(order.getOrderId(), null,
                order.getVersion(), false);
        auditRecorder.saveStateAudit(order.getBookId(), order.getOrderId(), null, command.getRequestId(),
                FinanceOrderAuditActionEnum.RECONCILE_CONFIRM.name(), before,
                auditRecorder.reconciliationAuditSnapshot(order));
        auditRecorder.saveRequestReceipt(order.getBookId(), command.getRequestId(), requestHash, result);
        return result;
    }

    private FinanceOrderReconciliationOrderScan currentOrderScan(FortuneFinanceOrderEntity order) {
        return scanner.scanSingleOrder(order.getBookId(), order.getOrderId());
    }

    private void upgradeLegacyClaimBills(FortuneFinanceOrderEntity order, FinanceOrderReconciliationOrderScan orderScan) {
        if (orderScan == null || orderScan.getSnapshot() == null
                || !Objects.equals(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue(), order.getType())) {
            return;
        }
        for (FortuneBillEntity bill : orderScan.getBills()) {
            if (FinanceOrderLedgerVersionEnum.isLegacyValue(bill.getOrderLedgerVersion())
                    && BillTypeEnum.isClaimValue(bill.getBillType())) {
                billRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                        .eq(FortuneBillEntity::getBillId, bill.getBillId())
                        .eq(FortuneBillEntity::getOrderId, order.getOrderId())
                        .eq(FortuneBillEntity::getOrderLedgerVersion, FinanceOrderLedgerVersionEnum.LEGACY.getValue())
                        .set(FortuneBillEntity::getOrderComponent, FinanceOrderComponentEnum.PRINCIPAL.getValue())
                        .set(FortuneBillEntity::getOrderLedgerVersion, FinanceOrderLedgerVersionEnum.CURRENT.getValue()));
            }
        }
    }

    private void normalizeDisplayFields(FortuneFinanceOrderEntity order) {
        if (order.getCurrencyCode() == null) {
            FortuneBookEntity book = accessGuard.loadBook(order.getBookId());
            order.setCurrencyCode(book.getDefaultCurrency());
        }
        if (order.getCounterpartyName() == null || order.getCounterpartyName().isBlank()) {
            order.setCounterpartyName(FinanceOrderFieldRule.DEFAULT_COUNTERPARTY_NAME);
        }
    }

    private void applySnapshot(FortuneFinanceOrderEntity order, FinanceOrderLedgerSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        order.setOutAmount(snapshot.outAmount());
        order.setInAmount(snapshot.inAmount());
        order.setAdjustedAmount(snapshot.adjustedAmount());
    }

    private FinanceOrderMutationVo confirmNoOp(FinanceOrderReconciliationConfirmCommand command,
                                               FortuneFinanceOrderEntity order, String requestHash) {
        FinanceOrderMutationVo result = new FinanceOrderMutationVo(order.getOrderId(), null,
                order.getVersion(), false);
        auditRecorder.saveRequestReceipt(order.getBookId(), command.getRequestId(), requestHash, result);
        return result;
    }
}
