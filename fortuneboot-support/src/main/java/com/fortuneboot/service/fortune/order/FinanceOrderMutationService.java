package com.fortuneboot.service.fortune.order;

import com.fortuneboot.common.enums.fortune.FinanceOrderAuditActionEnum;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderMetadataCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderReconciliationConfirmCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderTransitionCommand;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderManualConfirmMutator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 单据写事务编排服务。
 * <p>只负责请求占位、分组锁、事务边界和写入器编排；具体业务规则由AccessGuard与各Mutator承担。
 *
 * @author work.chi.zhang@gmail.com
 * @date 2026/10/9
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FinanceOrderMutationService {

    private final FinanceOrderAccessGuard accessGuard;
    private final FinanceOrderScopeLock scopeLock;
    private final FinanceOrderMutationAuditRecorder auditRecorder;
    private final FinanceOrderMetadataMutator metadataMutator;
    private final FinanceOrderTransitionMutator transitionMutator;
    private final FinanceOrderManualConfirmMutator manualConfirmMutator;
    private final FinanceOrderEntryMutator entryMutator;

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeCreate(FinanceOrderCreateCommand command, String requestHash) {
        auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                FinanceOrderAuditActionEnum.CREATE.name(), requestHash);
        lockBookGroup(command.getBookId());
        FinanceOrderMutationVo result = metadataMutator.create(command, requestHash);
        log.info("[单据变更] 创建单据完成, bookId={}, orderId={}, type={}, version={}, requestId={}",
                command.getBookId(), result.getOrderId(), command.getType(), result.getVersion(), command.getRequestId());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeModify(FinanceOrderMetadataCommand command, String requestHash) {
        auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                FinanceOrderAuditActionEnum.MODIFY.name(), requestHash);
        lockBookGroup(command.getBookId());
        return metadataMutator.modify(command, requestHash);
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeTransition(FinanceOrderTransitionCommand command, String requestHash) {
        auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                command.getAction().name(), requestHash);
        lockBookGroup(command.getBookId());
        FortuneFinanceOrderEntity order = accessGuard.loadOrder(command.getBookId(), command.getOrderId());
        Integer beforeStatus = order.getStatus();
        FinanceOrderMutationVo result = transitionMutator.transition(command, order, requestHash);
        log.info("[单据变更] 单据状态流转完成, bookId={}, orderId={}, action={}, beforeStatus={}, replayed={}, newVersion={}",
                command.getBookId(), command.getOrderId(), command.getAction(), beforeStatus,
                result.getReplayed(), result.getVersion());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeConfirmReconciliation(FinanceOrderReconciliationConfirmCommand command,
                                                               String requestHash) {
        auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                FinanceOrderAuditActionEnum.RECONCILE_CONFIRM.name(), requestHash);
        lockBookGroup(command.getBookId());
        FortuneFinanceOrderEntity order = accessGuard.loadOrder(command.getBookId(), command.getOrderId());
        return manualConfirmMutator.confirm(command, order, requestHash);
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeLegacyUsing(Long bookId, Long orderId, String requestId,
                                                     String requestHash) {
        auditRecorder.insertRequestPlaceholder(bookId, requestId,
                FinanceOrderAuditActionEnum.USING.name(), requestHash);
        lockBookGroup(bookId);
        FortuneFinanceOrderEntity order = accessGuard.loadOrder(bookId, orderId);
        return transitionMutator.legacyUsing(bookId, orderId, requestId, requestHash, order);
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeEntry(FinanceOrderEntryMutation command, String requestHash) {
        auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                command.getOperation().name(), requestHash);
        lockBookGroup(command.getBookId());
        FortuneBookEntity book = accessGuard.loadBook(command.getBookId());
        FinanceOrderMutationVo result = entryMutator.mutate(book, command, requestHash);
        log.info("[单据变更] 单据分录操作完成, bookId={}, orderId={}, operation={}, billId={}, replayed={}, newVersion={}",
                command.getBookId(), command.getOrderId(), command.getOperation(),
                result.getBillId(), result.getReplayed(), result.getVersion());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public FinanceOrderMutationVo executeInclude(Long bookId, Long billId, boolean include,
                                                 String requestId, String requestHash) {
        auditRecorder.insertRequestPlaceholder(bookId, requestId,
                include ? FinanceOrderAuditActionEnum.INCLUDE.name()
                        : FinanceOrderAuditActionEnum.EXCLUDE.name(),
                requestHash);
        FortuneBillEntity billBeforeLock = entryMutator.loadOrderBoundBill(billId);
        lockBookGroup(bookId);
        FortuneBookEntity book = accessGuard.loadBook(bookId);
        return entryMutator.include(book, billBeforeLock, include, requestId, requestHash);
    }

    private void lockBookGroup(Long bookId) {
        FortuneBookEntity bookBeforeLock = accessGuard.loadBook(bookId);
        scopeLock.lockGroup(bookBeforeLock.getGroupId());
        scopeLock.ensureGroupEnabled(bookBeforeLock.getGroupId());
        FortuneBookEntity latestBook = accessGuard.loadBook(bookId);
        accessGuard.checkBookUsable(latestBook);
    }
}
