package com.fortuneboot.audit;

import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.system.SysLoginTokenEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Round-8 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound8AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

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
    private SysUserRepo sysUserRepo;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private LoginService loginService;

    @Autowired
    private com.fortuneboot.service.fortune.FortuneGroupService fortuneGroupService;

    @Autowired
    private com.fortuneboot.service.fortune.FortuneUserGroupRelationService fortuneUserGroupRelationService;

    @Autowired
    private com.fortuneboot.service.system.UserApplicationService userApplicationService;

    @Test
    @DisplayName("P1-1a：并发登录 saveLoginUser 与按 userId 踢下线交错（listTokenKeys 未见新令牌但 removeByUserId 已删 DB 行）时，严禁向 Guava 写入孤立幽灵会话")
    void p1_1a_concurrentLoginAndUserRevocationInterleavingMustNotLeaveOrphanToken() throws Exception {
        SysLoginTokenRepo mockRepo = mock(SysLoginTokenRepo.class);
        Map<String, SysLoginTokenEntity> dbStore = new ConcurrentHashMap<>();
        CacheService localCache = new CacheService(mockRepo);
        localCache.init();

        Long targetUserId = 88001L;
        String newTokenKey = "tok-r8-interleaved";
        SystemLoginUser loginUser = new SystemLoginUser(targetUserId, false, "r8_user", "pwd", RoleInfo.EMPTY_ROLE);
        loginUser.setCachedKey(newTokenKey);

        CountDownLatch revokeListedLatch = new CountDownLatch(1);
        CountDownLatch loginSavedDbLatch = new CountDownLatch(1);
        CountDownLatch revokeDeletedDbLatch = new CountDownLatch(1);

        when(mockRepo.listTokenKeysByUserId(eq(targetUserId))).thenAnswer(inv -> {
            // T2 先执行 listTokenKeysByUserId，此时 T1 尚未写入 tokA，因此返回空列表
            List<String> keys = dbStore.values().stream()
                    .filter(e -> targetUserId.equals(e.getUserId()))
                    .map(SysLoginTokenEntity::getTokenKey)
                    .toList();
            revokeListedLatch.countDown();
            assertThat(loginSavedDbLatch.await(5, TimeUnit.SECONDS)).isTrue();
            return keys;
        });

        doAnswer(inv -> {
            dbStore.remove(inv.getArgument(0, String.class));
            return true;
        }).when(mockRepo).removeByTokenKey(any());

        when(mockRepo.save(any(SysLoginTokenEntity.class))).thenAnswer(inv -> {
            assertThat(revokeListedLatch.await(5, TimeUnit.SECONDS)).isTrue();
            SysLoginTokenEntity entity = inv.getArgument(0);
            dbStore.put(entity.getTokenKey(), entity);
            loginSavedDbLatch.countDown();
            // 等待 T2 完成 removeByUserId + 退出吊销区后再继续走 saveLoginUser 的内存写回步骤
            assertThat(revokeDeletedDbLatch.await(5, TimeUnit.SECONDS)).isTrue();
            return true;
        });

        when(mockRepo.removeByUserId(eq(targetUserId))).thenAnswer(inv -> {
            dbStore.entrySet().removeIf(entry -> targetUserId.equals(entry.getValue().getUserId()));
            return true;
        });

        when(mockRepo.getByTokenKey(any())).thenAnswer(inv -> dbStore.get(inv.getArgument(0, String.class)));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> revokeFuture = pool.submit(() -> {
                localCache.removeLoginUserByUserId(targetUserId);
                revokeDeletedDbLatch.countDown();
            });
            Future<?> loginFuture = pool.submit(() -> localCache.saveLoginUser(newTokenKey, loginUser));

            revokeFuture.get(10, TimeUnit.SECONDS);
            loginFuture.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // DB 行已被 T2 的 removeByUserId 删除，且 Guava 内存缓存中绝不能残留无法踢下线的幽灵会话
        assertThat(dbStore).doesNotContainKey(newTokenKey);
        assertThat(localCache.loginUserCache.getObjectOnlyInCacheById(newTokenKey)).isNull();
    }

    @Test
    @DisplayName("P1-1b：LoginService.recordLoginInfo 仅局部更新登录 IP/时间并失效 userCache，严禁把旧缓存实体全字段回写覆盖并发改密或禁用状态")
    void p1_1b_recordLoginInfoMustNotClobberConcurrentPasswordOrStatusUpdate() {
        SysUserEntity user = new SysUserEntity();
        user.setUsername("r8_clobber_" + System.nanoTime());
        user.setNickname("R8Clobber");
        user.setPassword("old_hashed_pwd");
        user.setStatus(StatusEnum.ENABLE.getValue());
        user.setIsAdmin(false);
        user.setSource(1);
        sysUserRepo.save(user);

        // 1. 先预热 userCache，使其持有旧密码与旧启用状态快照
        SysUserEntity cachedSnapshot = cacheService.userCache.getObjectById(user.getUserId());
        assertThat(cachedSnapshot).isNotNull();
        assertThat(cachedSnapshot.getPassword()).isEqualTo("old_hashed_pwd");

        // 2. 模拟并发管理员在 DB 中重置了密码并停用了该账号，但尚未轮到/或恰好交错在 recordLoginInfo 之前
        SysUserEntity adminPatch = new SysUserEntity();
        adminPatch.setUserId(user.getUserId());
        adminPatch.setPassword("new_admin_reset_pwd");
        adminPatch.setStatus(StatusEnum.DISABLE.getValue());
        sysUserRepo.updateById(adminPatch);

        // 3. 登录线程执行 recordLoginInfo
        SystemLoginUser loginUser = new SystemLoginUser(
                user.getUserId(), false, user.getUsername(), "old_hashed_pwd", RoleInfo.EMPTY_ROLE);
        loginService.recordLoginInfo(loginUser);

        // 4. 数据库中的新密码与停用状态绝不能被旧 userCache 快照覆盖回退，且登录时间已成功记录
        SysUserEntity reloaded = sysUserRepo.getById(user.getUserId());
        assertThat(reloaded.getPassword()).isEqualTo("new_admin_reset_pwd");
        assertThat(reloaded.getStatus()).isEqualTo(StatusEnum.DISABLE.getValue());
        assertThat(reloaded.getLoginDate()).isNotNull();
        assertThat(reloaded.getLoginIp()).isNotBlank();
    }

    @Test
    @DisplayName("P1-2：FortuneBalanceSnapshotService 在 >=520 账户大分组下双列 IN 分片不超 SQLite 999 参数上限，且跨分片转账单精准去重不重复冲减")
    void p1_2_balanceSnapshotRebuildChunks520AccountsWithoutDoubleCountingCrossChunkTransfer() {
        LocalDate today = LocalDate.now();

        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R8-520Acct-" + System.nanoTime());
        group.setDefaultCurrency("CNY");
        group.setEnable(true);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R8-Book");
        book.setDefaultCurrency("CNY");
        book.setEnable(true);
        book.setRecycleBin(false);
        fortuneBookRepo.save(book);

        // 创建 520 个计入净资产的启用账户（双列 IN 若不分片将绑定 1040+ 参数，突破 SQLite 999 上限）
        List<FortuneAccountEntity> accounts = new ArrayList<>(520);
        for (int i = 0; i < 520; i++) {
            FortuneAccountEntity acct = new FortuneAccountEntity();
            acct.setGroupId(group.getGroupId());
            acct.setAccountName("R8-Acct-" + i);
            acct.setAccountType(AccountTypeEnum.CURRENT.getValue());
            acct.setCurrencyCode("CNY");
            // 昨日初始 100，第 0 号账户今日转出 30 给第 515 号账户 -> 当前实时余额分别为 70 与 130，其余 518 个账户为 10
            if (i == 0) {
                acct.setBalance(new BigDecimal("70.00"));
            } else if (i == 515) {
                acct.setBalance(new BigDecimal("130.00"));
            } else {
                acct.setBalance(new BigDecimal("10.00"));
            }
            acct.setEnable(true);
            acct.setInclude(true);
            acct.setRecycleBin(false);
            acct.setCreateTime(today.minusDays(5).atStartOfDay());
            accounts.add(acct);
        }
        fortuneAccountRepo.saveBatch(accounts);
        fortuneAccountRepo.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<FortuneAccountEntity>()
                .eq(FortuneAccountEntity::getGroupId, group.getGroupId())
                .set(FortuneAccountEntity::getCreateTime, today.minusDays(5).atStartOfDay()));

        List<FortuneAccountEntity> persistedAccounts = fortuneAccountRepo.list(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, group.getGroupId())
                        .orderByAsc(FortuneAccountEntity::getAccountId));
        assertThat(persistedAccounts).hasSize(520);

        FortuneAccountEntity firstChunkAcct = persistedAccounts.stream()
                .filter(a -> "R8-Acct-0".equals(a.getAccountName())).findFirst().orElseThrow();
        FortuneAccountEntity secondChunkAcct = persistedAccounts.stream()
                .filter(a -> "R8-Acct-515".equals(a.getAccountName())).findFirst().orElseThrow();

        // 构造一笔跨分片确认转账单（转出账户在 slice[0..399]，转入账户在 slice[400..519]）
        FortuneBillEntity transfer = new FortuneBillEntity();
        transfer.setBookId(book.getBookId());
        transfer.setTitle("Cross-chunk transfer");
        transfer.setTradeTime(LocalDateTime.of(today, java.time.LocalTime.NOON));
        transfer.setAccountId(firstChunkAcct.getAccountId());
        transfer.setToAccountId(secondChunkAcct.getAccountId());
        transfer.setAmount(new BigDecimal("30.00"));
        transfer.setConvertedAmount(new BigDecimal("30.00"));
        transfer.setBookConvertedAmount(new BigDecimal("30.00"));
        transfer.setBillType(BillTypeEnum.TRANSFER.getValue());
        transfer.setConfirm(true);
        transfer.setInclude(true);
        transfer.setRecycleBin(false);
        fortuneBillRepo.save(transfer);

        List<Long> allAccountIds = persistedAccounts.stream().map(FortuneAccountEntity::getAccountId).toList();
        fortuneBalanceSnapshotService.rebuildDailySnapshots(allAccountIds, today, today.minusDays(1));

        // 校验昨日反推余额：若跨分片未去重，firstChunkAcct 会被倒推两次 +30 变成 130，secondChunkAcct 会被倒推两次 -30 变成 70！
        // 正确去重后，昨日二者余额均应精准还原为 100.00！
        List<FortuneBalanceSnapshotEntity> yesterdaySnapshots = fortuneBalanceSnapshotRepo.list().stream()
                .filter(s -> group.getGroupId().equals(s.getGroupId()) && today.minusDays(1).equals(s.getSnapshotDate()))
                .toList();
        assertThat(yesterdaySnapshots).hasSize(520);

        BigDecimal acct0Yesterday = yesterdaySnapshots.stream()
                .filter(s -> firstChunkAcct.getAccountId().equals(s.getAccountId()))
                .findFirst().orElseThrow().getBalance();
        BigDecimal acct515Yesterday = yesterdaySnapshots.stream()
                .filter(s -> secondChunkAcct.getAccountId().equals(s.getAccountId()))
                .findFirst().orElseThrow().getBalance();

        assertThat(acct0Yesterday).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(acct515Yesterday).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("P2 综合回归：FortuneBillQuery ISO 'T' 时间戳兼容 SQLite 字典序、>1100 订单引用批量分片查询与无 Content-Type 扩展名安全防护")
    void p2_isoDateQueryAndLargeOrderChunkingAndNullContentTypeUploadGuard() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R8-QueryGroup-" + System.nanoTime());
        group.setDefaultCurrency("CNY");
        group.setEnable(true);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R8-QueryBook");
        book.setDefaultCurrency("CNY");
        book.setEnable(true);
        book.setRecycleBin(false);
        fortuneBookRepo.save(book);

        FortuneBillEntity bill = new FortuneBillEntity();
        bill.setBookId(book.getBookId());
        bill.setTitle("ISO-T-Query-Bill");
        bill.setTradeTime(LocalDateTime.of(2026, 12, 21, 9, 30, 0));
        bill.setAmount(new BigDecimal("88.00"));
        bill.setConvertedAmount(new BigDecimal("88.00"));
        bill.setBookConvertedAmount(new BigDecimal("88.00"));
        bill.setBillType(BillTypeEnum.EXPENSE.getValue());
        bill.setOrderId(990001L);
        bill.setOrderLedgerVersion(1);
        bill.setConfirm(true);
        bill.setInclude(true);
        bill.setRecycleBin(false);
        fortuneBillRepo.save(bill);

        // 1. 传入 ISO-8601 'T' 分隔开始时间，在 SQLite 空格字典序下仍应准确命中当日 09:30 流水
        FortuneBillQuery query = new FortuneBillQuery();
        query.setBookId(book.getBookId());
        query.setTradeTimeStartTime("2026-12-21T00:00:00");
        query.setTradeTimeEndTime("2026-12-21");
        assertThat(fortuneBillRepo.getPage(query.toPage(), query.addQueryCondition()).getRecords())
                .extracting(FortuneBillEntity::getBillId)
                .contains(bill.getBillId());

        // 2. >1100 个 orderIds 调用 listOrderIdsWithAnyBillIncludeDeleted 不触发 SQLite 999 变量上限
        List<Long> orderIds = new ArrayList<>(1150);
        for (long id = 990000L; id < 991150L; id++) {
            orderIds.add(id);
        }
        List<Long> matchedOrders = fortuneBillRepo.listOrderIdsWithAnyBillIncludeDeleted(orderIds);
        assertThat(matchedOrders).contains(990001L);

        // 3. 无后缀且无 Content-Type 的文件上传应抛出受控业务异常而非 NullPointerException
        MockMultipartFile extensionlessNullMime = new MockMultipartFile(
                "file", "extensionless_blob", null, new byte[]{1, 2, 3, 4});
        assertThatThrownBy(() -> FileUploadUtils.upload(Constants.UploadSubDir.UPLOAD_PATH, extensionlessNullMime))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("P1-3：用户注册异步初始化默认分组（FortuneGroupService.add）与并发拉人入组（inviteUser）在 SQLite 单连接池下严格遵循 userLock -> JDBC 连接锁序不死锁")
    void p1_3_concurrentGroupAddAndInviteMustNotDeadlockSingleConnectionPool() {
        SystemLoginUser adminLogin = new SystemLoginUser(1L, true, "admin", "pwd", RoleInfo.EMPTY_ROLE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(adminLogin, null, List.of()));
        try {
            com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand hostGroupCmd =
                    new com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand();
            hostGroupCmd.setGroupName("R8-DeadlockGuard-" + System.nanoTime());
            hostGroupCmd.setDefaultCurrency("CNY");
            hostGroupCmd.setEnable(true);
            fortuneGroupService.add(hostGroupCmd, 1L);
            Long hostGroupId = fortuneGroupService.getEnableGroupList().stream()
                    .filter(g -> hostGroupCmd.getGroupName().equals(g.getGroupName()))
                    .findFirst().orElseThrow().getGroupId();

            for (int i = 0; i < 8; i++) {
                String uname = "r8_dl_u_" + i + "_" + System.nanoTime();
                com.fortuneboot.domain.command.user.AddUserCommand addCmd =
                        new com.fortuneboot.domain.command.user.AddUserCommand();
                addCmd.setUsername(uname);
                addCmd.setNickname(uname);
                addCmd.setPassword("Pass_123456");
                addCmd.setRoleId(2L);
                addCmd.setStatus(StatusEnum.ENABLE.getValue());
                addCmd.setSource(com.fortuneboot.common.enums.common.UserSourceEnum.ADMIN_ADD.getValue());
                // addUser 提交后立即触发 @Async UserRegisteredEventListener -> FortuneGroupService.add(userId)
                userApplicationService.addUser(addCmd);

                // 紧接着同步调用 inviteUser 争抢同一 userId 的 userLock 与 SQLite 唯一 JDBC 连接
                com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand invite =
                        new com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand();
                invite.setGroupId(hostGroupId);
                invite.setUsername(uname);
                invite.setRoleType(com.fortuneboot.common.enums.fortune.RoleTypeEnum.ACTOR.getValue());
                fortuneUserGroupRelationService.inviteUser(invite);
            }
            assertThat(fortuneUserGroupRelationService.getGroupUser(hostGroupId)).hasSizeGreaterThanOrEqualTo(9);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }
}
