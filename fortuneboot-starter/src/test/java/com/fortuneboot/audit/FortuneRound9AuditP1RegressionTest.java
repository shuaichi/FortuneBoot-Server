package com.fortuneboot.audit;

import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderReconciliationVo;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationOrphanScan;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationReportAssembler;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationScan;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillScheduleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Round-9 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound9AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private Scheduler scheduler;

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;

    @Autowired
    private FortuneBalanceSnapshotService fortuneBalanceSnapshotService;

    @Autowired
    private FinanceOrderReconciliationReportAssembler reconciliationReportAssembler;

    @Test
    @DisplayName("P1-1：哈希同分片（ruleId=9101 与 9357 同属 stripe 141）高频并发同步 + 同规则晚到线程中途瞬时失败时，严禁静默丢弃 Quartz 调度同步")
    void p1_1_sameStripeDifferentRulesAndTransientFailureMustNeverDropQuartzSync() throws Exception {
        long ruleIdA = 9101L;
        long ruleIdB = 9101L + 256L; // 9357L，与 9101L 精确落入同一 256 槽分片
        assertThat(Math.floorMod(Long.hashCode(ruleIdA), 256))
                .isEqualTo(Math.floorMod(Long.hashCode(ruleIdB), 256));

        JobKey jobKeyA = new JobKey("RecurringBill_" + ruleIdA, "RecurringBillGroup");
        JobKey jobKeyB = new JobKey("RecurringBill_" + ruleIdB, "RecurringBillGroup");
        scheduler.deleteJob(jobKeyA);
        scheduler.deleteJob(jobKeyB);

        FortuneRecurringBillRuleRepo mockRuleRepo = mock(FortuneRecurringBillRuleRepo.class);
        FortuneRecurringBillScheduleService localScheduleService = new FortuneRecurringBillScheduleService(scheduler);
        ReflectionTestUtils.setField(localScheduleService, "ruleRepo", mockRuleRepo);

        CountDownLatch ruleAEnteredDbRead = new CountDownLatch(1);
        CountDownLatch allowRuleAContinue = new CountDownLatch(1);

        FortuneRecurringBillRuleEntity activeRuleA = buildActiveRule(ruleIdA);
        FortuneRecurringBillRuleEntity activeRuleB = buildActiveRule(ruleIdB);

        when(mockRuleRepo.getById(ruleIdA)).thenAnswer(inv -> {
            ruleAEnteredDbRead.countDown();
            assertThat(allowRuleAContinue.await(5, TimeUnit.SECONDS)).isTrue();
            return activeRuleA;
        });
        when(mockRuleRepo.getById(ruleIdB)).thenReturn(activeRuleB);

        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            // 1. 验证同分片不同 ruleIdB 连续同步 10 次绝不导致 ruleIdA 被误判“已有新线程接管”而静默丢弃
            Future<?> futureA = pool.submit(() ->
                    localScheduleService.scheduleJob(new FortuneRecurringBillRuleModel(activeRuleA, mockRuleRepo)));
            assertThat(ruleAEnteredDbRead.await(5, TimeUnit.SECONDS)).isTrue();

            for (int i = 0; i < 10; i++) {
                localScheduleService.scheduleJob(new FortuneRecurringBillRuleModel(activeRuleB, mockRuleRepo));
            }
            allowRuleAContinue.countDown();
            futureA.get(5, TimeUnit.SECONDS);

            assertThat(scheduler.checkExists(jobKeyA)).isTrue();
            assertThat(scheduler.checkExists(jobKeyB)).isTrue();

            // 2. 验证同一 ruleIdA：T1 先读旧状态，T2 后到但 DB 回读瞬时抛异常失败时，T1 会升级序号重读最新状态（enable=false）并成功移除任务
            FortuneRecurringBillRuleEntity disabledRuleA = buildActiveRule(ruleIdA);
            disabledRuleA.setEnable(Boolean.FALSE);

            CountDownLatch t1FirstReadStarted = new CountDownLatch(1);
            CountDownLatch releaseT1FirstRead = new CountDownLatch(1);
            AtomicInteger ruleAReadCalls = new AtomicInteger(0);
            AtomicBoolean shouldFailT2 = new AtomicBoolean(false);

            when(mockRuleRepo.getById(ruleIdA)).thenAnswer(inv -> {
                int call = ruleAReadCalls.incrementAndGet();
                if (call == 1) {
                    t1FirstReadStarted.countDown();
                    assertThat(releaseT1FirstRead.await(5, TimeUnit.SECONDS)).isTrue();
                    return activeRuleA; // T1 首次读到旧快照（enable=true）
                }
                if (shouldFailT2.compareAndSet(true, false)) {
                    throw new RuntimeException("simulated transient DB read failure on T2");
                }
                return disabledRuleA; // 后续重读返回最新已提交状态（enable=false）
            });

            Future<?> t1 = pool.submit(() ->
                    localScheduleService.scheduleJob(new FortuneRecurringBillRuleModel(activeRuleA, mockRuleRepo)));
            assertThat(t1FirstReadStarted.await(5, TimeUnit.SECONDS)).isTrue();

            shouldFailT2.set(true);
            assertThatThrownBy(() -> localScheduleService.deleteJob(ruleIdA))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("simulated transient DB read failure");

            releaseT1FirstRead.countDown();
            t1.get(5, TimeUnit.SECONDS);

            assertThat(scheduler.checkExists(jobKeyA)).isFalse();
            @SuppressWarnings("unchecked")
            Map<Long, ?> stateMap = (Map<Long, ?>) ReflectionTestUtils.getField(localScheduleService, "ruleSyncStates");
            assertThat(stateMap).isEmpty();
        } finally {
            scheduler.deleteJob(jobKeyA);
            scheduler.deleteJob(jobKeyB);
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("P1-2：全量快照重算预读 preGroupIds 后并发新建分组、且该分组在加锁前又被并发软删时，跳过该分组而非抛异常回滚全系统快照")
    void p1_2_rebuildDailySnapshotsSkipsNewlyDiscoveredThenDeletedGroupWithoutAborting() {
        LocalDate today = LocalDate.of(2026, 12, 21);

        FortuneGroupEntity stableGroup = new FortuneGroupEntity();
        stableGroup.setGroupName("R9-稳定分组");
        stableGroup.setDefaultCurrency("CNY");
        stableGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(stableGroup);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(stableGroup.getGroupId());
        book.setBookName("R9-稳定账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity account = new FortuneAccountEntity();
        account.setGroupId(stableGroup.getGroupId());
        account.setAccountName("R9-稳定账户");
        account.setAccountType(AccountTypeEnum.CURRENT.getValue());
        account.setCurrencyCode("CNY");
        account.setBalance(new BigDecimal("500.00"));
        account.setInclude(Boolean.TRUE);
        account.setEnable(Boolean.TRUE);
        account.setRecycleBin(Boolean.FALSE);
        fortuneAccountRepo.save(account);

        long transientGroupId = 999999888L;
        FortuneGroupEntity transientGroup = new FortuneGroupEntity();
        transientGroup.setGroupId(transientGroupId);
        transientGroup.setGroupName("R9-瞬时新建即删分组");
        transientGroup.setDefaultCurrency("CNY");
        transientGroup.setEnable(Boolean.TRUE);

        AtomicInteger listCallCount = new AtomicInteger(0);
        FortuneGroupRepo interceptingGroupRepo = (FortuneGroupRepo) Proxy.newProxyInstance(
                FortuneGroupRepo.class.getClassLoader(),
                new Class<?>[]{FortuneGroupRepo.class},
                (proxy, method, args) -> {
                    try {
                        Object rawResult = method.invoke(fortuneGroupRepo, args);
                        if ("list".equals(method.getName()) && (args == null || args.length == 0)) {
                            // 第 1 次 list()（事务外 preGroupIds 预读）未见 transientGroup；第 2 次 list()（事务内 activeGroups）见到 transientGroup，随后 lockGroup 返回 0
                            if (listCallCount.incrementAndGet() == 2) {
                                @SuppressWarnings("unchecked")
                                List<FortuneGroupEntity> augmented = new ArrayList<>((List<FortuneGroupEntity>) rawResult);
                                augmented.add(transientGroup);
                                return augmented;
                            }
                        }
                        return rawResult;
                    } catch (InvocationTargetException ex) {
                        throw ex.getTargetException();
                    }
                });

        Object originalGroupRepo = ReflectionTestUtils.getField(fortuneBalanceSnapshotService, "fortuneGroupRepo");
        ReflectionTestUtils.setField(fortuneBalanceSnapshotService, "fortuneGroupRepo", interceptingGroupRepo);
        try {
            fortuneBalanceSnapshotService.rebuildDailySnapshots(today);
        } finally {
            ReflectionTestUtils.setField(fortuneBalanceSnapshotService, "fortuneGroupRepo", originalGroupRepo);
        }

        List<FortuneBalanceSnapshotEntity> snapshots = fortuneBalanceSnapshotRepo.lambdaQuery()
                .eq(FortuneBalanceSnapshotEntity::getAccountId, account.getAccountId())
                .eq(FortuneBalanceSnapshotEntity::getSnapshotDate, today)
                .list();
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("P2：FortuneBillQuery 严格拒绝尾部脏字符并兼容 ISO 时区偏移、孤儿对账报告保留转入账户、上传空文件名与仓储空元素安全兜底")
    void p2_strictDateQueryOrphanAccountsNullFilenameAndNullIdListHardening() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R9-查询分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R9-查询账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneBillEntity bill = new FortuneBillEntity();
        bill.setBookId(book.getBookId());
        bill.setTitle("R9-时区流水");
        bill.setBillType(BillTypeEnum.EXPENSE.getValue());
        bill.setAmount(new BigDecimal("18.00"));
        bill.setConvertedAmount(new BigDecimal("18.00"));
        bill.setTradeTime(LocalDateTime.of(2026, 12, 21, 10, 0, 0));
        bill.setConfirm(Boolean.TRUE);
        bill.setInclude(Boolean.TRUE);
        bill.setRecycleBin(Boolean.FALSE);
        fortuneBillRepo.save(bill);

        // 1. 尾部带脏字符的开始/结束日期必须严格拒绝
        FortuneBillQuery dirtyStart = new FortuneBillQuery();
        dirtyStart.setBookId(book.getBookId());
        dirtyStart.setTradeTimeStartTime("2026-12-21garbage");
        assertThatThrownBy(dirtyStart::toQueryWrapper).isInstanceOf(ApiException.class);

        FortuneBillQuery dirtyEnd = new FortuneBillQuery();
        dirtyEnd.setBookId(book.getBookId());
        dirtyEnd.setTradeTimeEndTime("2026-12-21T23:59:59garbage");
        assertThatThrownBy(dirtyEnd::toQueryWrapper).isInstanceOf(ApiException.class);

        // 2. 带时区偏移的 ISO-8601 时间戳（如 UTC 'Z'）正确换算为本地空格时间并命中流水
        ZoneOffset currentOffset = OffsetDateTime.now().getOffset();
        String utcStart = OffsetDateTime.of(2026, 12, 21, 9, 0, 0, 0, currentOffset)
                .withOffsetSameInstant(ZoneOffset.UTC)
                .toString();
        String utcEnd = OffsetDateTime.of(2026, 12, 21, 11, 0, 0, 0, currentOffset)
                .withOffsetSameInstant(ZoneOffset.UTC)
                .toString();
        FortuneBillQuery isoZoneQuery = new FortuneBillQuery();
        isoZoneQuery.setBookId(book.getBookId());
        isoZoneQuery.setTradeTimeStartTime(utcStart);
        isoZoneQuery.setTradeTimeEndTime(utcEnd);
        List<FortuneBillEntity> matched = fortuneBillRepo.getPage(
                isoZoneQuery.toPage(),
                isoZoneQuery.addQueryCondition()).getRecords();
        assertThat(matched).extracting(FortuneBillEntity::getBillId).contains(bill.getBillId());

        // 3. 孤儿流水对账报告：accountId 为空但 toAccountId 非空时必须准确输出 [toAccountId] 而非 [null]
        FortuneBillEntity orphanInbound = new FortuneBillEntity();
        orphanInbound.setBillId(77001L);
        orphanInbound.setAccountId(null);
        orphanInbound.setToAccountId(502L);
        List<FinanceOrderReconciliationVo> reports = reconciliationReportAssembler.build(
                new FinanceOrderReconciliationScan(
                        List.of(),
                        List.of(new FinanceOrderReconciliationOrphanScan(orphanInbound, Set.of("ORPHAN_BILL"), book.getBookId()))));
        assertThat(reports).hasSize(1);
        assertThat(reports.get(0).getAccountIds()).containsExactly(502L);

        // 4. FileUploadUtils originalFilename 为 null 但 Content-Type 为 image/png 时不抛 NPE
        MockMultipartFile namelessPng = new MockMultipartFile("file", null, "image/png", new byte[]{1, 2, 3, 4});
        String savedUrl = FileUploadUtils.upload(Constants.UploadSubDir.UPLOAD_PATH, namelessPng);
        assertThat(savedUrl).endsWith(".png");

        // 5. 仓储 listByIds 传入含 null 元素的集合时自动过滤不抛 SQL 异常
        assertThat(fortuneAccountRepo.listByIds(Arrays.asList((Long) null))).isEmpty();
    }

    private FortuneRecurringBillRuleEntity buildActiveRule(Long ruleId) {
        FortuneRecurringBillRuleEntity rule = new FortuneRecurringBillRuleEntity();
        rule.setRuleId(ruleId);
        rule.setBookId(1L);
        rule.setRuleName("R9-规则-" + ruleId);
        rule.setCronExpression("0 0 8 * * ?");
        rule.setStartDate(LocalDate.now().minusDays(1));
        rule.setEnable(Boolean.TRUE);
        rule.setDeleted(Boolean.FALSE);
        return rule;
    }
}
