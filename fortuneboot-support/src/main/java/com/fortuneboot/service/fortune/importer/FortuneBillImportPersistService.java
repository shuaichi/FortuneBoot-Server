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

    @Transactional(rollbackFor = Exception.class)
    public FortuneBillImportResultVo persistRows(List<FortuneBillImportRow> rows, FortuneBillImportContext importContext) {
        FortuneBillImportRelationBatch.Relations relations = relationBatch.create();
        List<Long> billIds = new ArrayList<>();
        try {
            // 事务内首条 SQL 先获取分组排他行锁，防止 MySQL REPEATABLE READ 下产生旧 MVCC ReadView
            scopeLock.lockGroup(importContext.getBookModel().getGroupId());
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
}
