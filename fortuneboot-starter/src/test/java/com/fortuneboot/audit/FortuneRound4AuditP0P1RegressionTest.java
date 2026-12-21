package com.fortuneboot.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.enums.common.UserStatusEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.RecoveryStrategyEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.dao.fortune.FortuneMemberRelationMapper;
import com.fortuneboot.dao.fortune.FortuneTagRelationMapper;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.dto.menu.RouterDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.domain.entity.system.SysRoleMenuEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneCurrencyQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.include.BillIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.FortuneBarVo;
import com.fortuneboot.domain.vo.fortune.include.ReportExportQuery;
import com.fortuneboot.domain.vo.fortune.include.ReportExportRowVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.repository.system.SysRoleMenuRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneCurrencyService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneIncludeService;
import com.fortuneboot.service.fortune.FortuneMemberService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillRecoveryService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.system.MenuApplicationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("第四轮全仓审计 P0/P1 缺陷修复回归测试套件")
class FortuneRound4AuditP0P1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneCurrencyService fortuneCurrencyService;
    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneBookRepo fortuneBookRepo;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneBalanceSnapshotService fortuneBalanceSnapshotService;
    @Autowired
    private FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneCategoryRepo fortuneCategoryRepo;
    @Autowired
    private FortuneTagService fortuneTagService;
    @Autowired
    private FortuneTagRepo fortuneTagRepo;
    @Autowired
    private FortuneMemberService fortuneMemberService;
    @Autowired
    private FortuneMemberRepo fortuneMemberRepo;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneIncludeService fortuneIncludeService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillRecoveryService fortuneRecurringBillRecoveryService;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;
    @Autowired
    private FortuneTagRelationMapper fortuneTagRelationMapper;
    @Autowired
    private FortuneMemberRelationMapper fortuneMemberRelationMapper;
    @Autowired
    private FortuneUserGroupRelationService fortuneUserGroupRelationService;
    @Autowired
    private MenuApplicationService menuApplicationService;
    @Autowired
    private SysRoleMenuRepo sysRoleMenuRepo;
    @Autowired
    private SysUserRepo sysUserRepo;

    @BeforeEach
    void setUp() {
        loginAsAdmin();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void loginAsAdmin() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }

    @Test
    @DisplayName("P0-1：零汇率占位币种（BTC/XAU/XPD/XPT）前端列表过滤、写入前置拦截与全量快照按分组故障隔离")
    void p0_1_zeroRateCurrencyBlockedFilteredAndIsolatedInGlobalSnapshotRebuild() {
        // 1. 货币查询列表过滤掉 rate <= 0 的占位币种，且支持大小写/空格容错的基准货币折算
        FortuneCurrencyQuery query = new FortuneCurrencyQuery();
        query.setBase(" cny ");
        List<CurrencyTemplateBo> currencies = fortuneCurrencyService.getCurrencyTemplateBoList(query);
        assertThat(currencies).isNotEmpty();
        Set<String> names = currencies.stream().map(CurrencyTemplateBo::getCurrencyName).collect(Collectors.toSet());
        assertThat(names).contains("CNY", "USD")
                .doesNotContain("BTC", "XAU", "XPD", "XPT");

        // 2. 创建分组 / 账本 / 账户传入零汇率币种均前置拦截为 INVALID_EXCHANGE_RATE
        FortuneGroupAddCommand badGroupCmd = new FortuneGroupAddCommand();
        badGroupCmd.setGroupName("BTC非法组-" + System.nanoTime());
        badGroupCmd.setDefaultCurrency("BTC");
        badGroupCmd.setEnable(Boolean.TRUE);
        assertThatThrownBy(() -> fortuneGroupService.add(badGroupCmd, 1L))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.INVALID_EXCHANGE_RATE);

        FortuneGroupVo cleanGroup = createTestGroup("P01正常分组");
        FortuneBookAddCommand badBookCmd = new FortuneBookAddCommand();
        badBookCmd.setGroupId(cleanGroup.getGroupId());
        badBookCmd.setBookName("黄金非法账本");
        badBookCmd.setDefaultCurrency("XAU");
        assertThatThrownBy(() -> fortuneBookService.add(badBookCmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.INVALID_EXCHANGE_RATE);

        FortuneAccountAddCommand badAccCmd = buildAccountAddCmd(
                cleanGroup.getGroupId(), "铂金非法账户", new BigDecimal("10.00"), new BigDecimal("10.00"));
        badAccCmd.setCurrencyCode("XPT");
        assertThatThrownBy(() -> fortuneAccountService.add(badAccCmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.INVALID_EXCHANGE_RATE);

        // 3. 模拟历史存量脏数据（直接落库绕过应用层校验），验证全量快照重算按分组隔离，不拖垮正常分组
        fortuneAccountService.add(buildAccountAddCmd(
                cleanGroup.getGroupId(), "正常人民币账户", new BigDecimal("888.00"), new BigDecimal("888.00")));
        FortuneAccountEntity cleanAcc = findAccountByName(cleanGroup.getGroupId(), "正常人民币账户");

        FortuneGroupVo dirtyGroup = createTestGroup("P01历史脏数据组");
        FortuneAccountEntity legacyDirtyAcc = new FortuneAccountEntity();
        legacyDirtyAcc.setGroupId(dirtyGroup.getGroupId());
        legacyDirtyAcc.setAccountName("存量BTC脏账户");
        legacyDirtyAcc.setAccountType(AccountTypeEnum.CURRENT.getValue());
        legacyDirtyAcc.setCurrencyCode("BTC");
        legacyDirtyAcc.setBalance(new BigDecimal("1.50"));
        legacyDirtyAcc.setInitialBalance(new BigDecimal("1.50"));
        legacyDirtyAcc.setInclude(Boolean.TRUE);
        legacyDirtyAcc.setEnable(Boolean.TRUE);
        legacyDirtyAcc.setRecycleBin(Boolean.FALSE);
        legacyDirtyAcc.setCanExpense(Boolean.TRUE);
        legacyDirtyAcc.setCanIncome(Boolean.TRUE);
        legacyDirtyAcc.setCanTransferIn(Boolean.TRUE);
        legacyDirtyAcc.setCanTransferOut(Boolean.TRUE);
        fortuneAccountRepo.save(legacyDirtyAcc);

        try {
            // 单分组同步路径依然严格抛错阻断
            LocalDate today = LocalDate.now();
            assertThatThrownBy(() -> fortuneBalanceSnapshotService.rebuildDailySnapshots(
                    List.of(legacyDirtyAcc.getAccountId()), today, today))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode())
                    .isEqualTo(ErrorCode.Business.INVALID_EXCHANGE_RATE);

            // 全服定时重算路径：隔离跳过 dirtyGroup，正常提交 cleanGroup 快照
            fortuneBalanceSnapshotService.rebuildDailySnapshots(today);

            List<FortuneBalanceSnapshotEntity> cleanSnapshots = fortuneBalanceSnapshotRepo.list(
                    new LambdaQueryWrapper<FortuneBalanceSnapshotEntity>()
                            .eq(FortuneBalanceSnapshotEntity::getAccountId, cleanAcc.getAccountId())
                            .eq(FortuneBalanceSnapshotEntity::getSnapshotDate, today));
            assertThat(cleanSnapshots).hasSize(1);
            assertThat(cleanSnapshots.getFirst().getConvertedBalance()).isEqualByComparingTo("888.00");

            long dirtySnapshotCount = fortuneBalanceSnapshotRepo.count(
                    new LambdaQueryWrapper<FortuneBalanceSnapshotEntity>()
                            .eq(FortuneBalanceSnapshotEntity::getGroupId, dirtyGroup.getGroupId()));
            assertThat(dirtySnapshotCount).isZero();
        } finally {
            // 清理直插的历史脏账户，以免影响后续用例可能触发的全量快照
            fortuneAccountRepo.removeById(legacyDirtyAcc.getAccountId());
        }
    }

    @Test
    @DisplayName("P0-2：周期记账规则停用后通过 enableRule 或 modifyRule 重新启用时推进 lastRecoveryCheck，重启补偿不追溯补扣停用期账单")
    void p0_2_recurringBillReEnableAdvancesLastRecoveryCheckWithoutRetroactiveBilling() {
        FortuneGroupVo group = createTestGroup("P02周期补偿防追溯组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "周期扣款主卡", new BigDecimal("2000.00"), new BigDecimal("2000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "周期扣款主卡");
        FortuneCategoryModel expCat = addCategory(bookId, "订阅服务", CategoryTypeEnum.EXPENSE);

        FortuneRecurringBillRuleAddCommand addCmd = buildHourlyRecurringCommand(
                bookId, acc.getAccountId(), expCat.getCategoryId(), "每小时扣款规则");
        fortuneRecurringBillService.addNewRule(addCmd);

        FortuneRecurringBillRuleEntity saved = fortuneRecurringBillRuleRepo.list(
                new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                        .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                        .eq(FortuneRecurringBillRuleEntity::getRuleName, "每小时扣款规则"))
                .getFirst();
        assertThat(saved.getLastRecoveryCheck()).isNotNull();

        // 场景 A：停用 -> 模拟已停用 6 小时 -> enableRule 重新启用 -> 重启补偿必须 0 补单
        fortuneRecurringBillService.disableRule(bookId, saved.getRuleId());
        LocalDateTime sixHoursAgo = LocalDateTime.now().minusHours(6);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, saved.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getCreateTime, sixHoursAgo)
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, sixHoursAgo)
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, sixHoursAgo));

        LocalDateTime beforeEnable = LocalDateTime.now().minusSeconds(1);
        fortuneRecurringBillService.enableRule(bookId, saved.getRuleId());

        FortuneRecurringBillRuleModel afterEnableModel = fortuneRecurringBillRuleFactory.loadById(saved.getRuleId());
        assertThat(afterEnableModel.getLastRecoveryCheck()).isAfterOrEqualTo(beforeEnable);

        fortuneRecurringBillRecoveryService.performRecovery(afterEnableModel);
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("2000.00");

        // 场景 B：停用 -> 模拟已停用 5 小时 -> modifyRule(enable=true) 重新启用 -> 重启补偿必须 0 补单
        fortuneRecurringBillService.disableRule(bookId, saved.getRuleId());
        LocalDateTime fiveHoursAgo = LocalDateTime.now().minusHours(5);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, saved.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, fiveHoursAgo)
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, fiveHoursAgo));

        FortuneRecurringBillRuleModifyCommand modifyReEnable = new FortuneRecurringBillRuleModifyCommand();
        modifyReEnable.setRuleId(saved.getRuleId());
        modifyReEnable.setBookId(bookId);
        modifyReEnable.setRuleName("每小时扣款规则-编辑重开");
        modifyReEnable.setCronExpression("0 0 * * * ?");
        modifyReEnable.setEnable(Boolean.TRUE);
        modifyReEnable.setStartDate(LocalDate.now().minusDays(2));
        modifyReEnable.setRecoveryStrategy(RecoveryStrategyEnum.FULL_RECOVERY.getValue());
        modifyReEnable.setBillRequest(addCmd.getBillRequest());

        LocalDateTime beforeModify = LocalDateTime.now().minusSeconds(1);
        fortuneRecurringBillService.modifyRule(modifyReEnable);

        FortuneRecurringBillRuleModel afterModifyModel = fortuneRecurringBillRuleFactory.loadById(saved.getRuleId());
        assertThat(afterModifyModel.getLastRecoveryCheck()).isAfterOrEqualTo(beforeModify);

        fortuneRecurringBillRecoveryService.performRecovery(afterModifyModel);
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("2000.00");

        fortuneRecurringBillService.removeRule(bookId, saved.getRuleId());
    }

    @Test
    @DisplayName("P1-1：Flyway V1.8.2 为普通角色（role_id=2）补齐成员管理(80)与单据管理(90)菜单授权并正常下发前端路由")
    void p1_1_commonRoleHasOrderAndMemberMenusAndRouterTreeExposesBothRoutes() {
        long grantedCount = sysRoleMenuRepo.count(new LambdaQueryWrapper<SysRoleMenuEntity>()
                .eq(SysRoleMenuEntity::getRoleId, 2L)
                .in(SysRoleMenuEntity::getMenuId, List.of(80L, 90L)));
        assertThat(grantedCount).isEqualTo(2L);

        SysUserEntity commonUser = createNormalCommonUser("common_r4_");

        SystemLoginUser nonAdminLogin = new SystemLoginUser(
                commonUser.getUserId(), false, commonUser.getUsername(), commonUser.getPassword(), null);
        List<RouterDTO> routerTree = menuApplicationService.getRouterTree(nonAdminLogin);

        Set<String> allPaths = new java.util.HashSet<>();
        collectRouterPaths(routerTree, allPaths);
        assertThat(allPaths).contains("/fortune/finance-order/index", "/fortune/member/index");
    }

    private void collectRouterPaths(List<RouterDTO> routers, Set<String> collector) {
        if (routers == null) {
            return;
        }
        for (RouterDTO router : routers) {
            if (router.getPath() != null) {
                collector.add(router.getPath());
            }
            collectRouterPaths(router.getChildren(), collector);
        }
    }

    @Test
    @DisplayName("P1-2：单据 V2 分录流水拒绝含 null 的分类/标签/成员元素，并对重复 tagId/memberId 幂等去重回写不虚增统计")
    void p1_2_financeOrderEntryDeduplicatesTagsAndMembersAndRejectsNullElements() {
        FortuneGroupVo group = createTestGroup("P12单据去重校验组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "报销结算卡", new BigDecimal("3000.00"), new BigDecimal("3000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "报销结算卡");
        FortuneCategoryModel expCat = addCategory(bookId, "项目差旅", CategoryTypeEnum.EXPENSE);
        FortuneTagModel tag = addTag(bookId, "高频出差", -1L, Boolean.TRUE);
        FortuneMemberEntity member = addMember(bookId, "研发小张");

        FinanceOrderCreateCommand createOrderCmd = new FinanceOrderCreateCommand();
        createOrderCmd.setBookId(bookId);
        createOrderCmd.setRequestId(UUID.randomUUID().toString());
        createOrderCmd.setTitle("杭州客户现场报销单");
        createOrderCmd.setCounterpartyName("财务中心");
        createOrderCmd.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        FinanceOrderMutationVo createdOrder = financeOrderRequestService.create(createOrderCmd);
        Long orderId = createdOrder.getOrderId();

        // 1. tagIdList / memberIdList / categoryAmountPair 含 null 元素必须返回业务异常 ORDER_REFERENCE_INVALID，而非 NPE/500
        FinanceOrderEntryCommand nullTagCmd = buildAdvanceEntry(
                bookId, orderId, acc.getAccountId(), expCat.getCategoryId(), new BigDecimal("120.00"));
        nullTagCmd.setTagIdList(Arrays.asList(tag.getTagId(), null));
        assertThatThrownBy(() -> financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId).orderId(orderId).operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(nullTagCmd).requestId(nullTagCmd.getRequestId()).expectedVersion(0L).build()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_REFERENCE_INVALID);

        FinanceOrderEntryCommand nullMemberCmd = buildAdvanceEntry(
                bookId, orderId, acc.getAccountId(), expCat.getCategoryId(), new BigDecimal("120.00"));
        nullMemberCmd.setMemberIdList(Arrays.asList(member.getMemberId(), null));
        assertThatThrownBy(() -> financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId).orderId(orderId).operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(nullMemberCmd).requestId(nullMemberCmd.getRequestId()).expectedVersion(0L).build()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_REFERENCE_INVALID);

        FinanceOrderEntryCommand nullCatCmd = buildAdvanceEntry(
                bookId, orderId, acc.getAccountId(), expCat.getCategoryId(), new BigDecimal("120.00"));
        nullCatCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(null, new BigDecimal("120.00"))));
        assertThatThrownBy(() -> financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId).orderId(orderId).operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(nullCatCmd).requestId(nullCatCmd.getRequestId()).expectedVersion(0L).build()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_REFERENCE_INVALID);

        // 2. 先录入垫付本金 120.00（携带重复 [tagId, tagId] 与 [memberId, memberId]），再录入报销手续费支出 25.00（同样携带重复标签/成员）
        FinanceOrderEntryCommand dupPrincipalCmd = buildAdvanceEntry(
                bookId, orderId, acc.getAccountId(), expCat.getCategoryId(), new BigDecimal("120.00"));
        dupPrincipalCmd.setTagIdList(List.of(tag.getTagId(), tag.getTagId()));
        dupPrincipalCmd.setMemberIdList(List.of(member.getMemberId(), member.getMemberId()));

        FinanceOrderMutationVo savedPrincipal = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId).orderId(orderId).operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(dupPrincipalCmd).requestId(dupPrincipalCmd.getRequestId()).expectedVersion(0L).build());

        assertThat(fortuneTagRelationMapper.selectCount(new LambdaQueryWrapper<FortuneTagRelationEntity>()
                .eq(FortuneTagRelationEntity::getBillId, savedPrincipal.getBillId()))).isEqualTo(1L);
        assertThat(fortuneMemberRelationMapper.selectCount(new LambdaQueryWrapper<FortuneMemberRelationEntity>()
                .eq(FortuneMemberRelationEntity::getBillId, savedPrincipal.getBillId()))).isEqualTo(1L);

        FinanceOrderEntryCommand dupFeeCmd = buildAdvanceEntry(
                bookId, orderId, acc.getAccountId(), expCat.getCategoryId(), new BigDecimal("25.00"));
        dupFeeCmd.setExpectedVersion(savedPrincipal.getVersion());
        dupFeeCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        dupFeeCmd.setOrderComponent(FinanceOrderComponentEnum.FEE.getValue());
        dupFeeCmd.setTagIdList(List.of(tag.getTagId(), tag.getTagId()));
        dupFeeCmd.setMemberIdList(List.of(member.getMemberId(), member.getMemberId()));

        FinanceOrderMutationVo savedFee = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId).orderId(orderId).operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(dupFeeCmd).requestId(dupFeeCmd.getRequestId())
                .expectedVersion(savedPrincipal.getVersion()).build());

        assertThat(fortuneTagRelationMapper.selectCount(new LambdaQueryWrapper<FortuneTagRelationEntity>()
                .eq(FortuneTagRelationEntity::getBillId, savedFee.getBillId()))).isEqualTo(1L);
        assertThat(fortuneMemberRelationMapper.selectCount(new LambdaQueryWrapper<FortuneMemberRelationEntity>()
                .eq(FortuneMemberRelationEntity::getBillId, savedFee.getBillId()))).isEqualTo(1L);

        BillIncludeQuery memberStatQuery = new BillIncludeQuery();
        memberStatQuery.setBookId(bookId);
        memberStatQuery.setBillType(BillTypeEnum.EXPENSE.getValue());
        memberStatQuery.setStartDate(LocalDate.now().minusDays(1));
        memberStatQuery.setEndDate(LocalDate.now().plusDays(1));
        List<FortuneBarVo> memberStats = fortuneIncludeService.getMemberInclude(memberStatQuery);
        assertThat(memberStats).singleElement()
                .satisfies(bar -> assertThat(bar.getValue()).isEqualByComparingTo("25.00"));
    }

    @Test
    @DisplayName("P1-3：分组/账本默认态切换、停用、移入回收站与成员邀请加锁闭环校验")
    void p1_3_groupAndBookDefaultDisableRecycleAndInviteEnforceStateGuards() {
        Long originalDefaultGroupId = fortuneUserGroupRelationService.getDefaultGroupId();
        try {
            FortuneGroupVo groupA = createTestGroup("P13默认组A");
            FortuneGroupVo groupB = createTestGroup("P13协作组B");
            fortuneUserGroupRelationService.setDefaultGroup(groupA.getGroupId());

            // 1. 账本：默认账本禁止停用或移入回收站；切换默认账本后旧账本可停用/回收，且停用/回收账本禁止设为默认
            FortuneBookAddCommand secondBookCmd = new FortuneBookAddCommand();
            secondBookCmd.setGroupId(groupB.getGroupId());
            secondBookCmd.setBookName("B组副账本");
            secondBookCmd.setDefaultCurrency("CNY");
            FortuneBookModel secondBook = fortuneBookService.add(secondBookCmd);

            Long defaultBookB = groupB.getDefaultBookId();
            assertThatThrownBy(() -> fortuneBookService.disable(defaultBookB))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> fortuneBookService.moveToRecycleBin(defaultBookB))
                    .isInstanceOf(ApiException.class);

            fortuneGroupService.setDefaultBook(secondBook.getBookId());
            fortuneBookService.disable(defaultBookB);
            assertThatThrownBy(() -> fortuneGroupService.setDefaultBook(defaultBookB))
                    .isInstanceOf(ApiException.class);

            fortuneBookService.moveToRecycleBin(defaultBookB);
            FortuneBookEntity recycledBook = fortuneBookRepo.getById(defaultBookB);
            assertThat(recycledBook.getRecycleBin()).isTrue();
            assertThatThrownBy(() -> fortuneGroupService.setDefaultBook(defaultBookB))
                    .isInstanceOf(ApiException.class);

            // 2. 分组：默认分组禁止停用；非默认分组停用后禁止设为默认分组，且禁止向已停用分组邀请新成员
            assertThatThrownBy(() -> fortuneGroupService.disable(groupA.getGroupId()))
                    .isInstanceOf(ApiException.class);

            fortuneGroupService.disable(groupB.getGroupId());
            assertThatThrownBy(() -> fortuneUserGroupRelationService.setDefaultGroup(groupB.getGroupId()))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode())
                    .isEqualTo(ErrorCode.Business.GROUP_CANNOT_SET_UNABLE_GROUP_DEFAULT);

            SysUserEntity invitee = createNormalCommonUser("invitee_r4_");

            FortuneUserGroupRelationInviteCommand inviteCmd = new FortuneUserGroupRelationInviteCommand();
            inviteCmd.setGroupId(groupB.getGroupId());
            inviteCmd.setRoleType(RoleTypeEnum.ACTOR.getValue());
            inviteCmd.setUsername(invitee.getUsername());
            assertThatThrownBy(() -> fortuneUserGroupRelationService.inviteUser(inviteCmd))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode())
                    .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
        } finally {
            if (originalDefaultGroupId != null) {
                fortuneUserGroupRelationService.setDefaultGroup(originalDefaultGroupId);
            }
        }
    }

    @Test
    @DisplayName("P1-4：分类与标签 add/modify 严格校验父级启用状态，且 modify 停用父级时级联停用全部后代子树")
    void p1_4_categoryAndTagAddAndModifyEnforceParentEnableAndSubtreeDisableCascade() {
        FortuneGroupVo group = createTestGroup("P14分类标签树守卫组");
        Long bookId = group.getDefaultBookId();

        // 1. 分类三层树：L1 -> L2 -> L3
        FortuneCategoryModel catL1 = addCategoryWithParent(bookId, "居家生活", CategoryTypeEnum.EXPENSE, -1L, Boolean.TRUE);
        FortuneCategoryModel catL2 = addCategoryWithParent(bookId, "水电燃气", CategoryTypeEnum.EXPENSE, catL1.getCategoryId(), Boolean.TRUE);
        FortuneCategoryModel catL3 = addCategoryWithParent(bookId, "峰谷电费", CategoryTypeEnum.EXPENSE, catL2.getCategoryId(), Boolean.TRUE);

        // 通过 modify 接口停用一级分类 L1 -> L2 与 L3 必须级联停用
        FortuneCategoryModifyCommand disableCatL1 = new FortuneCategoryModifyCommand();
        disableCatL1.setCategoryId(catL1.getCategoryId());
        disableCatL1.setBookId(bookId);
        disableCatL1.setParentId(-1L);
        disableCatL1.setCategoryName(catL1.getCategoryName());
        disableCatL1.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        disableCatL1.setEnable(Boolean.FALSE);
        fortuneCategoryService.modify(disableCatL1);

        assertThat(fortuneCategoryRepo.getById(catL1.getCategoryId()).getEnable()).isFalse();
        assertThat(fortuneCategoryRepo.getById(catL2.getCategoryId()).getEnable()).isFalse();
        assertThat(fortuneCategoryRepo.getById(catL3.getCategoryId()).getEnable()).isFalse();

        // 已停用父分类下禁止新增 enable=true 的子分类，也禁止通过 modify 单独开启子分类
        assertThatThrownBy(() -> addCategoryWithParent(bookId, "违规子分类", CategoryTypeEnum.EXPENSE, catL1.getCategoryId(), Boolean.TRUE))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);

        FortuneCategoryModifyCommand enableCatL2UnderDisabled = new FortuneCategoryModifyCommand();
        enableCatL2UnderDisabled.setCategoryId(catL2.getCategoryId());
        enableCatL2UnderDisabled.setBookId(bookId);
        enableCatL2UnderDisabled.setParentId(catL1.getCategoryId());
        enableCatL2UnderDisabled.setCategoryName(catL2.getCategoryName());
        enableCatL2UnderDisabled.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        enableCatL2UnderDisabled.setEnable(Boolean.TRUE);
        assertThatThrownBy(() -> fortuneCategoryService.modify(enableCatL2UnderDisabled))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);

        // 2. 标签三层树：T1 -> T2 -> T3
        FortuneTagModel tagL1 = addTag(bookId, "年度项目", -1L, Boolean.TRUE);
        FortuneTagModel tagL2 = addTag(bookId, "Q4冲刺", tagL1.getTagId(), Boolean.TRUE);
        FortuneTagModel tagL3 = addTag(bookId, "云资源采购", tagL2.getTagId(), Boolean.TRUE);

        FortuneTagModifyCommand disableTagL1 = new FortuneTagModifyCommand();
        disableTagL1.setTagId(tagL1.getTagId());
        disableTagL1.setBookId(bookId);
        disableTagL1.setParentId(-1L);
        disableTagL1.setTagName(tagL1.getTagName());
        disableTagL1.setCanExpense(Boolean.TRUE);
        disableTagL1.setCanIncome(Boolean.TRUE);
        disableTagL1.setCanTransfer(Boolean.TRUE);
        disableTagL1.setEnable(Boolean.FALSE);
        fortuneTagService.modify(disableTagL1);

        assertThat(fortuneTagRepo.getById(tagL1.getTagId()).getEnable()).isFalse();
        assertThat(fortuneTagRepo.getById(tagL2.getTagId()).getEnable()).isFalse();
        assertThat(fortuneTagRepo.getById(tagL3.getTagId()).getEnable()).isFalse();

        assertThatThrownBy(() -> addTag(bookId, "违规子标签", tagL1.getTagId(), Boolean.TRUE))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);

        FortuneTagModifyCommand enableTagL2UnderDisabled = new FortuneTagModifyCommand();
        enableTagL2UnderDisabled.setTagId(tagL2.getTagId());
        enableTagL2UnderDisabled.setBookId(bookId);
        enableTagL2UnderDisabled.setParentId(tagL1.getTagId());
        enableTagL2UnderDisabled.setTagName(tagL2.getTagName());
        enableTagL2UnderDisabled.setCanExpense(Boolean.TRUE);
        enableTagL2UnderDisabled.setCanIncome(Boolean.TRUE);
        enableTagL2UnderDisabled.setCanTransfer(Boolean.TRUE);
        enableTagL2UnderDisabled.setEnable(Boolean.TRUE);
        assertThatThrownBy(() -> fortuneTagService.modify(enableTagL2UnderDisabled))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
    }

    @Test
    @DisplayName("P1-5：exportReport 四大统计模块统一时间范围口径，且拦截单边超跨度或起止倒挂日期")
    void p1_5_exportReportUnifiesDateRangeAcrossAllSectionsAndBlocksOversizedOneSidedDates() {
        FortuneGroupVo group = createTestGroup("P15报表导出口径统一组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "日常消费卡", new BigDecimal("5000.00"), new BigDecimal("5000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "日常消费卡");
        FortuneCategoryModel expCat = addCategory(bookId, "餐饮美食", CategoryTypeEnum.EXPENSE);

        // 写入一笔 2 个月前的历史支出 500 元，以及一笔当月今日支出 80 元
        saveExpenseBill(bookId, acc.getAccountId(), expCat.getCategoryId(), "两月前历史聚餐",
                new BigDecimal("500.00"), LocalDate.now().minusMonths(2).atTime(12, 0));
        saveExpenseBill(bookId, acc.getAccountId(), expCat.getCategoryId(), "今日工作午餐",
                new BigDecimal("80.00"), LocalDate.now().atTime(12, 0));

        // 1. 默认月报导出（不传 startDate/endDate）：四大模块必须全部锚定在 [本月1日, 今日]，绝不能把 2 个月前 500 元混入对比/排行/分布
        ReportExportQuery defaultMonthQuery = new ReportExportQuery();
        defaultMonthQuery.setBookId(bookId);
        defaultMonthQuery.setReportType(1);
        MockHttpServletResponse response = new MockHttpServletResponse();
        fortuneIncludeService.exportReport(response, defaultMonthQuery);

        assertThat(defaultMonthQuery.getStartDate()).isNull();
        assertThat(defaultMonthQuery.getEndDate()).isNull();

        List<ReportExportRowVo> rows = CustomExcelUtil.readFromRequest(
                ReportExportRowVo.class,
                new MockMultipartFile("file", "report.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        response.getContentAsByteArray()));

        BigDecimal summaryExpense = rows.stream()
                .filter(r -> "收支汇总".equals(r.getSection()) && "支出".equals(r.getName()))
                .findFirst().orElseThrow().getExpense();
        assertThat(summaryExpense).isEqualByComparingTo("80.00");

        List<ReportExportRowVo> compareRows = rows.stream()
                .filter(r -> "收支对比".equals(r.getSection()))
                .toList();
        assertThat(compareRows).hasSize(1);
        assertThat(compareRows.getFirst().getExpense()).isEqualByComparingTo("80.00");

        List<ReportExportRowVo> distRows = rows.stream()
                .filter(r -> "类型分布".equals(r.getSection()))
                .toList();
        assertThat(distRows).singleElement()
                .satisfies(r -> assertThat(r.getAmount()).isEqualByComparingTo("80.00"));

        // 2. 单边传入 5 年前 startDate（endDate=null）触发月对比超过 36 个月上限拦截；起止倒挂同样拦截
        ReportExportQuery oneSidedHugeQuery = new ReportExportQuery();
        oneSidedHugeQuery.setBookId(bookId);
        oneSidedHugeQuery.setReportType(1);
        oneSidedHugeQuery.setStartDate(LocalDate.now().minusYears(5));
        assertThatThrownBy(() -> fortuneIncludeService.exportReport(new MockHttpServletResponse(), oneSidedHugeQuery))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);

        ReportExportQuery invertedQuery = new ReportExportQuery();
        invertedQuery.setBookId(bookId);
        invertedQuery.setReportType(1);
        invertedQuery.setStartDate(LocalDate.now().plusDays(3));
        assertThatThrownBy(() -> fortuneIncludeService.exportReport(new MockHttpServletResponse(), invertedQuery))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
    }

    private SysUserEntity createNormalCommonUser(String usernamePrefix) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(usernamePrefix + System.nanoTime());
        user.setNickname("普通角色验证用户");
        user.setPassword("noop");
        user.setRoleId(2L);
        user.setIsAdmin(Boolean.FALSE);
        user.setStatus(UserStatusEnum.NORMAL.getValue());
        user.setSource(1);
        sysUserRepo.save(user);
        return user;
    }

    private void saveExpenseBill(Long bookId, Long accountId, Long categoryId,
                                 String title, BigDecimal amount, LocalDateTime tradeTime) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setTitle(title);
        cmd.setAmount(amount);
        cmd.setTradeTime(tradeTime);
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, amount)));
        fortuneBillService.add(cmd);
    }

    private FinanceOrderEntryCommand buildAdvanceEntry(Long bookId, Long orderId, Long accountId,
                                                       Long categoryId, BigDecimal amount) {
        FinanceOrderEntryCommand cmd = new FinanceOrderEntryCommand();
        cmd.setBookId(bookId);
        cmd.setOrderId(orderId);
        cmd.setRequestId(UUID.randomUUID().toString());
        cmd.setExpectedVersion(0L);
        cmd.setTitle("单据分录验证");
        cmd.setTradeTime(LocalDateTime.now());
        cmd.setBillType(BillTypeEnum.ADVANCE.getValue());
        cmd.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
        cmd.setAccountId(accountId);
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, amount)));
        return cmd;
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
        return addCategoryWithParent(bookId, name, type, -1L, Boolean.TRUE);
    }

    private FortuneCategoryModel addCategoryWithParent(Long bookId, String name, CategoryTypeEnum type,
                                                       Long parentId, Boolean enable) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type.getValue());
        cmd.setParentId(parentId);
        cmd.setEnable(enable);
        return fortuneCategoryService.add(cmd);
    }

    private FortuneTagModel addTag(Long bookId, String name, Long parentId, Boolean enable) {
        FortuneTagAddCommand cmd = new FortuneTagAddCommand();
        cmd.setBookId(bookId);
        cmd.setTagName(name);
        cmd.setParentId(parentId);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransfer(Boolean.TRUE);
        cmd.setEnable(enable);
        return fortuneTagService.add(cmd);
    }

    private FortuneMemberEntity addMember(Long bookId, String memberName) {
        FortuneMemberAddCommand cmd = new FortuneMemberAddCommand();
        cmd.setBookId(bookId);
        cmd.setMemberName(memberName);
        cmd.setEnable(Boolean.TRUE);
        fortuneMemberService.add(cmd);
        return fortuneMemberRepo.list(new LambdaQueryWrapper<FortuneMemberEntity>()
                        .eq(FortuneMemberEntity::getBookId, bookId)
                        .eq(FortuneMemberEntity::getMemberName, memberName))
                .getFirst();
    }

    private FortuneRecurringBillRuleAddCommand buildHourlyRecurringCommand(Long bookId, Long accountId,
                                                                           Long categoryId, String ruleName) {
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
        cmd.setCronExpression("0 0 * * * ?");
        cmd.setEnable(Boolean.TRUE);
        cmd.setStartDate(LocalDate.now().minusDays(2));
        cmd.setRecoveryStrategy(RecoveryStrategyEnum.FULL_RECOVERY.getValue());
        cmd.setBillRequest(billReq);
        return cmd;
    }
}
