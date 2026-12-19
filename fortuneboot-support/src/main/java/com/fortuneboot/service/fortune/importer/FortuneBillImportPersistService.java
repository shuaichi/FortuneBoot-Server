package com.fortuneboot.service.fortune.importer;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportResultVo;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 账单批量导入持久化服务
 *
 * @author zhangchi118
 */
@Service
@RequiredArgsConstructor
public class FortuneBillImportPersistService {

    private final FortuneBillImportRelationBatch relationBatch;
    private final FortuneBillImportRowPersistor rowPersistor;
    private final FinanceOrderScopeLock scopeLock;
    private final FortuneBalanceSnapshotService snapshotService;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.factory.fortune.factory.FortuneBookFactory fortuneBookFactory;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FortuneBillImportContextLoader contextLoader;

    @Transactional(rollbackFor = Exception.class)
    public FortuneBillImportResultVo persistRows(List<FortuneBillImportRow> rows, FortuneBillImportContext importContext) {
        FortuneBillImportRelationBatch.Relations relations = relationBatch.create();
        List<Long> billIds = new ArrayList<>();
        try {
            // 事务内首条 SQL 先获取分组排他行锁，防止 MySQL REPEATABLE READ 下产生旧 MVCC ReadView
            scopeLock.lockGroup(importContext.getBookModel().getGroupId());
            refreshAndVerifyLockedContext(rows, importContext);
            for (FortuneBillImportRow row : rows) {
                rowPersistor.persist(row, importContext, relations, billIds);
            }
            relationBatch.save(relations);
            // 【工程陷阱说明 / 防误报】
            // 必须在 relationBatch.save(relations) 完成（尤其是 fortune_bill_extra 手续费/优惠全部入库）之后，
            // 汇总本批次涉及的全部账户与最早交易日统一调用一次快照重算：
            // 既解决「含附加费普通账单 + OrderV2 单据分录」混合导入时的快照账实偏差，又将 N 次逐行快照重算收敛为 1 次。
            rebuildBatchSnapshotsOnce(rows);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(e, ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, e.getMessage());
        }
        return new FortuneBillImportResultVo(null, null, null, billIds, null);
    }

    private void rebuildBatchSnapshotsOnce(List<FortuneBillImportRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        LocalDate anchorDate = LocalDate.now(clock);
        LocalDate minTradeDate = anchorDate;
        Set<Long> affectedAccountIds = new TreeSet<>();
        for (FortuneBillImportRow row : rows) {
            FortuneBillAddCommand cmd = row.getCommand();
            if (cmd == null) {
                continue;
            }
            if (cmd.getAccountId() != null) {
                affectedAccountIds.add(cmd.getAccountId());
            }
            if (cmd.getToAccountId() != null) {
                affectedAccountIds.add(cmd.getToAccountId());
            }
            if (cmd.getTradeTime() != null) {
                LocalDate tradeDate = cmd.getTradeTime().toLocalDate();
                if (tradeDate.isBefore(minTradeDate)) {
                    minTradeDate = tradeDate;
                }
            }
        }
        if (!affectedAccountIds.isEmpty()) {
            snapshotService.rebuildDailySnapshots(new ArrayList<>(affectedAccountIds), anchorDate, minTradeDate);
        }
    }

    /**
     * 获锁后刷新账本与账户快照，防止解析大文件期间并发删账户、改账户币种或停用账本导致空写余额与汇率错账
     */
    private void refreshAndVerifyLockedContext(List<FortuneBillImportRow> rows, FortuneBillImportContext importContext) {
        if (fortuneBookFactory == null || contextLoader == null || importContext == null || importContext.getBookModel() == null) {
            return;
        }
        var latestBook = fortuneBookFactory.loadById(importContext.getBookModel().getBookId());
        latestBook.checkUsable();
        var oldAccountIdMap = importContext.getAccountIdMap();
        FortuneBillImportContext latestContext = contextLoader.load(latestBook);
        if (rows != null) {
            for (FortuneBillImportRow row : rows) {
                FortuneBillAddCommand cmd = row.getCommand();
                if (cmd == null) {
                    continue;
                }
                verifyLockedAccountUnchanged(cmd.getAccountId(), oldAccountIdMap, latestContext.getAccountIdMap());
                verifyLockedAccountUnchanged(cmd.getToAccountId(), oldAccountIdMap, latestContext.getAccountIdMap());
            }
        }
        importContext.setBookModel(latestBook);
        importContext.setAccountMap(latestContext.getAccountMap());
        importContext.setAccountIdMap(latestContext.getAccountIdMap());
        importContext.setOrderMap(latestContext.getOrderMap());
    }

    private void verifyLockedAccountUnchanged(
            Long accountId,
            java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneAccountEntity> beforeMap,
            java.util.Map<Long, com.fortuneboot.domain.entity.fortune.FortuneAccountEntity> afterMap) {
        if (accountId == null) {
            return;
        }
        var latest = afterMap.get(accountId);
        if (latest == null) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入目标账户已被停用或删除，请刷新重试");
        }
        var before = beforeMap == null ? null : beforeMap.get(accountId);
        if (before != null && !org.apache.commons.lang3.StringUtils.equalsIgnoreCase(
                before.getCurrencyCode(), latest.getCurrencyCode())) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入期间账户币种发生变更，请刷新重试");
        }
    }
}
