package com.fortuneboot.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderLedgerVersionEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationIssueEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.RecoveryStrategyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRelationRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationOrderScan;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationScan;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationScanner;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderSafeBackfillService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillScheduleService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("第七轮全仓零锚定审计 P1/P2 缺陷修复回归测试套件")
class FortuneRound7AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneBillRepo fortuneBillRepo;
    @Autowired
    private FortuneBillExtraRepo fortuneBillExtraRepo;
    @Autowired
    private FortuneCategoryRelationRepo fortuneCategoryRelationRepo;
    @Autowired
    private FortuneMemberRelationRepo fortuneMemberRelationRepo;
    @Autowired
    private FortuneTagRelationRepo fortuneTagRelationRepo;
    @Autowired
    private FortuneFileRepo fortuneFileRepo;
    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;
    @Autowired
    private FinanceOrderReconciliationScanner reconciliationScanner;
    @Autowired
    private FinanceOrderSafeBackfillService safeBackfillService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillScheduleService fortuneRecurringBillScheduleService;
    @Autowired
    private FortuneRecurringBillExecutor fortuneRecurringBillExecutor;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    @Autowired
    private Scheduler scheduler;
    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        SystemLoginUser user = new SystemLoginUser(1L, true, "admin", "pwd", RoleInfo.EMPTY_ROLE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, new ArrayList<>()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("P1-1 & P2-1：FinanceOrderSafeBackfillService 在锁内重扫单据最新流水且仅定向更新账本字段；UNKNOWN_BILL_TYPE 诊断精准识别非法流水类型")
    void p1_1_and_p2_1_safeBackfillRescansUnderLockWithoutOverwritingConcurrentBillEdits() {
        FortuneGroupVo group = createTestGroup("R7-P11对账组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "报销对账卡", new BigDecimal("5000.00"), new BigDecimal("5000.00")));
        FortuneAccountEntity acc = fortuneAccountRepo.list(new LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, groupId)
                        .eq(FortuneAccountEntity::getAccountName, "报销对账卡"))
                .getFirst();

        // 构造待对账的历史 1 型报销单与 7 型垫付流水
        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(bookId);
        order.setTitle("历史差旅报销");
        order.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        order.setStatus(FinanceOrderStatusEnum.USING.getValue());
        order.setCurrencyCode("CNY");
        order.setVersion(0L);
        order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.REVIEW_REQUIRED.getValue());
        fortuneFinanceOrderRepo.save(order);

        FortuneBillEntity claimBill = new FortuneBillEntity();
        claimBill.setBookId(bookId);
        claimBill.setOrderId(order.getOrderId());
        claimBill.setAccountId(acc.getAccountId());
        claimBill.setTitle("旧标题-机票");
        claimBill.setBillType(BillTypeEnum.ADVANCE.getValue());
        claimBill.setAmount(new BigDecimal("100.00"));
        claimBill.setConvertedAmount(new BigDecimal("100.00"));
        claimBill.setBookConvertedAmount(new BigDecimal("100.00"));
        claimBill.setTradeTime(LocalDateTime.now().minusDays(1).withNano(0));
        claimBill.setConfirm(Boolean.TRUE);
        claimBill.setInclude(Boolean.TRUE);
        claimBill.setRecycleBin(Boolean.FALSE);
        claimBill.setOrderLedgerVersion(FinanceOrderLedgerVersionEnum.LEGACY.getValue());
        fortuneBillRepo.save(claimBill);

        // 1. 事务外执行预扫描（快照 outAmount=100.00，bill.title="旧标题-机票"）
        FinanceOrderReconciliationScan staleScan = reconciliationScanner.scan(bookId);
        FinanceOrderReconciliationOrderScan staleOrderScan = staleScan.orders().stream()
                .filter(s -> s.getOrder().getOrderId().equals(order.getOrderId()))
                .findFirst().orElseThrow();
        assertThat(staleOrderScan.isSafe()).isTrue();

        // 2. 模拟进入 backfill 锁之前，流水金额与标题被并发更新（不递增 order.version）
        fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                .eq(FortuneBillEntity::getBillId, claimBill.getBillId())
                .set(FortuneBillEntity::getAmount, new BigDecimal("260.00"))
                .set(FortuneBillEntity::getConvertedAmount, new BigDecimal("260.00"))
                .set(FortuneBillEntity::getBookConvertedAmount, new BigDecimal("260.00"))
                .set(FortuneBillEntity::getTitle, "并发更新后新标题-高铁+机票"));

        Long preGroupId = safeBackfillService.resolveGroupIdBeforeTransaction(staleOrderScan);
        transactionTemplate.executeWithoutResult(status -> safeBackfillService.backfill(staleOrderScan, preGroupId));

        FortuneFinanceOrderEntity updatedOrder = fortuneFinanceOrderRepo.getById(order.getOrderId());
        FortuneBillEntity updatedBill = fortuneBillRepo.getById(claimBill.getBillId());
        assertThat(updatedOrder.getReconciliationStatus()).isEqualTo(FinanceOrderReconciliationStatusEnum.READY.getValue());
        // 单据汇总必须是锁内重扫后的最新 260.00，而非陈旧预扫描的 100.00
        assertThat(updatedOrder.getOutAmount()).isEqualByComparingTo("260.00");
        // 流水标题与最新金额绝不被陈旧扫描实体覆盖
        assertThat(updatedBill.getTitle()).isEqualTo("并发更新后新标题-高铁+机票");
        assertThat(updatedBill.getAmount()).isEqualByComparingTo("260.00");
        assertThat(updatedBill.getOrderLedgerVersion()).isEqualTo(FinanceOrderLedgerVersionEnum.CURRENT.getValue());

        // 3. 验证锁外安全、锁前并发变为不安全（且诊断码精准标注 UNKNOWN_BILL_TYPE）时，backfill 拒绝回写
        FortuneFinanceOrderEntity unsafeOrder = new FortuneFinanceOrderEntity();
        unsafeOrder.setBookId(bookId);
        unsafeOrder.setTitle("并发变脏单据");
        unsafeOrder.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        unsafeOrder.setStatus(FinanceOrderStatusEnum.USING.getValue());
        unsafeOrder.setCurrencyCode("CNY");
        unsafeOrder.setVersion(0L);
        unsafeOrder.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.REVIEW_REQUIRED.getValue());
        fortuneFinanceOrderRepo.save(unsafeOrder);

        FinanceOrderReconciliationOrderScan initiallyEmptySafe = reconciliationScanner.scanSingleOrder(bookId, unsafeOrder.getOrderId());
        assertThat(initiallyEmptySafe.isSafe()).isTrue();

        FortuneBillEntity badTypeBill = new FortuneBillEntity();
        badTypeBill.setBookId(bookId);
        badTypeBill.setOrderId(unsafeOrder.getOrderId());
        badTypeBill.setAccountId(acc.getAccountId());
        badTypeBill.setTitle("非法类型流水");
        badTypeBill.setBillType(999);
        badTypeBill.setOrderComponent("PRINCIPAL");
        badTypeBill.setOrderLedgerVersion(FinanceOrderLedgerVersionEnum.CURRENT.getValue());
        badTypeBill.setAmount(new BigDecimal("50.00"));
        badTypeBill.setTradeTime(LocalDateTime.now().withNano(0));
        badTypeBill.setConfirm(Boolean.TRUE);
        badTypeBill.setInclude(Boolean.TRUE);
        badTypeBill.setRecycleBin(Boolean.FALSE);
        fortuneBillRepo.save(badTypeBill);

        FinanceOrderReconciliationOrderScan badScan = reconciliationScanner.scanSingleOrder(bookId, unsafeOrder.getOrderId());
        assertThat(badScan.getIssueCodes()).contains(FinanceOrderReconciliationIssueEnum.UNKNOWN_BILL_TYPE.name());
        assertThat(badScan.getIssueCodes()).doesNotContain(FinanceOrderReconciliationIssueEnum.UNKNOWN_COMPONENT.name());

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(
                status -> safeBackfillService.backfill(initiallyEmptySafe, groupId)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_RECONCILIATION_REQUIRED);
    }

    @Test
    @DisplayName("P1-2：CacheService.saveLoginUser 在 DB 落库与写内存间隙遭遇并发踢下线时，拒绝向内存写回已吊销的孤立会话")
    void p1_2_saveLoginUserHonorsInvalidationEpochAgainstConcurrentRevocation() {
        SysLoginTokenRepo mockRepo = mock(SysLoginTokenRepo.class);
        CacheService localCache = new CacheService(mockRepo);
        localCache.init();

        SystemLoginUser user = new SystemLoginUser(77L, false, "race_login_user", "pwd", RoleInfo.EMPTY_ROLE);
        when(mockRepo.listTokenKeysByUserId(77L)).thenReturn(List.of("tok-login-race"));

        doAnswer(invocation -> {
            // 模拟 T1 刚完成 loginTokenRepo.save(entity)，暂停在写内存前，管理员 T2 并发禁用该用户并吊销其所有会话
            localCache.removeLoginUserByUserId(77L);
            return true;
        }).when(mockRepo).save(any(SysLoginTokenEntity.class));

        localCache.saveLoginUser("tok-login-race", user);

        // 并发吊销已递增失效代数，saveLoginUser 绝不能把已从 DB 删掉的 tok-login-race 重新塞回内存缓存
        assertThat(localCache.loginUserCache.getObjectOnlyInCacheById("tok-login-race")).isNull();
    }

    @Test
    @DisplayName("P1-3：5 个关联与附件仓储的批量 IN 查询对超 1200 个 ID 自动按 500 分片查询并完整合并结果")
    void p1_3_repositoryBatchInQueriesChunkOver1200IdsCleanly() {
        List<Long> largeIds = new ArrayList<>(1205);
        for (long i = 1; i <= 1205; i++) {
            largeIds.add(900_000L + i);
        }

        FortuneBillExtraEntity extraFirst = new FortuneBillExtraEntity();
        extraFirst.setBillId(largeIds.getFirst());
        extraFirst.setExtraType(1);
        extraFirst.setAmount(new BigDecimal("1.00"));
        extraFirst.setAccountSide(1);
        fortuneBillExtraRepo.save(extraFirst);

        FortuneBillExtraEntity extraLast = new FortuneBillExtraEntity();
        extraLast.setBillId(largeIds.getLast());
        extraLast.setExtraType(1);
        extraLast.setAmount(new BigDecimal("2.00"));
        extraLast.setAccountSide(1);
        fortuneBillExtraRepo.save(extraLast);

        FortuneCategoryRelationEntity catRel = new FortuneCategoryRelationEntity();
        catRel.setBillId(largeIds.getLast());
        catRel.setCategoryId(1L);
        catRel.setAmount(new BigDecimal("10.00"));
        fortuneCategoryRelationRepo.save(catRel);

        FortuneMemberRelationEntity memRel = new FortuneMemberRelationEntity();
        memRel.setBillId(largeIds.getLast());
        memRel.setMemberId(1L);
        fortuneMemberRelationRepo.save(memRel);

        FortuneTagRelationEntity tagRel = new FortuneTagRelationEntity();
        tagRel.setBillId(largeIds.getLast());
        tagRel.setTagId(1L);
        fortuneTagRelationRepo.save(tagRel);

        FortuneFileEntity billFile = new FortuneFileEntity();
        billFile.setBillId(largeIds.getLast());
        billFile.setOriginalName("receipt.png");
        billFile.setContentType("image/png");
        billFile.setFileData(new byte[]{1, 2, 3});
        billFile.setSize(3L);
        fortuneFileRepo.save(billFile);

        Map<Long, List<FortuneBillExtraEntity>> extras = fortuneBillExtraRepo.getByBillIdList(largeIds);
        assertThat(extras).containsKeys(largeIds.getFirst(), largeIds.getLast());

        assertThat(fortuneCategoryRelationRepo.getByBillIdList(largeIds)).containsKey(largeIds.getLast());
        assertThat(fortuneMemberRelationRepo.getByBillIdList(largeIds)).containsKey(largeIds.getLast());
        assertThat(fortuneTagRelationRepo.getByBillIdList(largeIds)).containsKey(largeIds.getLast());

        Set<Long> billsWithFiles = fortuneFileRepo.findBillIdsWithFiles(largeIds);
        assertThat(billsWithFiles).contains(largeIds.getLast());
    }

    @Test
    @DisplayName("P2-2：非事务上下文调用 scheduleJob(staleEnabledSnapshot) 时回读 DB 最新状态，绝不复活已停用/已删除的 Quartz 触发器")
    void p2_2_nonTransactionalScheduleJobReloadsAuthoritativeDbState() throws Exception {
        FortuneGroupVo group = createTestGroup("R7-P22非事务调度组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "调度收敛卡", new BigDecimal("1000.00"), new BigDecimal("1000.00")));
        FortuneAccountEntity acc = fortuneAccountRepo.list(new LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, groupId))
                .getFirst();
        FortuneCategoryModel cat = addCategory(bookId, "宽带", CategoryTypeEnum.EXPENSE);

        FortuneBillAddCommand billReq = new FortuneBillAddCommand();
        billReq.setBookId(bookId);
        billReq.setAccountId(acc.getAccountId());
        billReq.setBillType(BillTypeEnum.EXPENSE.getValue());
        billReq.setTitle("宽带扣费");
        billReq.setAmount(new BigDecimal("80.00"));
        billReq.setConfirm(Boolean.TRUE);
        billReq.setInclude(Boolean.TRUE);
        billReq.setCategoryAmountPair(List.of(new CategoryAmountDTO(cat.getCategoryId(), new BigDecimal("80.00"))));

        FortuneRecurringBillRuleAddCommand addCmd = new FortuneRecurringBillRuleAddCommand();
        addCmd.setBookId(bookId);
        addCmd.setRuleName("启动并发停用规则");
        addCmd.setCronExpression("0 0 11 * * ?");
        addCmd.setEnable(Boolean.TRUE);
        addCmd.setStartDate(LocalDate.now().minusDays(2));
        addCmd.setRecoveryStrategy(RecoveryStrategyEnum.NO_RECOVERY.getValue());
        addCmd.setBillRequest(billReq);
        fortuneRecurringBillService.addNewRule(addCmd);

        FortuneRecurringBillRuleEntity entity = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, bookId))
                .getFirst();
        FortuneRecurringBillRuleModel staleEnabledSnapshot = fortuneRecurringBillRuleFactory.loadById(entity.getRuleId());
        JobKey jobKey = new JobKey("RecurringBill_" + entity.getRuleId(), "RecurringBillGroup");
        assertThat(scheduler.checkExists(jobKey)).isTrue();

        // 模拟 @Async initRecurringBills 读取了 staleEnabledSnapshot 后，用户在 HTTP 线程停用了该规则并提交
        fortuneRecurringBillService.disableRule(bookId, entity.getRuleId());
        assertThat(scheduler.checkExists(jobKey)).isFalse();

        // 模拟 @Async 非事务线程随后执行 scheduleJob(staleEnabledSnapshot)：必须以 DB enable=false 为准保持卸载状态
        fortuneRecurringBillScheduleService.scheduleJob(staleEnabledSnapshot);
        assertThat(scheduler.checkExists(jobKey)).isFalse();
    }

    private FortuneGroupVo createTestGroup(String prefix) {
        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName(prefix + "-" + System.nanoTime());
        gCmd.setDefaultCurrency("CNY");
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);
        return fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> g.getGroupName().equals(gCmd.getGroupName()))
                .findFirst().orElseThrow();
    }

    private FortuneAccountAddCommand buildAccountAddCmd(Long groupId, String name,
                                                        BigDecimal balance, BigDecimal initialBalance) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode("CNY");
        cmd.setBalance(balance);
        cmd.setInitialBalance(initialBalance);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        return cmd;
    }

    private FortuneCategoryModel addCategory(Long bookId, String name, CategoryTypeEnum type) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type.getValue());
        cmd.setParentId(-1L);
        cmd.setEnable(Boolean.TRUE);
        return fortuneCategoryService.add(cmd);
    }
}
