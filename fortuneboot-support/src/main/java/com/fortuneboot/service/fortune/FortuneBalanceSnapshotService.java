package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import com.fortuneboot.service.fortune.snapshot.AccountBalanceChange;
import com.fortuneboot.service.fortune.snapshot.FortuneBillBalanceDeltaCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 账户余额快照服务
 *
 * @author zhangchi118
 * @date 2026/8/4 20:47
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneBalanceSnapshotService {

    private static final int BILL_PAGE_SIZE = 1000;
    private static final int SNAPSHOT_BATCH_SIZE = 1000;
    private static final int REBUILD_YEARS = 5;
    /**
     * confirmedBillWrapper 中 accountIds 同时绑定于 account_id IN (...) OR to_account_id IN (...)，
     * 单批上限取 400（双倍绑定 800 个参数 + 固定过滤参数 < 999），防止大分组在 SQLite 下触发 too many SQL variables。
     */
    private static final int ACCOUNT_QUERY_CHUNK_SIZE = 400;

    private final FortuneBookRepo fortuneBookRepo;
    private final FortuneGroupRepo fortuneGroupRepo;
    private final FortuneAccountRepo fortuneAccountRepo;
    private final FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;
    private final ObjectProvider<FortuneAccountService> fortuneAccountServiceProvider;
    private final FortuneBillRepo fortuneBillRepo;
    private final FortuneBillExtraRepo fortuneBillExtraRepo;
    private final FortuneBillBalanceDeltaCalculator balanceDeltaCalculator;
    private final FinanceOrderScopeLock financeOrderScopeLock;
    private final TransactionTemplate transactionTemplate;

    public void generateMonthEndSnapshot() {
        rebuildDailySnapshots();
    }

    public void generateSnapshot(LocalDate snapshotDate) {
        rebuildDailySnapshots();
    }

    public void rebuildDailySnapshots() {
        rebuildDailySnapshots(LocalDate.now());
    }

    private record FullRebuildAttemptResult(Set<Long> retryOutOfOrderGroupIds, Set<Long> deferredGroupIds) {
    }

    public void rebuildDailySnapshots(LocalDate anchorDate) {
        // 【工程陷阱说明 / 防误报】：
        // 1. 开启写事务前先预读候选 groupIds，进入 transactionTemplate 后首条 SQL 立即按 groupId 严格升序加锁，
        //    避免 MySQL REPEATABLE READ 在加锁前执行 SELECT 冻结旧 MVCC ReadView，导致账户实时余额与新提交账单对不上。
        // 2. 若预读与二次扫描间隙并发插入了 groupId <= maxLockedGroupId 的分组，严禁在持高序号锁时逆序补锁低序号分组（防 AB-BA 死锁）：
        //    首轮检测到逆序新分组时自动回滚并以合并后的升序集合重试一次；若重试轮仍再次并发插入更低序号新分组，
        //    主事务保留该未加锁分组的既有快照（不触碰未锁分组行），并在主事务提交释放锁后立即开启独立升序事务补算该分组。
        java.util.TreeSet<Long> candidateGroupIds = fortuneGroupRepo.list().stream()
                .map(FortuneGroupEntity::getGroupId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(java.util.TreeSet::new));
        Set<Long> deferredGroupIds = Set.of();
        for (int attempt = 0; attempt < 2; attempt++) {
            final boolean retryOnOutOfOrder = (attempt == 0);
            final List<Long> orderedPreGroupIds = List.copyOf(candidateGroupIds);
            FullRebuildAttemptResult attemptResult = transactionTemplate.execute(status -> {
                FullRebuildAttemptResult result = rebuildAllGroupsInTransaction(
                        anchorDate, orderedPreGroupIds, retryOnOutOfOrder);
                if (!result.retryOutOfOrderGroupIds().isEmpty()) {
                    status.setRollbackOnly();
                }
                return result;
            });
            if (attemptResult == null || attemptResult.retryOutOfOrderGroupIds().isEmpty()) {
                deferredGroupIds = attemptResult == null ? Set.of() : attemptResult.deferredGroupIds();
                break;
            }
            candidateGroupIds.addAll(attemptResult.retryOutOfOrderGroupIds());
        }
        if (!deferredGroupIds.isEmpty()) {
            List<Long> sortedDeferred = deferredGroupIds.stream().sorted().toList();
            LocalDate windowStartDate = anchorDate.minusYears(REBUILD_YEARS);
            transactionTemplate.executeWithoutResult(
                    status -> rebuildAccountsInTransaction(sortedDeferred, anchorDate, windowStartDate, true));
        }
    }

    private FullRebuildAttemptResult rebuildAllGroupsInTransaction(LocalDate anchorDate,
                                                                   List<Long> preGroupIds,
                                                                   boolean retryOnOutOfOrder) {
        long maxLockedGroupId = Long.MIN_VALUE;
        for (Long groupId : preGroupIds) {
            if (fortuneGroupRepo.lockGroup(groupId) == 1) {
                maxLockedGroupId = Math.max(maxLockedGroupId, groupId);
            } else {
                log.debug("跳过快照重算期间已删除的分组: groupId={}", groupId);
            }
        }
        List<FortuneGroupEntity> activeGroups = fortuneGroupRepo.list();
        Map<Long, String> groupCurrencyMap = activeGroups.stream()
                .filter(group -> group.getGroupId() != null)
                .collect(Collectors.toMap(FortuneGroupEntity::getGroupId,
                        group -> Objects.requireNonNullElse(group.getDefaultCurrency(), ""),
                        (left, right) -> left));
        List<Long> newlyDiscoveredGroupIds = new ArrayList<>(groupCurrencyMap.keySet()).stream()
                .filter(id -> !preGroupIds.contains(id))
                .sorted()
                .toList();
        Set<Long> outOfOrderGroupIds = new java.util.LinkedHashSet<>();
        Set<Long> deferredOutOfOrderGroupIds = new java.util.LinkedHashSet<>();
        for (Long newGroupId : newlyDiscoveredGroupIds) {
            if (newGroupId <= maxLockedGroupId) {
                if (retryOnOutOfOrder) {
                    outOfOrderGroupIds.add(newGroupId);
                } else {
                    log.warn("快照重算重试轮次检测到非单调低序号分组，将在主事务提交后单独升序补算: newGroupId={}, maxLockedGroupId={}",
                            newGroupId, maxLockedGroupId);
                    deferredOutOfOrderGroupIds.add(newGroupId);
                    groupCurrencyMap.remove(newGroupId);
                }
                continue;
            }
            if (fortuneGroupRepo.lockGroup(newGroupId) == 1) {
                maxLockedGroupId = newGroupId;
            } else {
                log.debug("跳过快照重算期间并发新建后又删除的分组: groupId={}", newGroupId);
                groupCurrencyMap.remove(newGroupId);
            }
        }
        if (!outOfOrderGroupIds.isEmpty()) {
            return new FullRebuildAttemptResult(outOfOrderGroupIds, Set.of());
        }
        List<Long> excludedGroups = List.copyOf(deferredOutOfOrderGroupIds);
        // 仅纳入有效分组下的账户，避免孤儿账户（所属分组已软删）拖垮全量重算
        List<FortuneAccountEntity> accounts = listSnapshotAccounts().stream()
                .filter(account -> groupCurrencyMap.containsKey(account.getGroupId()))
                .toList();
        if (accounts.isEmpty()) {
            fortuneBalanceSnapshotRepo.removeAllSnapshotsExceptGroups(excludedGroups);
            log.info("账户余额每日快照重算完成：无可纳入快照的账户，已清空旧快照，锚点日期: {}", anchorDate);
            return new FullRebuildAttemptResult(Set.of(), deferredOutOfOrderGroupIds);
        }

        LocalDate windowStartDate = anchorDate.minusYears(REBUILD_YEARS);
        ChangeLoadResult changeLoadResult = loadAllChanges(anchorDate, windowStartDate);
        LocalDate startDate = maxDate(Objects.requireNonNullElse(changeLoadResult.startDate(), anchorDate), windowStartDate);
        Map<LocalDate, Map<Long, BigDecimal>> dailyDeltaMap = changeLoadResult.dailyDeltaMap();
        Map<Long, BigDecimal> balanceMap = buildAnchorBalanceMap(accounts, changeLoadResult.futureDeltaMap());
        Map<Long, FortuneBookEntity> bookMap = fortuneBookRepo.list().stream()
                .filter(book -> book.getBookId() != null)
                .collect(Collectors.toMap(FortuneBookEntity::getBookId, book -> book, (left, right) -> left));

        fortuneBalanceSnapshotRepo.removeAllSnapshotsExceptGroups(excludedGroups);
        long snapshotCount = 0L;
        Set<Long> isolatedErrorGroups = new java.util.HashSet<>();
        for (LocalDate date = anchorDate; !date.isBefore(startDate); date = date.minusDays(1)) {
            List<FortuneBalanceSnapshotEntity> snapshots = buildSnapshots(
                    date, accounts, balanceMap, bookMap, groupCurrencyMap, isolatedErrorGroups);
            if (!snapshots.isEmpty()) {
                fortuneBalanceSnapshotRepo.saveBatch(snapshots, SNAPSHOT_BATCH_SIZE);
                snapshotCount += snapshots.size();
            }
            Map<Long, BigDecimal> dailyDelta = dailyDeltaMap.getOrDefault(date, Map.of());
            for (Map.Entry<Long, BigDecimal> entry : dailyDelta.entrySet()) {
                balanceMap.computeIfPresent(entry.getKey(), (accountId, balance) -> balance.subtract(entry.getValue()));
            }
        }
        if (!isolatedErrorGroups.isEmpty()) {
            fortuneBalanceSnapshotRepo.removeByGroupIds(List.copyOf(isolatedErrorGroups));
        }

        log.info("账户余额每日快照重算完成，起始日期: {}，锚点日期: {}，账户数: {}，账单数: {}，快照数: {}",
                startDate, anchorDate, accounts.size(), changeLoadResult.billCount(), snapshotCount);
        return new FullRebuildAttemptResult(Set.of(), deferredOutOfOrderGroupIds);
    }

    public void rebuildDailySnapshots(List<Long> accountIds, LocalDate anchorDate, LocalDate startDate) {
        if (accountIds == null || accountIds.isEmpty()) {
            return;
        }
        // 事务外预读目标账户所属分组（FortuneAccountRepoImpl.listByIds 内部已按 500 条分片并过滤 null，无 SQLite 999 变量溢出风险）
        List<Long> sortedGroupIds = fortuneAccountRepo.listByIds(accountIds).stream()
                .map(FortuneAccountEntity::getGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (sortedGroupIds.isEmpty()) {
            return;
        }
        transactionTemplate.executeWithoutResult(
                status -> rebuildAccountsInTransaction(sortedGroupIds, anchorDate, startDate, false));
    }

    private void rebuildAccountsInTransaction(List<Long> sortedGroupIds,
                                              LocalDate anchorDate,
                                              LocalDate startDate,
                                              boolean fullGroupRebuild) {
        List<Long> lockedGroupIds = new ArrayList<>(sortedGroupIds.size());
        for (Long groupId : sortedGroupIds) {
            if (fortuneGroupRepo.lockGroup(groupId) == 1) {
                lockedGroupIds.add(groupId);
            } else {
                log.debug("跳过快照重算期间已删除的分组: groupId={}", groupId);
            }
        }
        if (lockedGroupIds.isEmpty()) {
            return;
        }
        LocalDate rebuildStartDate = maxDate(startDate, anchorDate.minusYears(REBUILD_YEARS));
        Map<Long, String> groupCurrencyMap = fortuneGroupRepo.listByIds(lockedGroupIds).stream()
                .filter(group -> group.getGroupId() != null)
                .collect(Collectors.toMap(FortuneGroupEntity::getGroupId,
                        group -> Objects.requireNonNullElse(group.getDefaultCurrency(), ""),
                        (left, right) -> left));
        // 全量补算模式（fullGroupRebuild=true）按 groupId 清理全部历史快照（含超过 5 年陈旧行）并启用单分组异常隔离，与主重算语义完全一致；
        // 常规增量重算模式按 groupId 清理重算窗口内的旧快照，消除已删除/已停用/不计入净资产兄弟账户残留行污染 MAX(s.net_assets)
        if (fullGroupRebuild) {
            fortuneBalanceSnapshotRepo.removeByGroupIds(lockedGroupIds);
        } else {
            fortuneBalanceSnapshotRepo.removeByGroupIdsAndDateBetween(
                    lockedGroupIds, rebuildStartDate, anchorDate);
        }
        List<FortuneAccountEntity> groupAccounts = listSnapshotAccounts().stream()
                .filter(account -> groupCurrencyMap.containsKey(account.getGroupId()))
                .toList();
        if (groupAccounts.isEmpty()) {
            return;
        }
        ChangeLoadResult changeLoadResult = loadChanges(anchorDate, rebuildStartDate,
                groupAccounts.stream().map(FortuneAccountEntity::getAccountId).toList());
        Map<Long, BigDecimal> balanceMap = buildAnchorBalanceMap(groupAccounts, changeLoadResult.futureDeltaMap());
        Map<Long, FortuneBookEntity> bookMap = fortuneBookRepo.list().stream()
                .filter(book -> book.getBookId() != null)
                .collect(Collectors.toMap(FortuneBookEntity::getBookId, book -> book, (left, right) -> left));
        Set<Long> isolatedErrorGroups = fullGroupRebuild ? new java.util.HashSet<>() : null;
        for (LocalDate date = anchorDate; !date.isBefore(rebuildStartDate); date = date.minusDays(1)) {
            List<FortuneBalanceSnapshotEntity> snapshots = buildSnapshots(
                    date, groupAccounts, balanceMap, bookMap, groupCurrencyMap, isolatedErrorGroups);
            if (!snapshots.isEmpty()) {
                fortuneBalanceSnapshotRepo.saveBatch(snapshots, SNAPSHOT_BATCH_SIZE);
            }
            Map<Long, BigDecimal> dailyDelta = changeLoadResult.dailyDeltaMap().getOrDefault(date, Map.of());
            for (Map.Entry<Long, BigDecimal> entry : dailyDelta.entrySet()) {
                balanceMap.computeIfPresent(entry.getKey(), (accountId, balance) -> balance.subtract(entry.getValue()));
            }
        }
        if (isolatedErrorGroups != null && !isolatedErrorGroups.isEmpty()) {
            fortuneBalanceSnapshotRepo.removeByGroupIds(List.copyOf(isolatedErrorGroups));
        }
    }

    private List<FortuneAccountEntity> listSnapshotAccounts() {
        return fortuneAccountRepo.list().stream()
                .filter(this::snapshotAccountEnabled)
                .toList();
    }

    private boolean snapshotAccountEnabled(FortuneAccountEntity account) {
        return Boolean.TRUE.equals(account.getEnable())
                && Boolean.TRUE.equals(account.getInclude())
                && Boolean.FALSE.equals(account.getRecycleBin());
    }

    private BigDecimal convertToGroupCurrency(Long groupId, FortuneAccountEntity account, BigDecimal balance) {
        FortuneAccountService fortuneAccountService = fortuneAccountServiceProvider.getIfAvailable();
        return fortuneAccountService == null ? balance
                : fortuneAccountService.convertToGroupCurrency(groupId, account, balance);
    }

    private BigDecimal convertToGroupCurrency(String groupDefaultCurrency, FortuneAccountEntity account, BigDecimal balance) {
        FortuneAccountService fortuneAccountService = fortuneAccountServiceProvider.getIfAvailable();
        return fortuneAccountService == null ? balance
                : fortuneAccountService.convertToGroupCurrency(groupDefaultCurrency, account, balance);
    }

    private ChangeLoadResult loadAllChanges(LocalDate anchorDate, LocalDate windowStartDate) {
        return loadChanges(anchorDate, windowStartDate, null);
    }

    private ChangeLoadResult loadChanges(LocalDate anchorDate, LocalDate windowStartDate,
                                          List<Long> accountIds) {
        Map<LocalDate, Map<Long, BigDecimal>> dailyDeltaMap = new HashMap<>();
        Map<Long, BigDecimal> futureDeltaMap = new HashMap<>();
        LocalDate startDate = null;
        long billCount = 0L;

        List<List<Long>> accountSlices = new ArrayList<>();
        if (accountIds == null || accountIds.isEmpty()) {
            accountSlices.add(null);
        } else {
            List<Long> distinctIds = accountIds.stream().filter(Objects::nonNull).distinct().toList();
            if (distinctIds.isEmpty()) {
                return new ChangeLoadResult(dailyDeltaMap, futureDeltaMap, null, 0L);
            }
            for (int start = 0; start < distinctIds.size(); start += ACCOUNT_QUERY_CHUNK_SIZE) {
                accountSlices.add(distinctIds.subList(start, Math.min(start + ACCOUNT_QUERY_CHUNK_SIZE, distinctIds.size())));
            }
        }

        // 跨分片按 billId 去重：防止转账单（转出账户在分片 A、转入账户在分片 B）在两个分片中各命中一次导致双倍冲减余额快照
        Set<Long> seenBillIds = accountSlices.size() > 1 ? new java.util.HashSet<>() : null;
        for (List<Long> slice : accountSlices) {
            long pageNo = 1L;
            while (true) {
                Page<FortuneBillEntity> page = fortuneBillRepo.page(new Page<>(pageNo, BILL_PAGE_SIZE),
                        confirmedBillWrapper(windowStartDate, slice));
                List<FortuneBillEntity> rawBills = page.getRecords();
                if (rawBills.isEmpty()) {
                    break;
                }
                List<FortuneBillEntity> bills = seenBillIds == null
                        ? rawBills
                        : rawBills.stream()
                        .filter(bill -> bill.getBillId() == null || seenBillIds.add(bill.getBillId()))
                        .toList();
                if (!bills.isEmpty()) {
                    Map<Long, List<FortuneBillExtraEntity>> extraMap = loadBillExtras(bills);
                    for (AccountBalanceChange change : calculateChanges(bills, extraMap)) {
                        if (change.tradeDate().isAfter(anchorDate)) {
                            futureDeltaMap.merge(change.accountId(), change.amount(), BigDecimal::add);
                            continue;
                        }
                        dailyDeltaMap.computeIfAbsent(change.tradeDate(), date -> new HashMap<>())
                                .merge(change.accountId(), change.amount(), BigDecimal::add);
                        if (startDate == null || change.tradeDate().isBefore(startDate)) {
                            startDate = change.tradeDate();
                        }
                    }
                    billCount += bills.size();
                }
                if (pageNo >= page.getPages()) {
                    break;
                }
                pageNo++;
            }
        }
        return new ChangeLoadResult(dailyDeltaMap, futureDeltaMap, startDate, billCount);
    }

    private LambdaQueryWrapper<FortuneBillEntity> confirmedBillWrapper(LocalDate windowStartDate) {
        return confirmedBillWrapper(windowStartDate, null);
    }

    private LambdaQueryWrapper<FortuneBillEntity> confirmedBillWrapper(LocalDate windowStartDate,
                                                                         List<Long> accountIds) {
        LambdaQueryWrapper<FortuneBillEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        wrapper.eq(FortuneBillEntity::getConfirm, Boolean.TRUE)
                .eq(FortuneBillEntity::getRecycleBin, Boolean.FALSE);
        if (accountIds != null && !accountIds.isEmpty()) {
            wrapper.and(w -> w.in(FortuneBillEntity::getAccountId, accountIds)
                    .or()
                    .in(FortuneBillEntity::getToAccountId, accountIds));
        }
        wrapper.ge(FortuneBillEntity::getTradeTime, LocalDateTime.of(windowStartDate, LocalTime.MIN))
                .orderByAsc(FortuneBillEntity::getTradeTime)
                .orderByAsc(FortuneBillEntity::getBillId);
        return wrapper;
    }

    private Map<Long, List<FortuneBillExtraEntity>> loadBillExtras(List<FortuneBillEntity> bills) {
        List<Long> billIds = bills.stream()
                .map(FortuneBillEntity::getBillId)
                .filter(Objects::nonNull)
                .toList();
        return fortuneBillExtraRepo.getByBillIdList(billIds);
    }

    private List<AccountBalanceChange> calculateChanges(List<FortuneBillEntity> bills, Map<Long, List<FortuneBillExtraEntity>> extraMap) {
        List<AccountBalanceChange> changes = new ArrayList<>();
        for (FortuneBillEntity bill : bills) {
            List<FortuneBillExtraEntity> extras = extraMap.getOrDefault(bill.getBillId(), List.of());
            changes.addAll(balanceDeltaCalculator.calculate(bill, extras));
        }
        return changes;
    }

    private Map<Long, BigDecimal> buildAnchorBalanceMap(List<FortuneAccountEntity> accounts,
                                                         Map<Long, BigDecimal> futureDeltaMap) {
        Map<Long, BigDecimal> balanceMap = new HashMap<>();
        for (FortuneAccountEntity account : accounts) {
            balanceMap.put(account.getAccountId(), Objects.requireNonNullElse(account.getBalance(), BigDecimal.ZERO));
        }
        for (Map.Entry<Long, BigDecimal> entry : futureDeltaMap.entrySet()) {
            balanceMap.computeIfPresent(entry.getKey(), (accountId, balance) -> balance.subtract(entry.getValue()));
        }
        return balanceMap;
    }

    private List<FortuneBalanceSnapshotEntity> buildSnapshots(LocalDate snapshotDate,
                                                              List<FortuneAccountEntity> accounts,
                                                              Map<Long, BigDecimal> balanceMap,
                                                              Map<Long, FortuneBookEntity> bookMap,
                                                              Map<Long, String> groupCurrencyMap) {
        return buildSnapshots(snapshotDate, accounts, balanceMap, bookMap, groupCurrencyMap, null);
    }

    private List<FortuneBalanceSnapshotEntity> buildSnapshots(LocalDate snapshotDate,
                                                              List<FortuneAccountEntity> accounts,
                                                              Map<Long, BigDecimal> balanceMap,
                                                              Map<Long, FortuneBookEntity> bookMap,
                                                              Map<Long, String> groupCurrencyMap,
                                                              Set<Long> isolatedErrorGroups) {
        List<FortuneBalanceSnapshotEntity> snapshots = new ArrayList<>();
        for (Map.Entry<Long, List<FortuneAccountEntity>> entry : accounts.stream()
                .collect(Collectors.groupingBy(FortuneAccountEntity::getGroupId, TreeMap::new, Collectors.toList()))
                .entrySet()) {
            Long groupId = entry.getKey();
            if (isolatedErrorGroups != null && isolatedErrorGroups.contains(groupId)) {
                continue;
            }
            String groupDefaultCurrency = groupCurrencyMap.get(groupId);
            BigDecimal totalAssets = BigDecimal.ZERO;
            BigDecimal totalLiabilities = BigDecimal.ZERO;
            List<FortuneBalanceSnapshotEntity> groupSnapshots = new ArrayList<>();
            try {
                for (FortuneAccountEntity account : entry.getValue()) {
                    if (!accountExistsOn(account, snapshotDate)) {
                        continue;
                    }
                    BigDecimal balance = balanceMap.getOrDefault(account.getAccountId(), BigDecimal.ZERO);
                    BigDecimal converted = convertToGroupCurrency(groupDefaultCurrency, account, balance);
                    if (converted.compareTo(BigDecimal.ZERO) >= 0) {
                        totalAssets = totalAssets.add(converted);
                    } else {
                        totalLiabilities = totalLiabilities.add(converted.abs());
                    }
                    FortuneBalanceSnapshotEntity snapshot = new FortuneBalanceSnapshotEntity();
                    snapshot.setGroupId(groupId);
                    snapshot.setBookId(resolveBookId(bookMap, groupId));
                    snapshot.setAccountId(account.getAccountId());
                    snapshot.setSnapshotDate(snapshotDate);
                    snapshot.setCurrencyCode(account.getCurrencyCode());
                    snapshot.setBalance(balance);
                    snapshot.setConvertedBalance(converted);
                    groupSnapshots.add(snapshot);
                }
            } catch (com.fortuneboot.common.exception.ApiException ex) {
                // 【工程陷阱说明 / 防误报】：仅在全服定时任务（isolatedErrorGroups != null）下按分组隔离历史存量零汇率/非法币种异常，
                // 防止单个租户的历史脏数据回滚整库所有用户的快照；单分组同步写事务（isolatedErrorGroups == null）仍原样上抛阻断非法写入。
                if (isolatedErrorGroups == null) {
                    throw ex;
                }
                if (isolatedErrorGroups.add(groupId)) {
                    log.error("全量余额快照重算跳过汇率异常分组，已隔离保护其余分组: groupId={}, reason={}",
                            groupId, ex.getMessage());
                }
                continue;
            }
            BigDecimal netAssets = totalAssets.subtract(totalLiabilities);
            for (FortuneBalanceSnapshotEntity snapshot : groupSnapshots) {
                snapshot.setTotalAssets(totalAssets);
                snapshot.setTotalLiabilities(totalLiabilities);
                snapshot.setNetAssets(netAssets);
            }
            snapshots.addAll(groupSnapshots);
        }
        return snapshots;
    }

    private boolean accountExistsOn(FortuneAccountEntity account, LocalDate snapshotDate) {
        return account.getCreateTime() == null || !account.getCreateTime().toLocalDate().isAfter(snapshotDate);
    }

    private LocalDate maxDate(LocalDate left, LocalDate right) {
        return left.isAfter(right) ? left : right;
    }

    private record ChangeLoadResult(Map<LocalDate, Map<Long, BigDecimal>> dailyDeltaMap,
                                    Map<Long, BigDecimal> futureDeltaMap,
                                    LocalDate startDate,
                                    long billCount) {
    }

    private Long resolveBookId(Map<Long, FortuneBookEntity> bookMap, Long groupId) {
        return bookMap.values().stream()
                .filter(book -> Objects.equals(book.getGroupId(), groupId))
                .map(FortuneBookEntity::getBookId)
                .findFirst()
                .orElse(null);
    }
}
