package com.fortuneboot.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.RecoveryStrategyEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand;
import com.fortuneboot.domain.command.user.AddUserCommand;
import com.fortuneboot.domain.common.command.BulkOperationCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillLogEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneCurrencyQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.infrastructure.cache.mem.InMemoryCacheTemplate;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillLogRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneCurrencyService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillRecoveryService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillScheduleService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.system.UserApplicationService;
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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("第六轮全仓零锚定审计 P1/P2 缺陷修复回归测试套件")
class FortuneRound6AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneUserGroupRelationService fortuneUserGroupRelationService;
    @Autowired
    private FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneCurrencyService fortuneCurrencyService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillExecutor fortuneRecurringBillExecutor;
    @Autowired
    private FortuneRecurringBillRecoveryService fortuneRecurringBillRecoveryService;
    @Autowired
    private FortuneRecurringBillScheduleService fortuneRecurringBillScheduleService;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillLogRepo fortuneRecurringBillLogRepo;
    @Autowired
    private FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    @Autowired
    private UserApplicationService userApplicationService;
    @Autowired
    private SysUserRepo sysUserRepo;
    @Autowired
    private Scheduler scheduler;
    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        loginAs(1L, "admin", true);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(Long userId, String username, boolean isAdmin) {
        SystemLoginUser user = new SystemLoginUser();
        user.setUserId(userId);
        user.setUsername(username);
        user.setIsAdmin(isAdmin);
        user.setRoleInfo(RoleInfo.EMPTY_ROLE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, new ArrayList<>()));
    }

    @Test
    @DisplayName("P1-1：removeGroupUser 在锁内重验操作者实时 OWNER 身份与剩余 OWNER 数量，且 getByUserId 严格按 groupId 升序返回")
    void p1_1_removeGroupUserChecksLiveOwnerUnderGroupLockAndOrdersUserGroupsAscending() {
        SysUserEntity ownerB = createNormalUser("r6_owner_b_" + System.nanoTime());
        SysUserEntity actorC = createNormalUser("r6_actor_c_" + System.nanoTime());

        FortuneGroupVo g1 = createTestGroup("R6-P11共享组1");
        FortuneGroupVo g2 = createTestGroup("R6-P11共享组2");

        inviteToGroup(g1.getGroupId(), ownerB.getUsername(), RoleTypeEnum.OWNER);
        inviteToGroup(g1.getGroupId(), actorC.getUsername(), RoleTypeEnum.ACTOR);
        inviteToGroup(g2.getGroupId(), ownerB.getUsername(), RoleTypeEnum.ACTOR);

        // 验证 getByUserId 严格按 groupId 升序返回，保障多分组清理锁序一致
        List<FortuneUserGroupRelationEntity> bRelations = fortuneUserGroupRelationRepo.getByUserId(ownerB.getUserId());
        assertThat(bRelations).extracting(FortuneUserGroupRelationEntity::getGroupId).isSorted();

        FortuneUserGroupRelationEntity adminRel = fortuneUserGroupRelationRepo.getByGroupAndUser(g1.getGroupId(), 1L);
        FortuneUserGroupRelationEntity ownerBRel = fortuneUserGroupRelationRepo.getByGroupAndUser(g1.getGroupId(), ownerB.getUserId());

        // 模拟双 OWNER 并发互踢：ownerB 通过外层 @PreAuthorize 后、进入 removeGroupUser 锁前已被降权/踢出
        fortuneUserGroupRelationRepo.removeById(ownerBRel.getUserGroupRelationId());
        loginAs(ownerB.getUserId(), ownerB.getUsername(), false);

        assertThatThrownBy(() -> fortuneUserGroupRelationService.removeGroupUser(adminRel.getUserGroupRelationId()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);

        // admin 仍作为唯一 OWNER 存活，不会产生无主幽灵分组
        FortuneUserGroupRelationEntity survivingAdmin = fortuneUserGroupRelationRepo.getByGroupAndUser(g1.getGroupId(), 1L);
        assertThat(survivingAdmin).isNotNull();
        assertThat(survivingAdmin.getRoleType()).isEqualTo(RoleTypeEnum.OWNER.getValue());

        // 验证管理员删除唯一 OWNER 用户时自动将 OWNER 移交给剩余成员 actorC
        loginAs(1L, "admin", true);
        FortuneGroupVo g3 = createTestGroup("R6-P11移交组");
        SysUserEntity soleOwner = createNormalUser("r6_sole_owner_" + System.nanoTime());
        inviteToGroup(g3.getGroupId(), soleOwner.getUsername(), RoleTypeEnum.OWNER);
        inviteToGroup(g3.getGroupId(), actorC.getUsername(), RoleTypeEnum.VISITOR);
        // 移除 admin 自身在 g3 的关系，使 soleOwner 成为唯一 OWNER
        FortuneUserGroupRelationEntity adminG3 = fortuneUserGroupRelationRepo.getByGroupAndUser(g3.getGroupId(), 1L);
        loginAs(soleOwner.getUserId(), soleOwner.getUsername(), false);
        fortuneUserGroupRelationService.removeGroupUser(adminG3.getUserGroupRelationId());

        loginAs(1L, "admin", true);
        BulkOperationCommand<Long> delCmd = new BulkOperationCommand<>(List.of(soleOwner.getUserId()));
        SystemLoginUser adminOperator = new SystemLoginUser();
        adminOperator.setUserId(1L);
        adminOperator.setIsAdmin(true);
        adminOperator.setRoleInfo(RoleInfo.EMPTY_ROLE);
        userApplicationService.deleteUsers(adminOperator, delCmd);

        FortuneUserGroupRelationEntity promotedC = fortuneUserGroupRelationRepo.getByGroupAndUser(g3.getGroupId(), actorC.getUserId());
        assertThat(promotedC).isNotNull();
        assertThat(promotedC.getRoleType()).isEqualTo(RoleTypeEnum.OWNER.getValue());
    }

    @Test
    @DisplayName("P1-2 & P1-3：saveLoginUser 落库失败拒绝写入幽灵内存会话；并发吊销与事务提交前驱逐绝不被慢读/续期复活")
    void p1_2_and_p1_3_cacheServicePreventsPhantomSessionAndConcurrentResurrection() {
        SysLoginTokenRepo mockTokenRepo = mock(SysLoginTokenRepo.class);
        CacheService localCacheService = new CacheService(mockTokenRepo);
        localCacheService.init();

        SystemLoginUser loginUser = new SystemLoginUser(99L, false, "phantom_test", "pwd", RoleInfo.EMPTY_ROLE);

        // 1. P1-2：DB 写入异常时抛出异常且内存缓存绝不残留幽灵 Token
        doThrow(new RuntimeException("SQLITE_BUSY")).when(mockTokenRepo).save(any());
        assertThatThrownBy(() -> localCacheService.saveLoginUser("tok-phantom", loginUser))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Internal.DB_INTERNAL_ERROR);
        verify(mockTokenRepo).save(any());
        assertThat(localCacheService.loginUserCache.getObjectOnlyInCacheById("tok-phantom")).isNull();

        // 2. P1-3a：refreshLoginUser 执行 DB update 期间并发发生 removeLoginUser，旧会话绝不被写回内存复活
        SysLoginTokenRepo raceTokenRepo = mock(SysLoginTokenRepo.class);
        CacheService raceCacheService = new CacheService(raceTokenRepo);
        raceCacheService.init();
        raceCacheService.loginUserCache.set("tok-race", loginUser);

        AtomicBoolean updateInvoked = new AtomicBoolean(false);
        doAnswer(invocation -> {
            updateInvoked.set(true);
            // 模拟线程 B 在线程 A 完成 DB update 的瞬间执行登出/封禁
            raceCacheService.removeLoginUser("tok-race");
            return true;
        }).when(raceTokenRepo).update(nullable(SysLoginTokenEntity.class), any());

        raceCacheService.refreshLoginUser("tok-race", loginUser);
        assertThat(updateInvoked.get()).isTrue();
        assertThat(raceCacheService.loginUserCache.getObjectOnlyInCacheById("tok-race")).isNull();

        // 3. P1-3b：InMemoryCacheTemplate 回源慢读期间发生 delete(id)，以及事务未提交前并发读回填，提交后均保持干净驱逐
        AtomicReference<InMemoryCacheTemplate<String>> ref = new AtomicReference<>();
        InMemoryCacheTemplate<String> template = new InMemoryCacheTemplate<>("test_ep:", 60, TimeUnit.MINUTES) {
            @Override
            public String getObjectFromDb(Object id) {
                if ("slow-key".equals(id)) {
                    // 模拟回源 IO 期间并发写线程执行了 delete
                    ref.get().delete("slow-key");
                }
                return "stale-db-value";
            }
        };
        ref.set(template);

        assertThat(template.getObjectById("slow-key")).isEqualTo("stale-db-value");
        assertThat(template.getObjectOnlyInCacheById("slow-key")).isNull();

        // 模拟活跃写事务中 delete 后、提交前有另一连接把旧值塞入缓存，事务提交瞬间 afterCommit 自动二次驱逐
        transactionTemplate.executeWithoutResult(status -> {
            template.set("tx-key", "old-before-tx");
            template.delete("tx-key");
            // 模拟事务提交前另一请求读到未提交前的旧快照并写入缓存
            template.set("tx-key", "resurrected-before-commit");
            assertThat(template.getObjectOnlyInCacheById("tx-key")).isEqualTo("resurrected-before-commit");
        });
        assertThat(template.getObjectOnlyInCacheById("tx-key")).isNull();
    }

    @Test
    @DisplayName("P1-4：周期记账占槽后命中结束日期或未到开始日期回退分支时，完整还原 last_executed_time，不吞噬正常周期")
    void p1_4_recurringExecutorRollbackRestoresPreviousLastExecutedTime() {
        FortuneGroupVo group = createTestGroup("R6-P14占槽回退组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "回退测试卡", new BigDecimal("1000.00"), new BigDecimal("1000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "回退测试卡");
        FortuneCategoryModel cat = addCategory(bookId, "水电", CategoryTypeEnum.EXPENSE);

        FortuneRecurringBillRuleAddCommand addCmd = buildRecurringCommand(
                bookId, acc.getAccountId(), cat.getCategoryId(), "超期回退规则",
                "0 0 8 * * ?", RecoveryStrategyEnum.FULL_RECOVERY.getValue(), null);
        addCmd.setEndDate(LocalDate.now().plusDays(5));
        fortuneRecurringBillService.addNewRule(addCmd);

        FortuneRecurringBillRuleEntity rule = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                                .eq(FortuneRecurringBillRuleEntity::getRuleName, "超期回退规则"))
                .getFirst();

        LocalDateTime priorExecuted = LocalDateTime.now().minusDays(3).withHour(8).withMinute(0).withSecond(0).withNano(0);
        // 1. 模拟规则运行一段时间后自然跨过 endDate：触发点命中 checkOverEndDate 回退分支
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getEndDate, LocalDate.now().minusDays(2))
                .set(FortuneRecurringBillRuleEntity::getExecutedCount, 5L)
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, priorExecuted));

        LocalDateTime overEndTrigger = LocalDateTime.now().withHour(8).withMinute(0).withSecond(0).withNano(0);
        Long billId = fortuneRecurringBillExecutor.executeRecurringBill(rule.getRuleId(), overEndTrigger);
        assertThat(billId).isNull();

        FortuneRecurringBillRuleEntity afterOverEnd = fortuneRecurringBillRuleRepo.getById(rule.getRuleId());
        assertThat(afterOverEnd.getEnable()).isFalse();
        assertThat(afterOverEnd.getExecutedCount()).isEqualTo(5L);
        assertThat(afterOverEnd.getLastExecutedTime()).isEqualTo(priorExecuted);

        // 2. 模拟用户在后台将 startDate 推迟到未来：在途 Quartz 触发命中 checkBeforeStartDate 回退分支，同样还原 last_executed_time
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.TRUE)
                .set(FortuneRecurringBillRuleEntity::getStartDate, LocalDate.now().plusDays(5))
                .set(FortuneRecurringBillRuleEntity::getEndDate, LocalDate.now().plusDays(30)));

        Long beforeStartBillId = fortuneRecurringBillExecutor.executeRecurringBill(rule.getRuleId(), overEndTrigger);
        assertThat(beforeStartBillId).isNull();

        FortuneRecurringBillRuleEntity afterBeforeStart = fortuneRecurringBillRuleRepo.getById(rule.getRuleId());
        assertThat(afterBeforeStart.getEnable()).isTrue();
        assertThat(afterBeforeStart.getExecutedCount()).isEqualTo(5L);
        assertThat(afterBeforeStart.getLastExecutedTime()).isEqualTo(priorExecuted);
    }

    @Test
    @DisplayName("P1-5：零流水但已被周期规则引用的账户禁止修改币种；Quartz afterCommit 按 DB 最新落库状态幂等收敛")
    void p1_5_accountCurrencyModifyHonorsRecurringGuardAndScheduleAfterCommitReloadsDb() throws Exception {
        FortuneGroupVo group = createTestGroup("R6-P15引用与调度组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "零流水周期卡", BigDecimal.ZERO, BigDecimal.ZERO));
        FortuneAccountEntity acc = findAccountByName(groupId, "零流水周期卡");
        FortuneCategoryModel cat = addCategory(bookId, "云服务", CategoryTypeEnum.EXPENSE);

        FortuneRecurringBillRuleAddCommand addCmd = buildRecurringCommand(
                bookId, acc.getAccountId(), cat.getCategoryId(), "绑定账户币种规则",
                "0 0 10 * * ?", RecoveryStrategyEnum.NO_RECOVERY.getValue(), null);
        fortuneRecurringBillService.addNewRule(addCmd);

        // 1. 账户虽无历史账单，但已被周期规则引用，严禁篡改币种
        FortuneAccountModifyCommand modAcc = new FortuneAccountModifyCommand();
        modAcc.setGroupId(groupId);
        modAcc.setAccountId(acc.getAccountId());
        modAcc.setAccountName("零流水周期卡");
        modAcc.setAccountType(AccountTypeEnum.CURRENT.getValue());
        modAcc.setCurrencyCode("USD");
        modAcc.setCanExpense(Boolean.TRUE);
        modAcc.setCanIncome(Boolean.TRUE);
        modAcc.setCanTransferOut(Boolean.TRUE);
        modAcc.setCanTransferIn(Boolean.TRUE);
        modAcc.setInclude(Boolean.TRUE);
        modAcc.setEnable(Boolean.TRUE);

        assertThatThrownBy(() -> fortuneAccountService.modify(modAcc))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE);

        // 2. 模拟事务内注册了 scheduleJob(enabledSnapshot)，但提交瞬间 DB 最新状态已变为 enable=false：afterCommit 必须以 DB 最新状态为准卸载 Job
        FortuneRecurringBillRuleEntity rule = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                                .eq(FortuneRecurringBillRuleEntity::getRuleName, "绑定账户币种规则"))
                .getFirst();
        JobKey jobKey = new JobKey("RecurringBill_" + rule.getRuleId(), "RecurringBillGroup");
        assertThat(scheduler.checkExists(jobKey)).isTrue();

        FortuneRecurringBillRuleModel staleEnabledSnapshot = fortuneRecurringBillRuleFactory.loadById(rule.getRuleId());
        transactionTemplate.executeWithoutResult(status -> {
            fortuneRecurringBillScheduleService.scheduleJob(staleEnabledSnapshot);
            fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                    .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                    .set(FortuneRecurringBillRuleEntity::getEnable, Boolean.FALSE));
        });
        assertThat(scheduler.checkExists(jobKey)).isFalse();
    }

    @Test
    @DisplayName("P1-6：停用/移入回收站的账本或分组在停用期静默跳过不刷 FAILURE 日志，重新启用后重启绝不追溯扣减停用期账单")
    void p1_6_reEnablingBookOrGroupAdvancesRecoveryBaselineWithoutRetroactiveDeduction() {
        FortuneGroupVo defaultGroup = createTestGroup("R6-P16默认锚点组");
        fortuneUserGroupRelationService.setDefaultGroup(defaultGroup.getGroupId());

        FortuneGroupVo group = createTestGroup("R6-P16启停组");
        Long groupId = group.getGroupId();

        // 新建非默认子账本以便测试账本停用/移入回收站
        FortuneBookAddCommand subBookCmd = new FortuneBookAddCommand();
        subBookCmd.setGroupId(groupId);
        subBookCmd.setBookName("子账本-" + System.nanoTime());
        subBookCmd.setDefaultCurrency("CNY");
        FortuneBookModel subBook = fortuneBookService.add(subBookCmd);
        Long subBookId = subBook.getBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "启停测试卡", new BigDecimal("2000.00"), new BigDecimal("2000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "启停测试卡");
        FortuneCategoryModel cat = addCategory(subBookId, "会员费", CategoryTypeEnum.EXPENSE);

        FortuneRecurringBillRuleAddCommand addCmd = buildRecurringCommand(
                subBookId, acc.getAccountId(), cat.getCategoryId(), "每日会员扣款",
                "0 0 9 * * ?", RecoveryStrategyEnum.FULL_RECOVERY.getValue(), null);
        fortuneRecurringBillService.addNewRule(addCmd);

        FortuneRecurringBillRuleEntity rule = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, subBookId))
                .getFirst();

        // 1. 停用子账本 -> 模拟停用 5 天期间定时触发：必须静默跳过、0 扣款、0 失败日志污染
        fortuneBookService.disable(subBookId);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, LocalDateTime.now().minusDays(5)));

        Long skippedWhileDisabled = fortuneRecurringBillExecutor.executeRecurringBill(
                rule.getRuleId(), LocalDateTime.now().minusDays(2).withHour(9).withMinute(0));
        assertThat(skippedWhileDisabled).isNull();
        List<FortuneRecurringBillLogEntity> logsWhileDisabled = fortuneRecurringBillLogRepo.getByRuleId(rule.getRuleId());
        assertThat(logsWhileDisabled).isEmpty();

        // 重新启用子账本 -> 模拟服务重启补偿：严禁追溯扣减停用 5 天内的历史账单
        fortuneBookService.enable(subBookId);
        fortuneRecurringBillRecoveryService.performRecovery(fortuneRecurringBillRuleFactory.loadById(rule.getRuleId()));
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("2000.00");

        // 2. 账本移入回收站 -> 移出回收站：同样推进补偿基线，重启 0 追溯扣款
        fortuneBookService.moveToRecycleBin(subBookId);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, LocalDateTime.now().minusDays(5)));
        fortuneBookService.putBack(subBookId);
        fortuneRecurringBillRecoveryService.performRecovery(fortuneRecurringBillRuleFactory.loadById(rule.getRuleId()));
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("2000.00");

        // 3. 停用整个分组 -> 重新启用分组：同样推进下属所有账本周期规则补偿基线
        fortuneGroupService.disable(groupId);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, LocalDateTime.now().minusDays(5)));
        fortuneGroupService.enable(groupId);
        fortuneRecurringBillRecoveryService.performRecovery(fortuneRecurringBillRuleFactory.loadById(rule.getRuleId()));
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("2000.00");
    }

    @Test
    @DisplayName("P2：多时间点短间隔 Cron（如 '0 5,10 0 * * ?'）在任意时刻均被拦截；币种查询支持大小写不敏感匹配")
    void p2_multiPointShortIntervalCronRejectedAndCurrencyFilterCaseInsensitive() {
        FortuneRecurringBillRuleModel ruleModel = new FortuneRecurringBillRuleModel(fortuneRecurringBillRuleRepo);
        ruleModel.setCronExpression("0 5,10 0 * * ?");
        assertThatThrownBy(ruleModel::checkCronValid)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.RECURRING_BILL_CRON_ILLEGAL);

        FortuneCurrencyQuery query = new FortuneCurrencyQuery();
        query.setBase("CNY");
        query.setTarget("usd");
        List<CurrencyTemplateBo> currencies = fortuneCurrencyService.getCurrencyTemplateBoList(query);
        assertThat(currencies).extracting(CurrencyTemplateBo::getCurrencyName).contains("USD");
    }

    private SysUserEntity createNormalUser(String username) {
        AddUserCommand cmd = new AddUserCommand();
        cmd.setUsername(username);
        cmd.setNickname(username);
        cmd.setPassword("Pass_123456");
        cmd.setRoleId(2L);
        cmd.setStatus(StatusEnum.ENABLE.getValue());
        cmd.setSource(UserSourceEnum.ADMIN_ADD.getValue());
        userApplicationService.addUser(cmd);
        return sysUserRepo.getUserByUserName(username);
    }

    private void inviteToGroup(Long groupId, String username, RoleTypeEnum role) {
        FortuneUserGroupRelationInviteCommand invite = new FortuneUserGroupRelationInviteCommand();
        invite.setGroupId(groupId);
        invite.setUsername(username);
        invite.setRoleType(role.getValue());
        fortuneUserGroupRelationService.inviteUser(invite);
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

    private FortuneAccountEntity findAccountByName(Long groupId, String name) {
        return fortuneAccountRepo.list(new LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, groupId)
                        .eq(FortuneAccountEntity::getAccountName, name))
                .getFirst();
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

    private FortuneRecurringBillRuleAddCommand buildRecurringCommand(Long bookId, Long accountId,
                                                                     Long categoryId, String ruleName,
                                                                     String cron, Integer strategy,
                                                                     Long maxRecoveryCount) {
        FortuneBillAddCommand billReq = new FortuneBillAddCommand();
        billReq.setBookId(bookId);
        billReq.setAccountId(accountId);
        billReq.setBillType(BillTypeEnum.EXPENSE.getValue());
        billReq.setTitle(ruleName + "-扣款");
        billReq.setAmount(new BigDecimal("100.00"));
        billReq.setConfirm(Boolean.TRUE);
        billReq.setInclude(Boolean.TRUE);
        billReq.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal("100.00"))));

        FortuneRecurringBillRuleAddCommand cmd = new FortuneRecurringBillRuleAddCommand();
        cmd.setBookId(bookId);
        cmd.setRuleName(ruleName);
        cmd.setCronExpression(cron);
        cmd.setEnable(Boolean.TRUE);
        cmd.setStartDate(LocalDate.now().minusDays(10));
        cmd.setRecoveryStrategy(strategy);
        cmd.setMaxRecoveryCount(maxRecoveryCount);
        cmd.setBillRequest(billReq);
        return cmd;
    }
}
