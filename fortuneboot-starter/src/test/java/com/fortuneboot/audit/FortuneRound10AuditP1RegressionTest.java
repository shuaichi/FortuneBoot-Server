package com.fortuneboot.audit;

import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.user.DeleteAccountCommand;
import com.fortuneboot.domain.common.command.BulkOperationCommand;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderAuditEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.entity.system.SysNoticeEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.include.BillStatisticsVo;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderAuditRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRelationRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.repository.system.SysNoticeRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneMemberService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import com.fortuneboot.service.fortune.order.FinanceOrderReconciliationService;
import com.fortuneboot.service.login.TokenService;
import com.fortuneboot.service.system.NoticeApplicationService;
import com.fortuneboot.service.system.UserApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Round-10 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound10AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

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
    private FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    @Autowired
    private FortuneUserGroupRelationService fortuneUserGroupRelationService;

    @Autowired
    private FortuneMemberService fortuneMemberService;

    @Autowired
    private FortuneMemberRepo fortuneMemberRepo;

    @Autowired
    private FortuneMemberRelationRepo fortuneMemberRelationRepo;

    @Autowired
    private FortuneCategoryService fortuneCategoryService;

    @Autowired
    private FortuneCategoryRelationRepo fortuneCategoryRelationRepo;

    @Autowired
    private FortuneTagService fortuneTagService;

    @Autowired
    private FortuneTagRelationRepo fortuneTagRelationRepo;

    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;

    @Autowired
    private FortuneFinanceOrderAuditRepo fortuneFinanceOrderAuditRepo;

    @Autowired
    private FinanceOrderReconciliationService financeOrderReconciliationService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private NoticeApplicationService noticeApplicationService;

    @Autowired
    private SysNoticeRepo sysNoticeRepo;

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private UserApplicationService userApplicationService;

    @Test
    @DisplayName("P1-1：全量快照重算期间若新发现分组 groupId 小于已锁最大 groupId，必须自动回滚并以严格升序锁序列重试，绝不逆序加锁")
    void p1_1_rebuildDailySnapshotsEnforcesStrictlyAscendingGroupLockOrderViaRetry() {
        LocalDate today = LocalDate.of(2026, 12, 21);

        FortuneGroupEntity lowerGroup = new FortuneGroupEntity();
        lowerGroup.setGroupName("R10-低序号分组");
        lowerGroup.setDefaultCurrency("CNY");
        lowerGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(lowerGroup);

        FortuneGroupEntity higherGroup = new FortuneGroupEntity();
        higherGroup.setGroupName("R10-高序号分组");
        higherGroup.setDefaultCurrency("CNY");
        higherGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(higherGroup);

        assertThat(lowerGroup.getGroupId()).isLessThan(higherGroup.getGroupId());

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(lowerGroup.getGroupId());
        book.setBookName("R10-低序号账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity account = new FortuneAccountEntity();
        account.setGroupId(lowerGroup.getGroupId());
        account.setAccountName("R10-低序号账户");
        account.setAccountType(AccountTypeEnum.CURRENT.getValue());
        account.setCurrencyCode("CNY");
        account.setBalance(new BigDecimal("320.00"));
        account.setInclude(Boolean.TRUE);
        account.setEnable(Boolean.TRUE);
        account.setRecycleBin(Boolean.FALSE);
        fortuneAccountRepo.save(account);

        AtomicInteger listCalls = new AtomicInteger(0);
        List<List<Long>> perTransactionLockHistory = new ArrayList<>();
        ThreadLocal<List<Long>> currentTxLocks = ThreadLocal.withInitial(ArrayList::new);

        FortuneGroupRepo interceptingGroupRepo = (FortuneGroupRepo) Proxy.newProxyInstance(
                FortuneGroupRepo.class.getClassLoader(),
                new Class<?>[]{FortuneGroupRepo.class},
                (proxy, method, args) -> {
                    try {
                        if ("list".equals(method.getName()) && (args == null || args.length == 0)) {
                            @SuppressWarnings("unchecked")
                            List<FortuneGroupEntity> all = (List<FortuneGroupEntity>) method.invoke(fortuneGroupRepo, args);
                            int call = listCalls.incrementAndGet();
                            if (call == 1) {
                                // 模拟事务外 preGroupIds 预读时尚未看见 lowerGroup，只看见 higherGroup
                                currentTxLocks.set(new ArrayList<>());
                                return all.stream()
                                        .filter(g -> !g.getGroupId().equals(lowerGroup.getGroupId()))
                                        .toList();
                            }
                            perTransactionLockHistory.add(new ArrayList<>(currentTxLocks.get()));
                            currentTxLocks.set(new ArrayList<>());
                            return all;
                        }
                        if ("lockGroup".equals(method.getName()) && args != null && args.length == 1) {
                            Long gid = (Long) args[0];
                            List<Long> locks = currentTxLocks.get();
                            if (!locks.isEmpty()) {
                                // 断言同一事务内任意两次 lockGroup 调用必须严格单调递增！
                                assertThat(gid).isGreaterThan(locks.get(locks.size() - 1));
                            }
                            locks.add(gid);
                        }
                        return method.invoke(fortuneGroupRepo, args);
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

        // 第 1 轮仅锁了 higherGroup 并触发回滚重试；第 2 轮严格按 lowerGroup -> higherGroup 升序加锁
        assertThat(perTransactionLockHistory).hasSize(2);
        assertThat(perTransactionLockHistory.get(1)).containsSubsequence(lowerGroup.getGroupId(), higherGroup.getGroupId());

        List<FortuneBalanceSnapshotEntity> snapshots = fortuneBalanceSnapshotRepo.lambdaQuery()
                .eq(FortuneBalanceSnapshotEntity::getAccountId, account.getAccountId())
                .eq(FortuneBalanceSnapshotEntity::getSnapshotDate, today)
                .list();
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getBalance()).isEqualByComparingTo("320.00");
    }

    @Test
    @DisplayName("P1-2：removeGroupUser 默认分组回退发现未预锁的低序号分组时自动回滚并升序重锁，绝不中途逆序补锁")
    void p1_2_removeGroupUserFallbackEnforcesAscendingGroupLockOrder() {
        FortuneGroupEntity lowFallbackGroup = new FortuneGroupEntity();
        lowFallbackGroup.setGroupName("R10-回退低序号分组");
        lowFallbackGroup.setDefaultCurrency("CNY");
        lowFallbackGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(lowFallbackGroup);

        FortuneGroupEntity highRemovedGroup = new FortuneGroupEntity();
        highRemovedGroup.setGroupName("R10-被移除高序号分组");
        highRemovedGroup.setDefaultCurrency("CNY");
        highRemovedGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(highRemovedGroup);

        long operatorUserId = 910001L;
        long targetUserId = 910002L;

        FortuneUserGroupRelationEntity opRel = new FortuneUserGroupRelationEntity();
        opRel.setUserId(operatorUserId);
        opRel.setGroupId(highRemovedGroup.getGroupId());
        opRel.setRoleType(RoleTypeEnum.OWNER.getValue());
        opRel.setDefaultGroup(Boolean.TRUE);
        fortuneUserGroupRelationRepo.save(opRel);

        FortuneUserGroupRelationEntity targetRemovedRel = new FortuneUserGroupRelationEntity();
        targetRemovedRel.setUserId(targetUserId);
        targetRemovedRel.setGroupId(highRemovedGroup.getGroupId());
        targetRemovedRel.setRoleType(RoleTypeEnum.ACTOR.getValue());
        targetRemovedRel.setDefaultGroup(Boolean.TRUE);
        fortuneUserGroupRelationRepo.save(targetRemovedRel);

        FortuneUserGroupRelationEntity targetFallbackRel = new FortuneUserGroupRelationEntity();
        targetFallbackRel.setUserId(targetUserId);
        targetFallbackRel.setGroupId(lowFallbackGroup.getGroupId());
        targetFallbackRel.setRoleType(RoleTypeEnum.OWNER.getValue());
        targetFallbackRel.setDefaultGroup(Boolean.FALSE);
        fortuneUserGroupRelationRepo.save(targetFallbackRel);

        AtomicInteger getByUserCalls = new AtomicInteger(0);
        FortuneUserGroupRelationRepo interceptingRelRepo = (FortuneUserGroupRelationRepo) Proxy.newProxyInstance(
                FortuneUserGroupRelationRepo.class.getClassLoader(),
                new Class<?>[]{FortuneUserGroupRelationRepo.class},
                (proxy, method, args) -> {
                    try {
                        if ("getByUserId".equals(method.getName())) {
                            @SuppressWarnings("unchecked")
                            List<FortuneUserGroupRelationEntity> list =
                                    (List<FortuneUserGroupRelationEntity>) method.invoke(fortuneUserGroupRelationRepo, args);
                            // 模拟第 1 次事务外预读时尚未看见 lowFallbackGroup，事务内回退时才发现 lowFallbackGroup (< highRemovedGroup)
                            if (getByUserCalls.incrementAndGet() == 1) {
                                return list.stream()
                                        .filter(r -> !r.getGroupId().equals(lowFallbackGroup.getGroupId()))
                                        .toList();
                            }
                            return list;
                        }
                        return method.invoke(fortuneUserGroupRelationRepo, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getTargetException();
                    }
                });

        SystemLoginUser operatorLogin = new SystemLoginUser(operatorUserId, false, "r10_op", "pwd", RoleInfo.EMPTY_ROLE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(operatorLogin, null, List.of()));
        Object origRelRepo = ReflectionTestUtils.getField(fortuneUserGroupRelationService, "fortuneUserGroupRelationRepo");
        ReflectionTestUtils.setField(fortuneUserGroupRelationService, "fortuneUserGroupRelationRepo", interceptingRelRepo);
        try {
            fortuneUserGroupRelationService.removeGroupUser(targetRemovedRel.getUserGroupRelationId());
        } finally {
            ReflectionTestUtils.setField(fortuneUserGroupRelationService, "fortuneUserGroupRelationRepo", origRelRepo);
            SecurityContextHolder.clearContext();
        }

        List<FortuneUserGroupRelationEntity> after = fortuneUserGroupRelationRepo.getByUserId(targetUserId);
        assertThat(after).hasSize(1);
        assertThat(after.get(0).getGroupId()).isEqualTo(lowFallbackGroup.getGroupId());
        assertThat(after.get(0).getDefaultGroup()).isTrue();
    }

    @Test
    @DisplayName("P1-3：成员、分类、标签删除在事务内持分组锁校验引用，被流水引用时严禁删除产生悬空关联")
    void p1_3_memberCategoryAndTagRemoveEnforceGroupLockedReferenceGuards() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R10-引用守卫分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R10-引用守卫账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneMemberAddCommand memberCmd = new FortuneMemberAddCommand();
        memberCmd.setBookId(book.getBookId());
        memberCmd.setMemberName("R10-成员");
        memberCmd.setEnable(Boolean.TRUE);
        fortuneMemberService.add(memberCmd);
        FortuneMemberEntity member = fortuneMemberRepo.getEnableMemberList(book.getBookId()).get(0);

        FortuneMemberRelationEntity memberRel = new FortuneMemberRelationEntity();
        memberRel.setBillId(990001L);
        memberRel.setMemberId(member.getMemberId());
        fortuneMemberRelationRepo.save(memberRel);

        assertThatThrownBy(() -> fortuneMemberService.remove(book.getBookId(), member.getMemberId()))
                .isInstanceOf(ApiException.class);

        FortuneCategoryAddCommand catCmd = new FortuneCategoryAddCommand();
        catCmd.setBookId(book.getBookId());
        catCmd.setCategoryName("R10-分类");
        catCmd.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        catCmd.setParentId(-1L);
        catCmd.setEnable(Boolean.TRUE);
        FortuneCategoryEntity category = fortuneCategoryService.add(catCmd);

        FortuneCategoryRelationEntity catRel = new FortuneCategoryRelationEntity();
        catRel.setBillId(990001L);
        catRel.setCategoryId(category.getCategoryId());
        catRel.setAmount(new BigDecimal("10.00"));
        fortuneCategoryRelationRepo.save(catRel);

        assertThatThrownBy(() -> fortuneCategoryService.remove(book.getBookId(), category.getCategoryId()))
                .isInstanceOf(ApiException.class);

        FortuneTagAddCommand tagCmd = new FortuneTagAddCommand();
        tagCmd.setBookId(book.getBookId());
        tagCmd.setTagName("R10-标签");
        tagCmd.setParentId(-1L);
        tagCmd.setEnable(Boolean.TRUE);
        FortuneTagEntity tag = fortuneTagService.add(tagCmd);

        FortuneTagRelationEntity tagRel = new FortuneTagRelationEntity();
        tagRel.setBillId(990001L);
        tagRel.setTagId(tag.getTagId());
        fortuneTagRelationRepo.save(tagRel);

        assertThatThrownBy(() -> fortuneTagService.remove(book.getBookId(), tag.getTagId()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("P1-4：CacheService.refreshLoginUser 遭遇瞬时 DB 异常时返回 false，TokenService.refreshToken 自动回退 autoRefreshCacheTime 以便下次请求重试")
    void p1_4_tokenRefreshRollsBackAutoRefreshCacheTimeWhenDbRefreshFails() {
        SysLoginTokenRepo failingRepo = mock(SysLoginTokenRepo.class);
        when(failingRepo.update(any(), any())).thenThrow(new RuntimeException("transient sqlite busy"));
        CacheService localCacheService = new CacheService(failingRepo);
        localCacheService.init();

        Object origCacheService = ReflectionTestUtils.getField(tokenService, "cacheService");
        ReflectionTestUtils.setField(tokenService, "cacheService", localCacheService);
        try {
            SystemLoginUser loginUser = new SystemLoginUser(920001L, false, "r10_tok_user", "pwd", RoleInfo.EMPTY_ROLE);
            loginUser.setCachedKey("tok-r10-transient-fail");
            Long initialRefreshTime = 1000L;
            loginUser.setAutoRefreshCacheTime(initialRefreshTime);

            // 瞬时 DB 异常既不能打断正常业务请求抛 500，也必须将 autoRefreshCacheTime 回退至原值以便下一次请求立即重试
            tokenService.refreshToken(loginUser);
            assertThat(loginUser.getAutoRefreshCacheTime()).isEqualTo(initialRefreshTime);
        } finally {
            ReflectionTestUtils.setField(tokenService, "cacheService", origCacheService);
        }
    }

    @Test
    @DisplayName("P1-5 & P2：>1100 条通知公告分片删除、对账回填 beforeJson 保留原版本号、注销非法 RSA 密文返参错误、软链接逃逸拦截与空账单统计 COALESCE")
    void p1_5_and_p2_chunkedNoticeDeleteAuditBeforeVersionRsaErrorSymlinkGuardAndEmptyStats() throws Exception {
        // 1. >1100 个公告 ID 批量删除在 SQLite 下不触发 999 变量上限
        SysNoticeEntity notice = new SysNoticeEntity();
        notice.setNoticeTitle("R10-测试公告");
        notice.setNoticeType(1);
        notice.setNoticeContent("content");
        notice.setStatus(1);
        notice.setCreatorId(1L);
        sysNoticeRepo.save(notice);

        List<Integer> noticeIds = new ArrayList<>(1150);
        noticeIds.add(notice.getNoticeId());
        for (int i = 800000; i < 801149; i++) {
            noticeIds.add(i);
        }
        noticeApplicationService.deleteNotice(new BulkOperationCommand<>(noticeIds));
        assertThat(sysNoticeRepo.getById(notice.getNoticeId())).isNull();

        // 2. 财务单据安全回填审计日志 before_json.version 必须记录递增前的旧版本号（0），after_json.version 为递增后的新版本号（1）
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R10-对账分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R10-对账账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(book.getBookId());
        order.setTitle("R10-历史待回填单据");
        order.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        order.setStatus(FinanceOrderStatusEnum.USING.getValue());
        order.setVersion(0L);
        order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.REVIEW_REQUIRED.getValue());
        fortuneFinanceOrderRepo.save(order);

        financeOrderReconciliationService.backfillSafe(book.getBookId());

        List<FortuneFinanceOrderAuditEntity> audits = fortuneFinanceOrderAuditRepo.lambdaQuery()
                .eq(FortuneFinanceOrderAuditEntity::getOrderId, order.getOrderId())
                .list();
        assertThat(audits).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> beforeMap = JacksonUtil.from(audits.get(0).getBeforeJson(), Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> afterMap = JacksonUtil.from(audits.get(0).getAfterJson(), Map.class);
        assertThat(((Number) beforeMap.get("version")).longValue()).isEqualTo(0L);
        assertThat(((Number) afterMap.get("version")).longValue()).isEqualTo(1L);

        // 3. 空账单统计 getBillStatistics 返回 0 而非 null
        FortuneBillQuery emptyQuery = new FortuneBillQuery();
        emptyQuery.setBookId(book.getBookId());
        BillStatisticsVo stats = ((com.fortuneboot.dao.fortune.FortuneBillMapper) fortuneBillRepo.getBaseMapper()).getBillStatistics(emptyQuery.addQueryCondition());
        assertThat(stats.getExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(stats.getIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(stats.getSurplus()).isEqualByComparingTo(BigDecimal.ZERO);

        // 4. 自助注销传入损坏的 RSA 密文应抛受控业务参数异常而非未捕获底层解密异常
        SysUserEntity tempUser = new SysUserEntity();
        tempUser.setUsername("r10_del_self");
        tempUser.setNickname("R10注销测试");
        tempUser.setPassword("$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2");
        tempUser.setIsAdmin(Boolean.FALSE);
        tempUser.setStatus(1);
        tempUser.setSource(1);
        tempUser.setCreatorId(1L);
        sysUserRepo.save(tempUser);

        DeleteAccountCommand badRsaCmd = new DeleteAccountCommand();
        badRsaCmd.setPassword("not-valid-rsa-ciphertext!!!");
        SystemLoginUser selfLogin = new SystemLoginUser(tempUser.getUserId(), false, tempUser.getUsername(), tempUser.getPassword(), RoleInfo.EMPTY_ROLE);
        assertThatThrownBy(() -> userApplicationService.deleteAccountBySelf(selfLogin, badRsaCmd))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("密码RSA解密失败");

        // 5. baseDir 内指向外部文件的软链接必须被 isAllowDownload 拦截
        Path baseDir = FileUploadUtils.getNormalizedBaseDir();
        Files.createDirectories(baseDir);
        Path outsideSecret = Files.createTempFile("r10-outside-secret-", ".png");
        Path symlinkInsideBase = baseDir.resolve("r10-escape-link.png");
        Files.deleteIfExists(symlinkInsideBase);
        try {
            Files.createSymbolicLink(symlinkInsideBase, outsideSecret);
            assertThat(FileUploadUtils.isAllowDownload("r10-escape-link.png")).isFalse();
        } finally {
            Files.deleteIfExists(symlinkInsideBase);
            Files.deleteIfExists(outsideSecret);
        }
    }
}
