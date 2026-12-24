package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.dao.fortune.FortuneFinanceOrderMapper;
import com.fortuneboot.dao.fortune.FortuneMemberRelationMapper;
import com.fortuneboot.dao.fortune.FortuneTagRelationMapper;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.command.system.ConfigAddCommand;
import com.fortuneboot.domain.command.user.RegisterCommand;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.command.user.UpdateUserPasswordCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderRequestEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberRelationEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagRelationEntity;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperUsageIncrementVo;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillDownloadVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.vo.fortune.include.HeatmapVo;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.rest.common.LoginRest;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestHasher;
import org.springframework.mock.web.MockHttpServletRequest;
import com.fortuneboot.domain.vo.fortune.include.AccountBalanceTrendQuery;
import com.fortuneboot.domain.vo.fortune.include.NetAssetsTrendQuery;
import com.fortuneboot.domain.vo.fortune.include.BillStatisticsVo;
import com.fortuneboot.domain.vo.fortune.include.CalendarHeatmapQuery;
import com.fortuneboot.domain.vo.fortune.include.FortuneLineVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderEntryVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.factory.fortune.factory.FortuneBillFactory;
import com.fortuneboot.factory.fortune.factory.FortuneFinanceOrderFactory;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneFinanceOrderModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.factory.system.model.ConfigModel;
import com.fortuneboot.infrastructure.exception.GlobalExceptionInterceptor;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRequestRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneIncludeService;
import com.fortuneboot.service.fortune.FortuneMemberService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.order.FinanceOrderEntryAssembler;
import com.fortuneboot.service.fortune.order.FinanceOrderMutationService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.system.UserApplicationService;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import com.fortuneboot.strategy.bill.impl.ReimburseStrategy;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("第三轮全量 P0/P1/P2 缺陷修复与 v1.8.2-compat P1~P5 向后兼容补丁回归测试套件")
class FortuneRound3FullBugfixAndCompatRegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;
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
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneBillRepo fortuneBillRepo;
    @Autowired
    private FortuneBillFactory fortuneBillFactory;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneTagService fortuneTagService;
    @Autowired
    private FortuneMemberService fortuneMemberService;
    @Autowired
    private FortuneMemberRepo fortuneMemberRepo;
    @Autowired
    private LoginRest loginRest;
    @Autowired
    private FortuneTagRelationMapper fortuneTagRelationMapper;
    @Autowired
    private FortuneMemberRelationMapper fortuneMemberRelationMapper;
    @Autowired
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;
    @Autowired
    private FortuneFileRepo fortuneFileRepo;
    @Autowired
    private FortuneIncludeService fortuneIncludeService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillExecutor fortuneRecurringBillExecutor;
    @Autowired
    private Scheduler scheduler;
    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;

    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;
    @Autowired
    private FortuneFinanceOrderMapper fortuneFinanceOrderMapper;
    @Autowired
    private FortuneFinanceOrderFactory fortuneFinanceOrderFactory;
    @Autowired
    private FinanceOrderEntryAssembler financeOrderEntryAssembler;
    @Autowired
    private ReimburseStrategy reimburseStrategy;
    @Autowired
    private LoginService loginService;
    @Autowired
    private SysConfigRepo sysConfigRepo;
    @Autowired
    private SysRoleRepo sysRoleRepo;
    @Autowired
    private SysUserRepo sysUserRepo;
    @Autowired
    private UserApplicationService userApplicationService;
    @Autowired
    private GlobalExceptionInterceptor globalExceptionInterceptor;
    @Autowired
    private Validator validator;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private MockMvc mockMvc;



    @BeforeEach
    void setUp() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("BUG-01 & Compat-P2：分组禁止修改默认币种 + getEnableGroupList/getFortuneGroupPage/getByGroupId 统一填充数值字符串 roleType")
    void groupModifyCurrencyBlockedAndRoleTypePopulatedEverywhere() {
        FortuneGroupAddCommand addCmd = new FortuneGroupAddCommand();
        addCmd.setGroupName("P0币种与角色组-" + System.nanoTime());
        addCmd.setDefaultCurrency("CNY");
        addCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(addCmd, 1L);

        FortuneGroupVo fromEnableList = fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> g.getGroupName().equals(addCmd.getGroupName()))
                .findFirst().orElseThrow();
        assertThat(fromEnableList.getRoleType()).isEqualTo(String.valueOf(RoleTypeEnum.OWNER.getValue()));

        FortuneGroupQuery groupPageQuery = new FortuneGroupQuery();
        groupPageQuery.setPageSize(500);
        FortuneGroupVo fromPage = fortuneGroupService.getFortuneGroupPage(groupPageQuery).getRows().stream()
                .filter(g -> g.getGroupId().equals(fromEnableList.getGroupId()))
                .findFirst().orElseThrow();
        assertThat(fromPage.getRoleType()).isEqualTo("1");

        FortuneGroupVo fromDetail = fortuneGroupService.getByGroupId(fromEnableList.getGroupId());
        assertThat(fromDetail).isNotNull();
        assertThat(fromDetail.getRoleType()).isEqualTo("1");
        assertThat(fromDetail.getRoleTypeDesc()).isEqualTo(RoleTypeEnum.OWNER.getDescription());

        // 篡改分组默认币种必须被拦截
        FortuneGroupModifyCommand modifyCurrency = new FortuneGroupModifyCommand();
        modifyCurrency.setGroupId(fromEnableList.getGroupId());
        modifyCurrency.setGroupName(addCmd.getGroupName());
        modifyCurrency.setDefaultCurrency("USD");
        modifyCurrency.setDefaultBookId(fromEnableList.getDefaultBookId());
        assertThatThrownBy(() -> fortuneGroupService.modify(modifyCurrency))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);

        assertThat(fortuneGroupService.getByGroupId(fromEnableList.getGroupId()).getDefaultCurrency()).isEqualTo("CNY");

        // 同币种（大小写不敏感）修改名称/备注正常放行
        FortuneGroupModifyCommand modifyName = new FortuneGroupModifyCommand();
        modifyName.setGroupId(fromEnableList.getGroupId());
        modifyName.setGroupName(addCmd.getGroupName() + "-改名");
        modifyName.setDefaultCurrency("cny");
        modifyName.setDefaultBookId(fromEnableList.getDefaultBookId());
        modifyName.setRemark("新备注");
        fortuneGroupService.modify(modifyName);
        assertThat(fortuneGroupService.getByGroupId(fromEnableList.getGroupId()).getGroupName())
                .endsWith("-改名");
    }

    @Test
    @DisplayName("BUG-02 & BUG-08 & BUG-12 & P2-1：账户期初余额双向对齐、停用/删除清理历史快照、清空账本默认账户悬空指针、删除后原子加余额抛错及 SQLite localtime 趋势查询")
    void accountLifecycleSnapshotsDefaultPointersAndSqliteTrends() {
        FortuneGroupVo group = createTestGroup("快照与账户生命周期组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        // P2-1a: 仅传 balance 或仅传 initialBalance 时双向同步
        FortuneAccountAddCommand onlyBalanceCmd = buildAccountAddCmd(groupId, "仅余额账户", new BigDecimal("500.00"), null);
        fortuneAccountService.add(onlyBalanceCmd);
        FortuneAccountEntity accA = findAccountByName(groupId, "仅余额账户");
        assertThat(accA.getBalance()).isEqualByComparingTo("500.00");
        assertThat(accA.getInitialBalance()).isEqualByComparingTo("500.00");

        FortuneAccountAddCommand onlyInitialCmd = buildAccountAddCmd(groupId, "仅期初账户", null, new BigDecimal("300.00"));
        fortuneAccountService.add(onlyInitialCmd);
        FortuneAccountEntity accB = findAccountByName(groupId, "仅期初账户");
        assertThat(accB.getBalance()).isEqualByComparingTo("300.00");
        assertThat(accB.getInitialBalance()).isEqualByComparingTo("300.00");

        // 绑定 accB 到账本 4 个默认账户槽位
        FortuneBookEntity bookEntity = fortuneBookRepo.getById(bookId);
        FortuneBookModifyCommand bookMod = new FortuneBookModifyCommand();
        bookMod.setBookId(bookId);
        bookMod.setGroupId(groupId);
        bookMod.setBookName(bookEntity.getBookName());
        bookMod.setDefaultCurrency(bookEntity.getDefaultCurrency());
        bookMod.setSort(1);
        bookMod.setDefaultExpenseAccountId(accB.getAccountId());
        bookMod.setDefaultIncomeAccountId(accB.getAccountId());
        bookMod.setDefaultTransferOutAccountId(accB.getAccountId());
        bookMod.setDefaultTransferInAccountId(accB.getAccountId());
        fortuneBookService.modify(bookMod);

        // 重算近 2 天快照
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate today = LocalDate.now();
        fortuneBalanceSnapshotService.rebuildDailySnapshots(List.of(accA.getAccountId(), accB.getAccountId()), today, yesterday);
        assertThat(countSnapshots(accA.getAccountId())).isGreaterThanOrEqualTo(1L);
        assertThat(countSnapshots(accB.getAccountId())).isGreaterThanOrEqualTo(1L);

        // BUG-12: SQLite localtime 净资产趋势与账户余额趋势 SQL 可正常执行且包含今日快照
        NetAssetsTrendQuery netTrendsQuery = new NetAssetsTrendQuery();
        netTrendsQuery.setPeriodType(1);
        List<FortuneLineVo> assetTrends = fortuneIncludeService.getNetAssetsTrend(groupId, netTrendsQuery);
        assertThat(assetTrends).isNotEmpty();

        AccountBalanceTrendQuery accTrendsQuery = new AccountBalanceTrendQuery();
        accTrendsQuery.setAccountId(accA.getAccountId());
        accTrendsQuery.setPeriodType(1);
        assertThat(fortuneIncludeService.getAccountBalanceTrend(accTrendsQuery)).isNotEmpty();

        // BUG-02b & P2-1b: 删除 accB 后，快照清零且账本 4 个默认账户指针清空为 null
        fortuneAccountService.moveToRecycleBin(groupId, accB.getAccountId());
        fortuneAccountService.remove(groupId, accB.getAccountId());
        assertThat(countSnapshots(accB.getAccountId())).isZero();

        FortuneBookEntity reloadedBook = fortuneBookRepo.getById(bookId);
        assertThat(reloadedBook.getDefaultExpenseAccountId()).isNull();
        assertThat(reloadedBook.getDefaultIncomeAccountId()).isNull();
        assertThat(reloadedBook.getDefaultTransferOutAccountId()).isNull();
        assertThat(reloadedBook.getDefaultTransferInAccountId()).isNull();

        // BUG-08: 对已逻辑删除账户调用 addBalanceAtomic 必须抛 COMMON_OBJECT_NOT_FOUND
        assertThatThrownBy(() -> fortuneAccountRepo.addBalanceAtomic(accB.getAccountId(), BigDecimal.TEN))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND);

        // BUG-02a: 将该组仅剩的快照账户 accA 停用后局部重算今日快照 -> 今日残留快照必须被清除（即使组内启用快照账户数为 0）
        fortuneAccountService.disable(groupId, accA.getAccountId());
        fortuneBalanceSnapshotService.rebuildDailySnapshots(List.of(accA.getAccountId()), today, today);
        long todayRemainingForAccA = fortuneBalanceSnapshotRepo.count(
                new LambdaQueryWrapper<FortuneBalanceSnapshotEntity>()
                        .eq(FortuneBalanceSnapshotEntity::getAccountId, accA.getAccountId())
                        .eq(FortuneBalanceSnapshotEntity::getSnapshotDate, today));
        assertThat(todayRemainingForAccA).isZero();
    }

    @Test
    @DisplayName("BUG-03 & BUG-07 & P2-5：balanceAdjust 遵循 group->account 锁序与大小写不敏感币种，FortuneBillDownloadVo 独立导出原币与折算金额")
    void balanceAdjustLockOrderCaseInsensitiveCurrencyAndDownloadVoColumns() {
        FortuneGroupVo group = createTestGroup("调账与导出组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        FortuneAccountAddCommand cmd = buildAccountAddCmd(groupId, "小写币种账户", new BigDecimal("100.00"), new BigDecimal("100.00"));
        fortuneAccountService.add(cmd);
        FortuneAccountEntity acc = findAccountByName(groupId, "小写币种账户");
        // 模拟历史小写币种记录
        acc.setCurrencyCode("cny");
        fortuneAccountRepo.updateById(acc);

        FortuneAccountAdjustCommand adjust = new FortuneAccountAdjustCommand();
        adjust.setBookId(bookId);
        adjust.setAccountId(acc.getAccountId());
        adjust.setBalance(new BigDecimal("260.50"));
        adjust.setTradeTime(LocalDateTime.now().minusMinutes(5));
        adjust.setTitle("盘点校准");
        fortuneAccountService.balanceAdjust(adjust);

        FortuneAccountEntity updated = fortuneAccountRepo.getById(acc.getAccountId());
        assertThat(updated.getBalance()).isEqualByComparingTo("260.50");

        // BUG-07: 验证跨币种账单导出 VO 原币金额不被 convertedAmount 覆盖
        FortuneBillBo billBo = new FortuneBillBo();
        billBo.setTitle("跨币种消费");
        billBo.setBillType(BillTypeEnum.EXPENSE.getValue());
        billBo.setAmount(new BigDecimal("100.00"));
        billBo.setConvertedAmount(new BigDecimal("725.40"));
        billBo.setBookConvertedAmount(new BigDecimal("725.40"));
        billBo.setCurrencyCode("USD");
        FortuneBillDownloadVo downloadVo = new FortuneBillDownloadVo(billBo);
        assertThat(downloadVo.getAmount()).isEqualByComparingTo("100.00");
        assertThat(downloadVo.getConvertedAmount()).isEqualByComparingTo("725.40");
        assertThat(downloadVo.getBookConvertedAmount()).isEqualByComparingTo("725.40");
    }

    @Test
    @DisplayName("BUG-04 & BUG-05：周期记账事务回滚不残留 Quartz 幽灵任务，事务提交后注册且按 group->rule 锁序执行入账")
    void recurringBillAfterCommitRollbackSafetyAndExecutionLockOrder() throws Exception {
        FortuneGroupVo group = createTestGroup("周期记账脑裂防护组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "周期扣款卡", new BigDecimal("1000.00"), new BigDecimal("1000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "周期扣款卡");
        FortuneCategoryModel expCat = addCategory(bookId, "房租物业", CategoryTypeEnum.EXPENSE);

        // 1. 事务回滚测试：验证 scheduleJob 延迟至 afterCommit，回滚后 RAMJobStore 无孤儿 Job
        List<Long> rolledBackIds = new ArrayList<>();
        transactionTemplate.executeWithoutResult(status -> {
            FortuneRecurringBillRuleAddCommand rbCmd = buildRecurringAddCommand(bookId, acc.getAccountId(), expCat.getCategoryId(), "回滚测试规则");
            fortuneRecurringBillService.addNewRule(rbCmd);
            FortuneRecurringBillRuleEntity transientEntity = fortuneRecurringBillRuleRepo.list(
                    new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                            .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                            .eq(FortuneRecurringBillRuleEntity::getRuleName, "回滚测试规则"))
                    .getFirst();
            rolledBackIds.add(transientEntity.getRuleId());
            status.setRollbackOnly();
        });
        assertThat(rolledBackIds).hasSize(1);
        JobKey rolledBackKey = new JobKey("RecurringBill_" + rolledBackIds.getFirst(), "RecurringBillGroup");
        assertThat(scheduler.checkExists(rolledBackKey)).isFalse();

        // 2. 正常提交后 Quartz 注册成功，且 executeRecurringBill 按 group->rule 锁序成功生成账单
        FortuneRecurringBillRuleAddCommand commitCmd = buildRecurringAddCommand(bookId, acc.getAccountId(), expCat.getCategoryId(), "正式月供规则");
        fortuneRecurringBillService.addNewRule(commitCmd);
        FortuneRecurringBillRuleEntity savedRule = fortuneRecurringBillRuleRepo.list(
                new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                        .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                        .eq(FortuneRecurringBillRuleEntity::getRuleName, "正式月供规则"))
                .getFirst();
        JobKey committedKey = new JobKey("RecurringBill_" + savedRule.getRuleId(), "RecurringBillGroup");
        assertThat(scheduler.checkExists(committedKey)).isTrue();

        Long generatedBillId = fortuneRecurringBillExecutor.executeRecurringBill(savedRule.getRuleId(), LocalDateTime.now());
        assertThat(generatedBillId).isNotNull().isPositive();
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("900.00");

        fortuneRecurringBillService.removeRule(bookId, savedRule.getRuleId());
        assertThat(scheduler.checkExists(committedKey)).isFalse();
    }

    @Test
    @DisplayName("BUG-06：FinanceOrderRequestService 仅将无回执的 DuplicateKeyException 映射为 ORDER_REQUEST_CONFLICT，其余 DataAccessException 原样上抛")
    void financeOrderRequestService_doesNotMaskNonDuplicateDataAccessExceptions() {
        FinanceOrderMutationService mutationService = mock(FinanceOrderMutationService.class);
        FortuneFinanceOrderRequestRepo requestRepo = mock(FortuneFinanceOrderRequestRepo.class);
        when(requestRepo.getOne(any(), any(Boolean.class))).thenReturn(null);
        when(requestRepo.getOne(any())).thenReturn(null);

        FinanceOrderRequestService service = new FinanceOrderRequestService(mutationService, requestRepo, new FinanceOrderRequestHasher());
        FinanceOrderCreateCommand cmd = new FinanceOrderCreateCommand();
        cmd.setBookId(1L);
        cmd.setRequestId(UUID.randomUUID().toString());
        cmd.setTitle("测试异常透传");
        cmd.setCounterpartyName("测试对象");
        cmd.setType(FinanceOrderTypeEnum.LOAN_OUT.getValue());

        // 非唯一键冲突（如锁超时/连接断开）必须原样抛出，绝不能伪装成 ORDER_REQUEST_CONFLICT
        doThrow(new QueryTimeoutException("SQLITE_BUSY timeout")).when(mutationService).executeCreate(any(), any());
        assertThatThrownBy(() -> service.create(cmd))
                .isInstanceOf(QueryTimeoutException.class)
                .hasMessageContaining("SQLITE_BUSY");

        // 唯一键冲突且无已提交回执时，正常映射为 ORDER_REQUEST_CONFLICT
        doThrow(new DuplicateKeyException("uk_book_request")).when(mutationService).executeCreate(any(), any());
        assertThatThrownBy(() -> service.create(cmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_REQUEST_CONFLICT);
    }

    @Test
    @DisplayName("BUG-09 & BUG-10 & P2-2 & P2-5(Reimburse) & Compat-P5：单据 V2 附件配额、分类收支类型校验、entries?billId 精确检索及历史 V0 流水防护")
    void financeOrderV2QuotaCategoryGuardBillIdFilterAndLegacyEntryProtection() throws Exception {
        FortuneGroupVo group = createTestGroup("单据V2与兼容补丁组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "报销主账户", new BigDecimal("5000.00"), new BigDecimal("5000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "报销主账户");
        FortuneCategoryModel expCat = addCategory(bookId, "差旅垫付", CategoryTypeEnum.EXPENSE);
        FortuneCategoryModel incCat = addCategory(bookId, "报销回款", CategoryTypeEnum.INCOME);

        FinanceOrderCreateCommand createCmd = new FinanceOrderCreateCommand();
        createCmd.setBookId(bookId);
        createCmd.setRequestId(UUID.randomUUID().toString());
        createCmd.setTitle("深圳出差报销单");
        createCmd.setCounterpartyName("公司财务部");
        createCmd.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        FinanceOrderMutationVo created = financeOrderRequestService.create(createCmd);
        Long orderId = created.getOrderId();

        // BUG-10: 垫付(7) 传入收入分类 incCat 必须被拦截
        FinanceOrderEntryCommand badCatEntry = new FinanceOrderEntryCommand();
        badCatEntry.setBookId(bookId);
        badCatEntry.setOrderId(orderId);
        badCatEntry.setRequestId(UUID.randomUUID().toString());
        badCatEntry.setExpectedVersion(0L);
        badCatEntry.setTitle("错误分类垫付");
        badCatEntry.setTradeTime(LocalDateTime.now());
        badCatEntry.setBillType(BillTypeEnum.ADVANCE.getValue());
        badCatEntry.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
        badCatEntry.setAccountId(acc.getAccountId());
        badCatEntry.setConfirm(Boolean.TRUE);
        badCatEntry.setInclude(Boolean.TRUE);
        badCatEntry.setCategoryAmountPair(List.of(new CategoryAmountDTO(incCat.getCategoryId(), new BigDecimal("200.00"))));

        assertThatThrownBy(() -> financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(badCatEntry)
                .requestId(badCatEntry.getRequestId())
                .expectedVersion(0L)
                .build()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_REFERENCE_INVALID);

        // BUG-09: 单笔分录上传超过 10 个附件必须被 FortuneFileService 配额拦截
        List<MultipartFile> elevenFiles = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            elevenFiles.add(new MockMultipartFile("files", "r" + i + ".png", "image/png",
                    new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47}));
        }
        FinanceOrderEntryCommand quotaEntry = new FinanceOrderEntryCommand();
        quotaEntry.setBookId(bookId);
        quotaEntry.setOrderId(orderId);
        quotaEntry.setRequestId(UUID.randomUUID().toString());
        quotaEntry.setExpectedVersion(0L);
        quotaEntry.setTitle("超配额附件垫付");
        quotaEntry.setTradeTime(LocalDateTime.now());
        quotaEntry.setBillType(BillTypeEnum.ADVANCE.getValue());
        quotaEntry.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
        quotaEntry.setAccountId(acc.getAccountId());
        quotaEntry.setConfirm(Boolean.TRUE);
        quotaEntry.setInclude(Boolean.TRUE);
        quotaEntry.setCategoryAmountPair(List.of(new CategoryAmountDTO(expCat.getCategoryId(), new BigDecimal("200.00"))));

        assertThatThrownBy(() -> financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(quotaEntry)
                .fileList(elevenFiles)
                .requestId(quotaEntry.getRequestId())
                .expectedVersion(0L)
                .build()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // 正常写入 2 笔分录（垫付 300 + 报销 100）
        quotaEntry.setRequestId(UUID.randomUUID().toString());
        FinanceOrderMutationVo entry1 = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(quotaEntry)
                .fileList(List.of())
                .requestId(quotaEntry.getRequestId())
                .expectedVersion(0L)
                .build());

        FinanceOrderEntryCommand reimburseEntry = new FinanceOrderEntryCommand();
        reimburseEntry.setBookId(bookId);
        reimburseEntry.setOrderId(orderId);
        reimburseEntry.setRequestId(UUID.randomUUID().toString());
        reimburseEntry.setExpectedVersion(entry1.getVersion());
        reimburseEntry.setTitle("部分报销回款");
        reimburseEntry.setTradeTime(LocalDateTime.now());
        reimburseEntry.setBillType(BillTypeEnum.REIMBURSE.getValue());
        reimburseEntry.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
        reimburseEntry.setAccountId(acc.getAccountId());
        reimburseEntry.setConfirm(Boolean.TRUE);
        reimburseEntry.setInclude(Boolean.TRUE);
        reimburseEntry.setCategoryAmountPair(List.of(new CategoryAmountDTO(incCat.getCategoryId(), new BigDecimal("100.00"))));
        FinanceOrderMutationVo entry2 = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(reimburseEntry)
                .fileList(List.of())
                .requestId(reimburseEntry.getRequestId())
                .expectedVersion(entry1.getVersion())
                .build());

        // Compat-P5: GET /fortune/finance/order/v2/{bookId}/{orderId}/entries?billId={entry2.billId}&entryStatus=ALL 精确命中单条
        String jsonResp = mockMvc.perform(get("/fortune/finance/order/v2/{bookId}/{orderId}/entries", bookId, orderId)
                        .param("billId", String.valueOf(entry2.getBillId()))
                        .param("entryStatus", "ALL"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = JacksonUtil.from(jsonResp, JsonNode.class);
        assertThat(root.get("code").asInt()).isZero();
        assertThat(root.at("/data/total").asLong()).isEqualTo(1L);
        assertThat(root.at("/data/rows/0/billId").asLong()).isEqualTo(entry2.getBillId());

        // P2-2: 模拟一条 orderLedgerVersion = 0 的历史待确认流水：allowedActions 仅允许 ["COPY"]，且不计入 V2 countPendingReadyEntries
        FortuneBillEntity legacyBill = new FortuneBillEntity();
        legacyBill.setBookId(bookId);
        legacyBill.setOrderId(orderId);
        legacyBill.setTitle("V0历史未确认报销");
        legacyBill.setTradeTime(LocalDateTime.now());
        legacyBill.setBillType(BillTypeEnum.REIMBURSE.getValue());
        legacyBill.setAmount(new BigDecimal("50.00"));
        legacyBill.setConvertedAmount(new BigDecimal("50.00"));
        legacyBill.setBookConvertedAmount(new BigDecimal("50.00"));
        legacyBill.setConfirm(Boolean.FALSE);
        legacyBill.setInclude(Boolean.TRUE);
        legacyBill.setRecycleBin(Boolean.FALSE);
        legacyBill.setOrderLedgerVersion(0);
        fortuneBillRepo.save(legacyBill);

        FortuneFinanceOrderEntity orderEntity = fortuneFinanceOrderRepo.getById(orderId);
        FinanceOrderEntryVo legacyEntryVo = financeOrderEntryAssembler.build(orderEntity, legacyBill, true);
        assertThat(legacyEntryVo.getAllowedActions()).containsExactly("COPY");
        assertThat(fortuneFinanceOrderMapper.countPendingReadyEntries(bookId, "READY")).isZero();

        // P2-5: ReimburseStrategy 在非 V1 分支必须校验单据处于 USING 状态（对 INIT/CLOSE 状态拒绝）
        FortuneFinanceOrderEntity closedOrderEntity = new FortuneFinanceOrderEntity();
        closedOrderEntity.setBookId(bookId);
        closedOrderEntity.setTitle("已关闭历史报销单");
        closedOrderEntity.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        closedOrderEntity.setStatus(FinanceOrderStatusEnum.CLOSE.getValue());
        closedOrderEntity.setOutAmount(new BigDecimal("100.00"));
        closedOrderEntity.setInAmount(BigDecimal.ZERO);
        fortuneFinanceOrderRepo.save(closedOrderEntity);

        legacyBill.setOrderId(closedOrderEntity.getOrderId());
        fortuneBillRepo.updateById(legacyBill);
        FortuneBillModel legacyBillModel = fortuneBillFactory.loadById(legacyBill.getBillId());
        FortuneBillAddCommand legacyCmd = new FortuneBillAddCommand();
        legacyCmd.setBookId(bookId);
        legacyCmd.setOrderId(closedOrderEntity.getOrderId());
        BillStrategyContext ctx = new BillStrategyContext();
        ctx.setCommand(legacyCmd);
        ctx.setBillModel(legacyBillModel);
        assertThatThrownBy(() -> reimburseStrategy.operateFinanceOrder(ctx))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_USING_STATUS_ERROR);
    }

    @Test
    @DisplayName("Compat-P3：PATCH /fortune/goods/keeper/{bookId}/{goodsKeeperId}/incrementUsage 原子 +1、保留原附件且拒绝非按次/退役归物")
    void goodsKeeperIncrementUsageAtomicPreservesAttachmentsAndGuardsStatus() throws Exception {
        FortuneGroupVo group = createTestGroup("归物快捷加一测试组");
        Long bookId = group.getDefaultBookId();
        FortuneCategoryModel cat = addCategory(bookId, "数码外设", CategoryTypeEnum.EXPENSE);

        MockMultipartFile receiptImg = new MockMultipartFile(
                "files", "invoice.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A});

        FortuneGoodsKeeperAddCommand addByTimes = new FortuneGoodsKeeperAddCommand();
        addByTimes.setBookId(bookId);
        addByTimes.setCategoryId(cat.getCategoryId());
        addByTimes.setGoodsName("相机镜头租赁卡");
        addByTimes.setPrice(new BigDecimal("300.00"));
        addByTimes.setPurchaseDate(LocalDate.now().minusDays(5));
        addByTimes.setUseByTimes(Boolean.TRUE);
        addByTimes.setUsageNum(1L);
        addByTimes.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        addByTimes.setFileList(List.of(receiptImg));
        fortuneGoodsKeeperService.add(addByTimes);

        Long keeperByTimesId = fortuneGoodsKeeperService.getGoodsKeeperStatistics(bookId) != null
                ? findGoodsKeeperIdByName(bookId, "相机镜头租赁卡")
                : findGoodsKeeperIdByName(bookId, "相机镜头租赁卡");
        assertThat(fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeperByTimesId)).hasSize(1);

        // PATCH /incrementUsage -> usageNum: 1 -> 2, dailyAverageCost: 300 / 2 = 150.00, 附件数仍为 1
        String resp = mockMvc.perform(patch("/fortune/goods/keeper/{bookId}/{goodsKeeperId}/incrementUsage",
                        bookId, keeperByTimesId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode json = JacksonUtil.from(resp, JsonNode.class);
        assertThat(json.get("code").asInt()).isZero();
        assertThat(json.at("/data/goodsKeeperId").asLong()).isEqualTo(keeperByTimesId);
        assertThat(json.at("/data/usageNum").asLong()).isEqualTo(2L);
        assertThat(new BigDecimal(json.at("/data/dailyAverageCost").asText())).isEqualByComparingTo("150.00");
        assertThat(fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeperByTimesId)).hasSize(1);

        // 非按次计费归物调用 incrementUsage 必须返回不支持操作
        FortuneGoodsKeeperAddCommand addByDays = new FortuneGoodsKeeperAddCommand();
        addByDays.setBookId(bookId);
        addByDays.setCategoryId(cat.getCategoryId());
        addByDays.setGoodsName("人体工学椅");
        addByDays.setPrice(new BigDecimal("1200.00"));
        addByDays.setPurchaseDate(LocalDate.now().minusDays(10));
        addByDays.setUseByTimes(Boolean.FALSE);
        addByDays.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        fortuneGoodsKeeperService.add(addByDays);
        Long keeperByDaysId = findGoodsKeeperIdByName(bookId, "人体工学椅");

        assertThatThrownBy(() -> fortuneGoodsKeeperService.incrementUsage(bookId, keeperByDaysId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
    }

    @Test
    @DisplayName("Compat-P4 & P2-3 & P2-4 & P2-5：billTypes 多选优先与非法值拦截（覆盖 getPage 与 getBillStatistics）、fileInclude、热力图不受 startDate 截断、回导 SQL 下推及标签/成员去重")
    void billQueryMultiTypesFileIncludeHeatmapExportPushdownAndDistinctRelations() {
        FortuneGroupVo group = createTestGroup("账单多选与报表修复组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "日常钱包", new BigDecimal("2000.00"), new BigDecimal("2000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "日常钱包");
        FortuneCategoryModel expCat = addCategory(bookId, "餐饮美食", CategoryTypeEnum.EXPENSE);
        FortuneCategoryModel incCat = addCategory(bookId, "兼职稿费", CategoryTypeEnum.INCOME);

        FortuneTagAddCommand tagCmd = new FortuneTagAddCommand();
        tagCmd.setBookId(bookId);
        tagCmd.setTagName("外勤");
        tagCmd.setParentId(-1L);
        tagCmd.setCanExpense(Boolean.TRUE);
        tagCmd.setCanIncome(Boolean.TRUE);
        tagCmd.setCanTransfer(Boolean.TRUE);
        tagCmd.setEnable(Boolean.TRUE);
        FortuneTagModel tag = fortuneTagService.add(tagCmd);

        FortuneMemberAddCommand memCmd = new FortuneMemberAddCommand();
        memCmd.setBookId(bookId);
        memCmd.setMemberName("本人");
        memCmd.setEnable(Boolean.TRUE);
        fortuneMemberService.add(memCmd);
        FortuneMemberEntity member = fortuneMemberRepo.getEnableMemberList(bookId).getFirst();

        // 1. 新增带附件且含重复 tagId/memberId 的支出流水（100.00）
        FortuneBillAddCommand expBill = new FortuneBillAddCommand();
        expBill.setBookId(bookId);
        expBill.setAccountId(acc.getAccountId());
        expBill.setBillType(BillTypeEnum.EXPENSE.getValue());
        expBill.setTitle("年初午餐");
        expBill.setTradeTime(LocalDateTime.of(LocalDate.now().getYear(), 1, 15, 12, 30));
        expBill.setConfirm(Boolean.TRUE);
        expBill.setInclude(Boolean.TRUE);
        expBill.setCategoryAmountPair(List.of(new CategoryAmountDTO(expCat.getCategoryId(), new BigDecimal("100.00"))));
        expBill.setTagIdList(List.of(tag.getTagId(), tag.getTagId()));
        expBill.setMemberIdList(List.of(member.getMemberId(), member.getMemberId()));
        MockMultipartFile billPic = new MockMultipartFile("files", "lunch.png", "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});
        expBill.setFileList(List.of(billPic));
        fortuneBillService.add(expBill);

        // 2. 新增无附件收入流水（300.00）+ 一笔余额调整流水（不应出现在可回导导出中）
        FortuneBillAddCommand incBill = new FortuneBillAddCommand();
        incBill.setBookId(bookId);
        incBill.setAccountId(acc.getAccountId());
        incBill.setBillType(BillTypeEnum.INCOME.getValue());
        incBill.setTitle("年中稿费");
        incBill.setTradeTime(LocalDateTime.of(LocalDate.now().getYear(), 6, 10, 18, 0));
        incBill.setConfirm(Boolean.TRUE);
        incBill.setInclude(Boolean.TRUE);
        incBill.setCategoryAmountPair(List.of(new CategoryAmountDTO(incCat.getCategoryId(), new BigDecimal("300.00"))));
        fortuneBillService.add(incBill);

        FortuneAccountAdjustCommand adjust = new FortuneAccountAdjustCommand();
        adjust.setBookId(bookId);
        adjust.setAccountId(acc.getAccountId());
        adjust.setBalance(new BigDecimal("2250.00"));
        adjust.setTradeTime(LocalDateTime.of(LocalDate.now().getYear(), 6, 11, 9, 0));
        fortuneAccountService.balanceAdjust(adjust);

        // P2-5: 验证重复传入的 tagId 与 memberId 落库已去重（仅 1 条关联）
        FortuneBillQuery findExp = new FortuneBillQuery();
        findExp.setBookId(bookId);
        findExp.setBillType(BillTypeEnum.EXPENSE.getValue());
        Long expBillId = fortuneBillService.getPage(findExp).getRows().getFirst().getBillId();
        assertThat(fortuneTagRelationMapper.selectCount(new LambdaQueryWrapper<FortuneTagRelationEntity>()
                .eq(FortuneTagRelationEntity::getBillId, expBillId))).isEqualTo(1L);
        assertThat(fortuneMemberRelationMapper.selectCount(new LambdaQueryWrapper<FortuneMemberRelationEntity>()
                .eq(FortuneMemberRelationEntity::getBillId, expBillId))).isEqualTo(1L);

        // Compat-P4: billTypes 非空时优先走 IN 并忽略单值 billType=4(ADJUST)，同时覆盖 getPage 与 getBillStatistics
        FortuneBillQuery multiQuery = new FortuneBillQuery();
        multiQuery.setBookId(bookId);
        multiQuery.setBillType(BillTypeEnum.ADJUST.getValue());
        multiQuery.setBillTypes(List.of(BillTypeEnum.EXPENSE.getValue(), BillTypeEnum.INCOME.getValue(), BillTypeEnum.EXPENSE.getValue()));
        PageDTO<FortuneBillBo> multiPage = fortuneBillService.getPage(multiQuery);
        assertThat(multiPage.getTotal()).isEqualTo(2L);

        BillStatisticsVo stats = fortuneBillService.getBillStatistics(multiQuery);
        assertThat(stats.getExpense()).isEqualByComparingTo("100.00");
        assertThat(stats.getIncome()).isEqualByComparingTo("300.00");

        // Compat-P4: 非法 billTypes 值在 addQueryCondition() 内直接拦截（覆盖无 @Valid 的 getBillStatistics）
        FortuneBillQuery illegalTypeQuery = new FortuneBillQuery();
        illegalTypeQuery.setBookId(bookId);
        illegalTypeQuery.setBillTypes(List.of(1, 999));
        assertThatThrownBy(() -> fortuneBillService.getBillStatistics(illegalTypeQuery))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // P2-4b: fileInclude 过滤有票据/无票据流水
        FortuneBillQuery withFileQuery = new FortuneBillQuery();
        withFileQuery.setBookId(bookId);
        withFileQuery.setFileInclude(Boolean.TRUE);
        assertThat(fortuneBillService.getPage(withFileQuery).getTotal()).isEqualTo(1L);

        FortuneBillQuery withoutFileQuery = new FortuneBillQuery();
        withoutFileQuery.setBookId(bookId);
        withoutFileQuery.setFileInclude(Boolean.FALSE);
        assertThat(fortuneBillService.getPage(withoutFileQuery).getTotal()).isEqualTo(2L);

        // P2-4a: getCalendarHeatmap 即使前端残留 startDate=6月1日，也必须返回包含 1 月 15 日流水的全年热力图
        CalendarHeatmapQuery heatmapQuery = new CalendarHeatmapQuery();
        heatmapQuery.setBookId(bookId);
        heatmapQuery.setYear(LocalDate.now().getYear());
        heatmapQuery.setStartDate(LocalDate.of(LocalDate.now().getYear(), 6, 1));
        List<HeatmapVo> heatmap = fortuneIncludeService.getCalendarHeatmap(heatmapQuery);
        String jan15 = LocalDate.of(LocalDate.now().getYear(), 1, 15).toString();
        HeatmapVo jan15Point = heatmap.stream().filter(pt -> jan15.equals(pt.getDate())).findFirst().orElseThrow();
        assertThat(jan15Point.getAmount()).isEqualByComparingTo("100.00");

        // P2-3: listImportExcelRows 下推过滤排除 ADJUST 流水，仅导出 2 条可回导收支流水
        FortuneBillQuery exportQuery = new FortuneBillQuery();
        exportQuery.setBookId(bookId);
        List<FortuneBillImportExcelVo> exportRows = fortuneBillService.listImportExcelRows(exportQuery);
        assertThat(exportRows).hasSize(2);
    }

    @Test
    @DisplayName("BUG-11 & Compat-P1 & P2-6 & P2-7：登录 /getConfig 返回 registerEnabled、ConfigModel 拦截脏 JSON、超限上传友好报错及 RSA 注册/改密支持")
    void systemConfigLoginRegisterEnabledUploadInterceptorAndRsaPasswordSupport() {
        // Compat-P1: LoginService.getConfig() 返回 service/login/dto/ConfigDTO.registerEnabled
        com.fortuneboot.service.login.dto.ConfigDTO loginConfig = loginService.getConfig();
        assertThat(loginConfig).isNotNull();
        assertThat(loginConfig.getRegisterEnabled()).isNotNull();

        // BUG-11: ConfigModel.loadUpdateCommand / validateConfigOptionsOnWrite 拦截非法 JSON，domain/dto/ConfigDTO 读取脏数据安全降级
        SysConfigEntity dirtyEntity = new SysConfigEntity();
        dirtyEntity.setConfigId(99999);
        dirtyEntity.setConfigName("测试配置");
        dirtyEntity.setConfigKey("test.dirty");
        dirtyEntity.setConfigValue("true");
        dirtyEntity.setConfigOptions("{broken-json");
        com.fortuneboot.domain.dto.ConfigDTO safeReadDto = new com.fortuneboot.domain.dto.ConfigDTO(dirtyEntity);
        assertThat(safeReadDto.getConfigOptions()).isEmpty();

        ConfigModel writeModel = new ConfigModel(sysConfigRepo);
        ConfigAddCommand badConfigCmd = new ConfigAddCommand();
        badConfigCmd.setConfigName("坏参数");
        badConfigCmd.setConfigKey("test.bad.options");
        badConfigCmd.setConfigValue("true");
        badConfigCmd.setConfigOptions("[unclosed");
        assertThatThrownBy(() -> writeModel.loadAddCommand(badConfigCmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // P2-6a & P2-6b: UpdateProfileCommand 长度/邮箱校验 & GlobalExceptionInterceptor MaxUploadSizeExceededException 处理
        UpdateProfileCommand badProfile = new UpdateProfileCommand();
        badProfile.setUserId(1L);
        badProfile.setNickname("a".repeat(40));
        badProfile.setEmail("not-an-email");
        Set<ConstraintViolation<UpdateProfileCommand>> violations = validator.validate(badProfile);
        assertThat(violations).hasSizeGreaterThanOrEqualTo(2);

        ResponseDTO<?> maxUploadResp = globalExceptionInterceptor.handleMaxUploadSizeExceededException(
                new MaxUploadSizeExceededException(10 * 1024 * 1024L), new MockHttpServletRequest());
        assertThat(maxUploadResp.getCode()).isNotEqualTo(0);
        assertThat(maxUploadResp.getMsg()).contains("超过");

        // P2-7: RSA 加密注册与修改密码支持（与 POST /login 保持一致）
        SysRoleEntity registerRole = sysRoleRepo.list(new LambdaQueryWrapper<SysRoleEntity>()
                .eq(SysRoleEntity::getAllowRegister, Boolean.TRUE)
                .eq(SysRoleEntity::getStatus, 1)).stream().findFirst().orElseGet(() -> {
            SysRoleEntity r = new SysRoleEntity();
            r.setRoleName("测试注册角色");
            r.setRoleKey("reg_test_" + System.nanoTime());
            r.setRoleSort(99);
            r.setDataScope(1);
            r.setStatus(1);
            r.setAllowRegister(Boolean.TRUE);
            sysRoleRepo.save(r);
            return r;
        });

        String rsaCipherInitPwd = Base64.encode(SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                .encrypt("InitPass#2026".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));

        SysConfigEntity regCfg = sysConfigRepo.list(new LambdaQueryWrapper<SysConfigEntity>()
                .eq(SysConfigEntity::getConfigKey, "sys.account.registerUser")).getFirst();
        String prevRegVal = regCfg.getConfigValue();
        SysConfigEntity capCfg = sysConfigRepo.list(new LambdaQueryWrapper<SysConfigEntity>()
                .eq(SysConfigEntity::getConfigKey, "sys.account.captchaOnOff")).getFirst();
        String prevCapVal = capCfg.getConfigValue();
        regCfg.setConfigValue("true");
        sysConfigRepo.updateById(regCfg);
        capCfg.setConfigValue("false");
        sysConfigRepo.updateById(capCfg);
        com.fortuneboot.service.cache.CacheCenter.configCache.invalidate("sys.account.registerUser");
        com.fortuneboot.service.cache.CacheCenter.configCache.invalidate("sys.account.captchaOnOff");

        RegisterCommand regCmd = new RegisterCommand();
        try {
            regCmd.setUsername("rsa_user_" + (System.nanoTime() % 1_000_000));
            regCmd.setNickname("RSA用户");
            regCmd.setRoleId(registerRole.getRoleId());
            regCmd.setPassword(rsaCipherInitPwd);
            regCmd.setRsaEncrypted(Boolean.TRUE);
            loginRest.register(regCmd);
        } finally {
            regCfg.setConfigValue(prevRegVal);
            sysConfigRepo.updateById(regCfg);
            capCfg.setConfigValue(prevCapVal);
            sysConfigRepo.updateById(capCfg);
            com.fortuneboot.service.cache.CacheCenter.configCache.invalidate("sys.account.registerUser");
            com.fortuneboot.service.cache.CacheCenter.configCache.invalidate("sys.account.captchaOnOff");
        }

        SysUserEntity createdUser = sysUserRepo.getUserByUserName(regCmd.getUsername());
        assertThat(createdUser).isNotNull();
        assertThat(AuthenticationUtils.matchesPassword("InitPass#2026", createdUser.getPassword())).isTrue();

        // RSA 加密修改密码：过短明文（<6位）加密后也必须被拦截
        String rsaTooShort = Base64.encode(SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                .encrypt("123".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
        UpdateUserPasswordCommand shortPwdCmd = new UpdateUserPasswordCommand();
        shortPwdCmd.setUserId(createdUser.getUserId());
        shortPwdCmd.setOldPassword(rsaCipherInitPwd);
        shortPwdCmd.setNewPassword(rsaTooShort);
        shortPwdCmd.setRsaEncrypted(Boolean.TRUE);
        assertThatThrownBy(() -> userApplicationService.updatePasswordBySelf(
                new SystemLoginUser(createdUser.getUserId(), false, createdUser.getUsername(), createdUser.getPassword(), null),
                shortPwdCmd))
                .isInstanceOf(ApiException.class);

        // RSA 加密修改密码：合法新密码成功更新
        String rsaNewPwd = Base64.encode(SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                .encrypt("NextPass#2027".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
        UpdateUserPasswordCommand validPwdCmd = new UpdateUserPasswordCommand();
        validPwdCmd.setUserId(createdUser.getUserId());
        validPwdCmd.setOldPassword(rsaCipherInitPwd);
        validPwdCmd.setNewPassword(rsaNewPwd);
        validPwdCmd.setRsaEncrypted(Boolean.TRUE);
        userApplicationService.updatePasswordBySelf(
                new SystemLoginUser(createdUser.getUserId(), false, createdUser.getUsername(), createdUser.getPassword(), null),
                validPwdCmd);

        SysUserEntity updatedUser = sysUserRepo.getById(createdUser.getUserId());
        assertThat(AuthenticationUtils.matchesPassword("NextPass#2027", updatedUser.getPassword())).isTrue();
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

    private long countSnapshots(Long accountId) {
        return fortuneBalanceSnapshotRepo.count(new LambdaQueryWrapper<FortuneBalanceSnapshotEntity>()
                .eq(FortuneBalanceSnapshotEntity::getAccountId, accountId));
    }

    private FortuneRecurringBillRuleAddCommand buildRecurringAddCommand(Long bookId, Long accountId,
                                                                        Long categoryId, String ruleName) {
        FortuneBillAddCommand billReq = new FortuneBillAddCommand();
        billReq.setBookId(bookId);
        billReq.setAccountId(accountId);
        billReq.setBillType(BillTypeEnum.EXPENSE.getValue());
        billReq.setTitle(ruleName + "-账单");
        billReq.setAmount(new BigDecimal("100.00"));
        billReq.setConfirm(Boolean.TRUE);
        billReq.setInclude(Boolean.TRUE);
        billReq.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal("100.00"))));

        FortuneRecurringBillRuleAddCommand cmd = new FortuneRecurringBillRuleAddCommand();
        cmd.setBookId(bookId);
        cmd.setRuleName(ruleName);
        cmd.setCronExpression("0 0 8 1 * ?");
        cmd.setEnable(Boolean.TRUE);
        cmd.setStartDate(LocalDate.now().minusDays(1));
        cmd.setRecoveryStrategy(1);
        cmd.setBillRequest(billReq);
        return cmd;
    }

    private Long findGoodsKeeperIdByName(Long bookId, String goodsName) {
        com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery q =
                new com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery();
        q.setBookId(bookId);
        return fortuneGoodsKeeperService.getPage(q).getRows().stream()
                .filter(item -> goodsName.equals(item.getGoodsName()))
                .findFirst().orElseThrow().getGoodsKeeperId();
    }
}
