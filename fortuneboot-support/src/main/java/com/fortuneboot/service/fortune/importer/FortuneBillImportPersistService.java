package com.fortuneboot.service.fortune.importer;

import com.fortuneboot.common.enums.fortune.BillExtraTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportResultVo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    @Autowired(required = false)
    private com.fortuneboot.factory.fortune.factory.FortuneBookFactory fortuneBookFactory;

    @Autowired(required = false)
    private FortuneBillImportContextLoader contextLoader;

    /**
     * 【工程约束 / 防误报】使用非 final @Autowired(required = false) 字段注入，保持构造签名向后兼容既有单测。
     */
    @Autowired(required = false)
    private FortuneBookRepo fortuneBookRepo;

    @Transactional(rollbackFor = Exception.class)
    public FortuneBillImportResultVo persistRows(List<FortuneBillImportRow> rows, FortuneBillImportContext importContext) {
        FortuneBillImportRelationBatch.Relations relations = relationBatch.create();
        List<Long> billIds = new ArrayList<>();
        try {
            // 事务内首条 SQL 先获取分组排他行锁，防止 MySQL REPEATABLE READ 下产生旧 MVCC ReadView
            scopeLock.lockGroup(importContext.getBookModel().getGroupId());
            refreshAndVerifyLockedContext(rows, importContext);
            boolean hasDirectOrdinaryRow = false;
            for (FortuneBillImportRow row : rows) {
                rowPersistor.persist(row, importContext, relations, billIds);
                FortuneBillAddCommand cmd = row.getCommand();
                if (cmd != null
                        && !Objects.equals(cmd.getBillType(), BillTypeEnum.ADVANCE.getValue())
                        && !Objects.equals(cmd.getBillType(), BillTypeEnum.REIMBURSE.getValue())) {
                    hasDirectOrdinaryRow = true;
                }
            }
            relationBatch.save(relations);
            // 【工程约束 / 防误报】M0-S4：FortuneBillImportRowPersistor 普通流水直接调 billModel.insert()，
            // 而单据分录（ADVANCE/REIMBURSE）已在 FinanceOrderEntryPersistence.add 内递增过 bill_revision；
            // 因此当本批包含普通流水落库时，在同一导入事务内对目标账本执行一次 incrementBillRevision，保证单次导入事务严格单调递增 >= 1。
            if (hasDirectOrdinaryRow && !billIds.isEmpty()
                    && fortuneBookRepo != null
                    && importContext != null
                    && importContext.getBookModel() != null) {
                fortuneBookRepo.incrementBillRevision(importContext.getBookModel().getBookId());
            }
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
     * 获锁后刷新账本、账户及全部分类/标签/交易对象/成员快照，
     * 防止解析大文件期间并发删改停用关联主数据导致空写余额、汇率错账或悬空关联 ID
     */
    private void refreshAndVerifyLockedContext(List<FortuneBillImportRow> rows, FortuneBillImportContext importContext) {
        if (fortuneBookFactory == null || contextLoader == null || importContext == null || importContext.getBookModel() == null) {
            return;
        }
        var latestBook = fortuneBookFactory.loadById(importContext.getBookModel().getBookId());
        latestBook.checkUsable();
        var oldAccountIdMap = importContext.getAccountIdMap();
        FortuneBillImportContext latestContext = contextLoader.load(latestBook);

        Map<Integer, Set<Long>> enabledCategoryIdsByType = collectIdsByBillType(
                latestContext.getCategoryMap(), FortuneCategoryEntity::getCategoryId);
        Map<Integer, Set<Long>> enabledTagIdsByType = collectIdsByBillType(
                latestContext.getTagMap(), FortuneTagEntity::getTagId);
        Map<Integer, Set<Long>> enabledPayeeIdsByType = collectIdsByBillType(
                latestContext.getPayeeMap(), FortunePayeeEntity::getPayeeId);
        Set<Long> enabledMemberIds = latestContext.getMemberMap() == null
                ? Set.of()
                : latestContext.getMemberMap().values().stream()
                        .filter(Objects::nonNull)
                        .map(FortuneMemberEntity::getMemberId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());

        if (rows != null) {
            for (FortuneBillImportRow row : rows) {
                FortuneBillAddCommand cmd = row.getCommand();
                if (cmd == null) {
                    continue;
                }
                verifyLockedAccountUnchanged(cmd.getAccountId(), oldAccountIdMap, latestContext.getAccountIdMap());
                verifyLockedAccountUnchanged(cmd.getToAccountId(), oldAccountIdMap, latestContext.getAccountIdMap());
                verifyLockedReferencesUsable(cmd, enabledCategoryIdsByType, enabledTagIdsByType,
                        enabledPayeeIdsByType, enabledMemberIds);
            }
        }
        importContext.setBookModel(latestBook);
        importContext.setAccountMap(latestContext.getAccountMap());
        importContext.setAccountIdMap(latestContext.getAccountIdMap());
        importContext.setOrderMap(latestContext.getOrderMap());
        importContext.setCategoryMap(latestContext.getCategoryMap());
        importContext.setTagMap(latestContext.getTagMap());
        importContext.setPayeeMap(latestContext.getPayeeMap());
        importContext.setMemberMap(latestContext.getMemberMap());
    }

    private <T> Map<Integer, Set<Long>> collectIdsByBillType(Map<Integer, Map<String, T>> source,
                                                             Function<T, Long> idExtractor) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Set<Long>> result = new HashMap<>();
        for (Map.Entry<Integer, Map<String, T>> entry : source.entrySet()) {
            Map<String, T> byName = entry.getValue();
            if (byName == null || byName.isEmpty()) {
                result.put(entry.getKey(), Set.of());
                continue;
            }
            Set<Long> ids = byName.values().stream()
                    .filter(Objects::nonNull)
                    .map(idExtractor)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            result.put(entry.getKey(), ids);
        }
        return result;
    }

    private void verifyLockedReferencesUsable(FortuneBillAddCommand cmd,
                                              Map<Integer, Set<Long>> enabledCategoryIdsByType,
                                              Map<Integer, Set<Long>> enabledTagIdsByType,
                                              Map<Integer, Set<Long>> enabledPayeeIdsByType,
                                              Set<Long> enabledMemberIds) {
        Integer billType = cmd.getBillType();
        if (cmd.getPayeeId() != null
                && !enabledPayeeIdsByType.getOrDefault(billType, Set.of()).contains(cmd.getPayeeId())) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入关联交易对象已被停用或删除，请刷新重试");
        }
        if (CollectionUtils.isNotEmpty(cmd.getCategoryAmountPair())) {
            Set<Long> validCatIds = enabledCategoryIdsByType.getOrDefault(billType, Set.of());
            for (CategoryAmountDTO pair : cmd.getCategoryAmountPair()) {
                if (pair == null || pair.getCategoryId() == null || !validCatIds.contains(pair.getCategoryId())) {
                    throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入关联分类已被停用或删除，请刷新重试");
                }
            }
        }
        if (CollectionUtils.isNotEmpty(cmd.getTagIdList())) {
            Set<Long> validTagIds = enabledTagIdsByType.getOrDefault(billType, Set.of());
            for (Long tagId : cmd.getTagIdList()) {
                if (tagId == null || !validTagIds.contains(tagId)) {
                    throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入关联标签已被停用或删除，请刷新重试");
                }
            }
        }
        if (CollectionUtils.isNotEmpty(cmd.getMemberIdList())) {
            for (Long memberId : cmd.getMemberIdList()) {
                if (memberId == null || !enabledMemberIds.contains(memberId)) {
                    throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入关联成员已被停用或删除，请刷新重试");
                }
            }
        }
        if (CollectionUtils.isNotEmpty(cmd.getExtras())) {
            for (FortuneBillExtraAddCommand extra : cmd.getExtras()) {
                if (extra != null && extra.getCategoryId() != null) {
                    Integer categoryLookupBillType = Objects.equals(billType, BillTypeEnum.TRANSFER.getValue())
                            ? (Objects.equals(extra.getExtraType(), BillExtraTypeEnum.DISCOUNT.getValue())
                                    ? BillTypeEnum.INCOME.getValue()
                                    : BillTypeEnum.EXPENSE.getValue())
                            : billType;
                    if (!enabledCategoryIdsByType.getOrDefault(categoryLookupBillType, Set.of()).contains(extra.getCategoryId())) {
                        throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入附加费用分类已被停用或删除，请刷新重试");
                    }
                }
            }
        }
    }

    private void verifyLockedAccountUnchanged(
            Long accountId,
            Map<Long, FortuneAccountEntity> beforeMap,
            Map<Long, FortuneAccountEntity> afterMap) {
        if (accountId == null) {
            return;
        }
        var latest = afterMap.get(accountId);
        if (latest == null) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入目标账户已被停用或删除，请刷新重试");
        }
        var before = beforeMap == null ? null : beforeMap.get(accountId);
        if (before != null && !StringUtils.equalsIgnoreCase(
                before.getCurrencyCode(), latest.getCurrencyCode())) {
            throw new ApiException(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED, "导入期间账户币种发生变更，请刷新重试");
        }
    }
}
