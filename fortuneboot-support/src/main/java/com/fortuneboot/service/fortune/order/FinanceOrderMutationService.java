package com.fortuneboot.service.fortune.order;

import com.fortuneboot.common.enums.fortune.FinanceOrderAuditActionEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

/**
 * 单据写事务编排服务。
 * <p>只负责请求占位、分组锁、事务边界和写入器编排；具体业务规则由AccessGuard与各Mutator承担。
 * <p>【工程陷阱说明 / 防误报】：
 * MySQL InnoDB 默认隔离级别为 REPEATABLE READ，事务内的第一条普通一致读（SELECT）会冻结整个事务的 MVCC ReadView。
 * 若在 @Transactional 内先执行 loadBook/loadBill 等普通 SELECT，再调用 UPDATE fortune_group 加锁，
 * 加锁后事务内所有普通 SELECT（如读取并发新提交分录、重算每日快照）仍会读到加锁前的陈旧快照！
 * 同时不能盲目强设 Isolation.READ_COMMITTED（SQLite JDBC 驱动不支持该事务隔离级别会报错）。
 * 因此此处故意采用「事务外预读 groupId + TransactionTemplate 事务内首条 SQL 立即执行 scopeLock.lockGroup(groupId)」的双库兼容范式，
 * 事务外预读并非漏加 @Transactional，切勿将其合并回声明式 @Transactional 方法内部。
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
    private final TransactionTemplate transactionTemplate;

    public FinanceOrderMutationVo executeCreate(FinanceOrderCreateCommand command, String requestHash) {
        Long preGroupId = preResolveBookGroupId(command.getBookId());
        return transactionTemplate.execute(status -> {
            lockAndValidateBook(command.getBookId(), preGroupId);
            auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                    FinanceOrderAuditActionEnum.CREATE.name(), requestHash);
            FinanceOrderMutationVo result = metadataMutator.create(command, requestHash);
            log.info("[单据变更] 创建单据完成, bookId={}, orderId={}, type={}, version={}, requestId={}",
                    command.getBookId(), result.getOrderId(), command.getType(), result.getVersion(), command.getRequestId());
            return result;
        });
    }

    public FinanceOrderMutationVo executeModify(FinanceOrderMetadataCommand command, String requestHash) {
        Long preGroupId = preResolveBookGroupId(command.getBookId());
        return transactionTemplate.execute(status -> {
            lockAndValidateBook(command.getBookId(), preGroupId);
            auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                    FinanceOrderAuditActionEnum.MODIFY.name(), requestHash);
            return metadataMutator.modify(command, requestHash);
        });
    }

    public FinanceOrderMutationVo executeTransition(FinanceOrderTransitionCommand command, String requestHash) {
        Long preGroupId = preResolveBookGroupId(command.getBookId());
        return transactionTemplate.execute(status -> {
            lockAndValidateBook(command.getBookId(), preGroupId);
            auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                    command.getAction().name(), requestHash);
            FortuneFinanceOrderEntity order = accessGuard.loadOrder(command.getBookId(), command.getOrderId());
            Integer beforeStatus = order.getStatus();
            FinanceOrderMutationVo result = transitionMutator.transition(command, order, requestHash);
            log.info("[单据变更] 单据状态流转完成, bookId={}, orderId={}, action={}, beforeStatus={}, replayed={}, newVersion={}",
                    command.getBookId(), command.getOrderId(), command.getAction(), beforeStatus,
                    result.getReplayed(), result.getVersion());
            return result;
        });
    }

    public FinanceOrderMutationVo executeConfirmReconciliation(FinanceOrderReconciliationConfirmCommand command,
                                                               String requestHash) {
        Long preGroupId = preResolveBookGroupId(command.getBookId());
        return transactionTemplate.execute(status -> {
            lockAndValidateBook(command.getBookId(), preGroupId);
            auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                    FinanceOrderAuditActionEnum.RECONCILE_CONFIRM.name(), requestHash);
            FortuneFinanceOrderEntity order = accessGuard.loadOrder(command.getBookId(), command.getOrderId());
            return manualConfirmMutator.confirm(command, order, requestHash);
        });
    }

    public FinanceOrderMutationVo executeLegacyUsing(Long bookId, Long orderId, String requestId,
                                                     String requestHash) {
        Long preGroupId = preResolveBookGroupId(bookId);
        return transactionTemplate.execute(status -> {
            lockAndValidateBook(bookId, preGroupId);
            auditRecorder.insertRequestPlaceholder(bookId, requestId,
                    FinanceOrderAuditActionEnum.USING.name(), requestHash);
            FortuneFinanceOrderEntity order = accessGuard.loadOrder(bookId, orderId);
            return transitionMutator.legacyUsing(bookId, orderId, requestId, requestHash, order);
        });
    }

    public FinanceOrderMutationVo executeEntry(FinanceOrderEntryMutation command, String requestHash) {
        Long preGroupId = preResolveBookGroupId(command.getBookId());
        return transactionTemplate.execute(status -> {
            FortuneBookEntity book = lockAndValidateBook(command.getBookId(), preGroupId);
            auditRecorder.insertRequestPlaceholder(command.getBookId(), command.getRequestId(),
                    command.getOperation().name(), requestHash);
            FinanceOrderMutationVo result = entryMutator.mutate(book, command, requestHash);
            log.info("[单据变更] 单据分录操作完成, bookId={}, orderId={}, operation={}, billId={}, replayed={}, newVersion={}",
                    command.getBookId(), command.getOrderId(), command.getOperation(),
                    result.getBillId(), result.getReplayed(), result.getVersion());
            return result;
        });
    }

    public FinanceOrderMutationVo executeInclude(Long bookId, Long billId, boolean include,
                                                 String requestId, String requestHash) {
        Long preGroupId = preResolveBookGroupId(bookId);
        return transactionTemplate.execute(status -> {
            FortuneBookEntity book = lockAndValidateBook(bookId, preGroupId);
            auditRecorder.insertRequestPlaceholder(bookId, requestId,
                    include ? FinanceOrderAuditActionEnum.INCLUDE.name()
                            : FinanceOrderAuditActionEnum.EXCLUDE.name(),
                    requestHash);
            FortuneBillEntity billAfterLock = entryMutator.loadOrderBoundBill(billId);
            return entryMutator.include(book, billAfterLock, include, requestId, requestHash);
        });
    }

    private Long preResolveBookGroupId(Long bookId) {
        return accessGuard.loadBook(bookId).getGroupId();
    }

    private FortuneBookEntity lockAndValidateBook(Long bookId, Long expectedGroupId) {
        // 写事务内第一条 SQL：先通过 UPDATE 行锁串行化分组，再开启后续一致读 ReadView
        scopeLock.lockGroup(expectedGroupId);
        scopeLock.ensureGroupEnabled(expectedGroupId);
        FortuneBookEntity latestBook = accessGuard.loadBook(bookId);
        if (!Objects.equals(latestBook.getGroupId(), expectedGroupId)) {
            throw new ApiException(ErrorCode.Business.ORDER_BOOK_NOT_MATCH);
        }
        accessGuard.checkBookUsable(latestBook);
        return latestBook;
    }
}
