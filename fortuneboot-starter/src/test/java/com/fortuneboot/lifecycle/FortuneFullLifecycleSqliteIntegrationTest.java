package com.fortuneboot.lifecycle;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.baomidou.mybatisplus.core.metadata.IPage;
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
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberModifyCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeAddCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderTransitionCommand;
import com.fortuneboot.domain.command.user.DeleteAccountCommand;
import com.fortuneboot.domain.command.user.RegisterCommand;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.common.dto.TokenDTO;
import com.fortuneboot.domain.dto.RoleDTO;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.query.fortune.FortuneAccountQuery;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.FortuneBookQuery;
import com.fortuneboot.domain.query.fortune.FortuneCategoryQuery;
import com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.query.fortune.FortuneMemberQuery;
import com.fortuneboot.domain.query.fortune.FortunePayeeQuery;
import com.fortuneboot.domain.query.fortune.FortuneRecurringBillRuleQuery;
import com.fortuneboot.domain.query.fortune.FortuneTagQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderPageQuery;
import com.fortuneboot.domain.vo.fortune.FortuneBookVo;
import com.fortuneboot.domain.vo.fortune.FortuneCategoryVo;
import com.fortuneboot.domain.vo.fortune.FortuneFileVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperVo;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.FortuneMemberVo;
import com.fortuneboot.domain.vo.fortune.FortuneTagVo;
import com.fortuneboot.domain.vo.fortune.FortuneUserGroupRelationVo;
import com.fortuneboot.domain.vo.fortune.include.BillIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.BillStatisticsVo;
import com.fortuneboot.domain.vo.fortune.include.BillTrendsQuery;
import com.fortuneboot.domain.vo.fortune.include.CalendarHeatmapQuery;
import com.fortuneboot.domain.vo.fortune.include.CategoryIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.CreditCardVo;
import com.fortuneboot.domain.vo.fortune.include.DashboardQuery;
import com.fortuneboot.domain.vo.fortune.include.DashboardVo;
import com.fortuneboot.domain.vo.fortune.include.FortuneAssetsLiabilitiesVo;
import com.fortuneboot.domain.vo.fortune.include.IncomeExpenseCalendarQuery;
import com.fortuneboot.domain.vo.fortune.include.IncomeExpenseCalendarVo;
import com.fortuneboot.domain.vo.fortune.include.PayeeIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.TagIncludeQuery;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderDetailVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderSummaryVo;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.integrationTest.IntegrationTestApplication;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.rest.common.LoginRest;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneIncludeService;
import com.fortuneboot.service.fortune.FortuneMemberService;
import com.fortuneboot.service.fortune.FortunePayeeService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import com.fortuneboot.service.fortune.order.FinanceOrderQueryService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.login.command.LoginCommand;
import com.fortuneboot.service.login.dto.CaptchaDTO;
import com.fortuneboot.service.system.UserApplicationService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 账号全生命周期端到端 SQLite 闭环集成测试：
 * 覆盖 注册 -> 登录 -> 分组/协作成员 -> 账本 -> 全类型账户及开关/调账 -> 三级分类/标签树及级联 -> 交易对象/成员 ->
 * 空数据零值查询校验 -> 全场景账单创建（支出/拆分分类/手续费优惠/附件/外币折算/收入/跨币种转账/待确认/不计入统计） ->
 * 全场景修改与确认/统计切换 -> 单据(FinanceOrder) -> 归物及数据库附件持久化 -> 周期记账及引用守卫 ->
 * 全量删除回滚对账 -> 账号自助注销及零孤儿数据校验。
 */
@DisplayName("全生命周期端到端 SQLite 闭环集成测试")
class FortuneFullLifecycleSqliteIntegrationTest extends AbstractSqliteIntegrationTest {

    private static final Path TEMP_DIR = createTempDirectory("fortuneboot-full-lifecycle-");
    private static final Path SQLITE_DB = TEMP_DIR.resolve("fortuneboot-lifecycle.db");
    private static final Path FILE_BASE_DIR = TEMP_DIR.resolve("files");





    @Autowired
    private LoginRest loginRest;
    @Autowired
    private CacheService cacheService;
    @Autowired
    private UserApplicationService userApplicationService;
    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneUserGroupRelationService userGroupRelationService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneTagService fortuneTagService;
    @Autowired
    private FortunePayeeService fortunePayeeService;
    @Autowired
    private FortuneMemberService fortuneMemberService;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneIncludeService fortuneIncludeService;
    @Autowired
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;
    @Autowired
    private FinanceOrderQueryService financeOrderQueryService;
    @Autowired
    private ApplicationScopeBo applicationScopeBo;
    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;
    @Autowired
    private FortuneBookRepo fortuneBookRepo;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneBillRepo fortuneBillRepo;
    @Autowired
    private FortuneFileRepo fortuneFileRepo;
    @Autowired
    private FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private List<CurrencyTemplateBo> originalCurrencyTemplates;

    @BeforeEach
    void captureOriginalCurrencyTemplates() {
        originalCurrencyTemplates = applicationScopeBo.getCurrencyTemplateBoList();
    }

    @AfterEach
    void restoreOriginalCurrencyTemplates() {
        if (originalCurrencyTemplates != null) {
            applicationScopeBo.setCurrencyTemplateBoList(originalCurrencyTemplates);
        }
    }

    @Test
    @DisplayName("完整账号闭环：注册->登录->全要素创建->空查询与统计->全开关与修改->单据/归物附件/周期记账->删除对账->自助注销零残留")
    void fullAccountLifecycle_fromRegisterToSelfDelete_maintainsStrictDataAndBalanceConsistency() throws Exception {
        // 固定确定性汇率基准：1 USD = 7.20 CNY = 150.00 JPY，消除汇率浮动对精确财务对账的干扰
        applicationScopeBo.setCurrencyTemplateBoList(List.of(
                new CurrencyTemplateBo(1L, "USD", new BigDecimal("1.00")),
                new CurrencyTemplateBo(2L, "CNY", new BigDecimal("7.20")),
                new CurrencyTemplateBo(3L, "JPY", new BigDecimal("150.00"))
        ));

        // =====================================================================
        // 阶段 1：公开注册主账号 + 协作账号，并验证异步默认分组/模板账本初始化与 RSA 登录
        // =====================================================================
        String mainUsername = "lifecycle_owner";
        String mainRawPwd = "Owner#2026!Safe";
        String collabUsername = "lifecycle_collab";
        String collabRawPwd = "Collab#2026!Safe";

        assertThat(loginRest.checkUserNameRepeat(mainUsername).getData()).isFalse();
        List<RoleDTO> registerRoles = loginRest.getAllowRegisterRoles().getData();
        assertThat(registerRoles).isNotEmpty();
        Long commonRoleId = registerRoles.get(0).getRoleId();

        registerViaPublicApi(mainUsername, "全流程主理人", mainRawPwd, commonRoleId);
        registerViaPublicApi(collabUsername, "家庭协作成员", collabRawPwd, commonRoleId);
        assertThat(loginRest.checkUserNameRepeat(mainUsername).getData()).isTrue();

        // 登录主账号（使用服务端 RSA 公钥加密密码 + 实时图形验证码）
        TokenDTO tokenDto = loginViaPublicApi(mainUsername, mainRawPwd);
        assertThat(tokenDto.getToken()).isNotBlank();
        SystemLoginUser mainLoginUser = AuthenticationUtils.getSystemLoginUser();
        Long mainUserId = mainLoginUser.getUserId();
        assertThat(mainLoginUser.getUsername()).isEqualTo(mainUsername);

        // 等待注册成功后的 @Async + @TransactionalEventListener 默认分组与账本初始化完成
        Long initialDefaultGroupId = awaitDefaultGroupCreated(mainUserId);
        assertThat(initialDefaultGroupId).isNotNull();
        List<FortuneBookEntity> initBooks = fortuneBookService.getByGroupId(initialDefaultGroupId);
        assertThat(initBooks).hasSize(1);

        // 修改个人资料并校验生效
        UpdateProfileCommand profileCmd = new UpdateProfileCommand();
        profileCmd.setUserId(mainUserId);
        profileCmd.setNickname("全流程主理人-已认证");
        profileCmd.setEmail("owner_lifecycle@fortuneboot.local");
        profileCmd.setPhoneNumber("13800138009");
        profileCmd.setSex(1);
        userApplicationService.updateUserProfile(profileCmd);
        assertThat(userApplicationService.getUserProfile(mainUserId).getUser().getNickname())
                .isEqualTo("全流程主理人-已认证");

        // =====================================================================
        // 阶段 2：新建独立多币种测试分组与空白账本 + 验证“无数据/空查询”零值一致性
        // =====================================================================
        FortuneGroupAddCommand groupAddCmd = new FortuneGroupAddCommand();
        groupAddCmd.setGroupName("核心家庭资产组");
        groupAddCmd.setDefaultCurrency("CNY");
        groupAddCmd.setEnable(Boolean.TRUE);
        groupAddCmd.setBookTemplate(null);
        groupAddCmd.setRemark("初始分组备注");
        fortuneGroupService.add(groupAddCmd, mainUserId);

        PageDTO<FortuneGroupVo> groupPage = fortuneGroupService.getFortuneGroupPage(new FortuneGroupQuery());
        assertThat(groupPage.getTotal()).isEqualTo(2L);
        Long workGroupId = groupPage.getRows().stream()
                .filter(g -> "核心家庭资产组".equals(g.getGroupName()))
                .findFirst()
                .orElseThrow()
                .getGroupId();
        Long autoBookId = fortuneGroupService.getByGroupId(workGroupId).getDefaultBookId();

        FortuneBookAddCommand customBookCmd = new FortuneBookAddCommand();
        customBookCmd.setGroupId(workGroupId);
        customBookCmd.setBookName("2026主账本");
        customBookCmd.setDefaultCurrency("CNY");
        customBookCmd.setSort(1);
        customBookCmd.setRemark("主账本初始备注");
        FortuneBookModel mainBook = fortuneBookService.add(customBookCmd);
        Long bookId = mainBook.getBookId();

        // --- 空数据/无匹配查询全覆盖校验（验证无数据时绝不抛 NPE / SQL 语法错误且全部返回 0 或空集合） ---
        assertEmptyQueriesConsistent(workGroupId, bookId);

        // =====================================================================
        // 阶段 3：分组与账本设置（切换默认分组、协作成员邀请/移除、默认账本保护、启停、回收站、清空备注）
        // =====================================================================
        userGroupRelationService.setDefaultGroup(workGroupId);
        assertThat(userGroupRelationService.getDefaultGroupId()).isEqualTo(workGroupId);
        // 默认分组不允许停用或删除
        assertThatThrownBy(() -> fortuneGroupService.disable(workGroupId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.GROUP_CANNOT_DISABLE_DEFAULT_GROUP);

        // 非默认分组可正常停用与重新启用
        fortuneGroupService.disable(initialDefaultGroupId);
        assertThat(fortuneGroupRepo.getById(initialDefaultGroupId).getEnable()).isFalse();
        fortuneGroupService.enable(initialDefaultGroupId);
        assertThat(fortuneGroupRepo.getById(initialDefaultGroupId).getEnable()).isTrue();

        // 邀请协作成员并移除
        FortuneUserGroupRelationInviteCommand inviteCmd = new FortuneUserGroupRelationInviteCommand();
        inviteCmd.setGroupId(workGroupId);
        inviteCmd.setUsername(collabUsername);
        inviteCmd.setRoleType(RoleTypeEnum.ACTOR.getValue());
        userGroupRelationService.inviteUser(inviteCmd);
        List<FortuneUserGroupRelationVo> members = userGroupRelationService.getGroupUser(workGroupId);
        assertThat(members).hasSize(2);
        Long collabRelationId = members.stream()
                .filter(m -> collabUsername.equals(m.getUsername()))
                .findFirst()
                .orElseThrow()
                .getUserGroupRelationId();
        userGroupRelationService.removeGroupUser(collabRelationId);
        assertThat(userGroupRelationService.getGroupUser(workGroupId)).hasSize(1);

        // 修改分组并置空备注，验证数据库真实置空
        FortuneGroupModifyCommand groupModCmd = new FortuneGroupModifyCommand();
        groupModCmd.setGroupId(workGroupId);
        groupModCmd.setGroupName("核心家庭资产组-升级");
        groupModCmd.setDefaultCurrency("CNY");
        groupModCmd.setEnable(Boolean.TRUE);
        groupModCmd.setDefaultBookId(bookId);
        groupModCmd.setRemark(null);
        fortuneGroupService.modify(groupModCmd);
        assertThat(fortuneGroupRepo.getById(workGroupId).getRemark()).isNull();
        assertThat(fortuneGroupRepo.getById(workGroupId).getDefaultBookId()).isEqualTo(bookId);

        // 默认账本禁止停用/移入回收站/删除；非默认账本 autoBookId 可停用/启用/移入移出回收站
        assertThatThrownBy(() -> fortuneBookService.disable(bookId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BOOK_CANNOT_DISABLE_DEFAULT_BOOK);
        assertThatThrownBy(() -> fortuneBookService.moveToRecycleBin(bookId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BOOK_DEFAULT_CAN_NOT_REMOVE);

        fortuneBookService.disable(autoBookId);
        assertThat(fortuneBookRepo.getById(autoBookId).getEnable()).isFalse();
        fortuneBookService.enable(autoBookId);
        fortuneBookService.moveToRecycleBin(autoBookId);
        assertThat(fortuneBookRepo.getById(autoBookId).getRecycleBin()).isTrue();
        fortuneBookService.putBack(autoBookId);
        assertThat(fortuneBookRepo.getById(autoBookId).getRecycleBin()).isFalse();

        // =====================================================================
        // 阶段 4：全类型账户创建（活期/信用/外币资产/外币活期/贷款）、全部开关、余额调整与修改置空
        // =====================================================================
        Long cnyCurrentAccId = createAccount(workGroupId, "招行工资卡", AccountTypeEnum.CURRENT.getValue(),
                "CNY", new BigDecimal("10000.00"), null);
        Long cnyCreditAccId = createAccount(workGroupId, "招行信用卡", AccountTypeEnum.CREDIT.getValue(),
                "CNY", new BigDecimal("-500.00"), new BigDecimal("20000.00"));
        Long usdAssetAccId = createAccount(workGroupId, "美元理财户", AccountTypeEnum.ASSET.getValue(),
                "USD", new BigDecimal("1000.00"), null);
        Long jpyCurrentAccId = createAccount(workGroupId, "日元旅行卡", AccountTypeEnum.CURRENT.getValue(),
                "JPY", new BigDecimal("15000.00"), null);
        Long cnyLoanAccId = createAccount(workGroupId, "消费贷账户", AccountTypeEnum.LOAN.getValue(),
                "CNY", new BigDecimal("-3000.00"), null);
        Long disposableAccId = createAccount(workGroupId, "待删空账户", AccountTypeEnum.CURRENT.getValue(),
                "CNY", BigDecimal.ZERO, null);

        // 校验初始资产负债折算：
        // 总资产 = 10000(CNY) + 1000*7.20(USD=7200) + 15000/150*7.20(JPY=720) = 17920.00 CNY
        // 总负债 = |-500| + |-3000| = 3500.00 CNY，净资产 = 14420.00 CNY
        FortuneAssetsLiabilitiesVo initialAssets = fortuneAccountService.getFortuneAssetsLiabilities(workGroupId);
        assertThat(initialAssets.getTotalAssets()).isEqualByComparingTo("17920.00");
        assertThat(initialAssets.getTotalLiabilities()).isEqualByComparingTo("3500.00");
        assertThat(initialAssets.getNetAssets()).isEqualByComparingTo("14420.00");

        // 信用卡看板校验：额度 20000，已用 500，可用 19500，使用率 2.50%
        List<CreditCardVo> creditCards = fortuneAccountService.getCreditCardOverview(workGroupId);
        assertThat(creditCards).hasSize(1);
        assertThat(creditCards.get(0).getUsedAmount()).isEqualByComparingTo("500.00");
        assertThat(creditCards.get(0).getAvailable()).isEqualByComparingTo("19500.00");
        assertThat(creditCards.get(0).getUsageRate()).isEqualByComparingTo("2.50");

        // 测试“计入净资产”开关：将美元账户移出净资产统计后，总资产应减少 7200.00
        fortuneAccountService.excludeAccount(workGroupId, usdAssetAccId);
        assertThat(fortuneAccountService.getFortuneAssetsLiabilities(workGroupId).getTotalAssets())
                .isEqualByComparingTo("10720.00");
        fortuneAccountService.includeAccount(workGroupId, usdAssetAccId);
        assertThat(fortuneAccountService.getFortuneAssetsLiabilities(workGroupId).getTotalAssets())
                .isEqualByComparingTo("17920.00");

        // 测试余额调整（10000.00 -> 10500.00，生成 +500.00 ADJUST 流水）与同金额零差额拦截
        FortuneAccountAdjustCommand adjustCmd = new FortuneAccountAdjustCommand();
        adjustCmd.setBookId(bookId);
        adjustCmd.setAccountId(cnyCurrentAccId);
        adjustCmd.setBalance(new BigDecimal("10500.00"));
        adjustCmd.setTitle("期初盘点调增");
        adjustCmd.setTradeTime(LocalDateTime.of(2026, 5, 1, 9, 0));
        adjustCmd.setRemark("核对银行流水调增500");
        fortuneAccountService.balanceAdjust(adjustCmd);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("10500.00");

        assertThatThrownBy(() -> fortuneAccountService.balanceAdjust(adjustCmd))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_BALANCE_ADJUST_NOT_MODIFY);

        // 修改账户资料并置空卡号与备注，确保不覆盖原子更新后的余额 10500.00
        FortuneAccountModifyCommand accModCmd = new FortuneAccountModifyCommand();
        accModCmd.setAccountId(cnyCurrentAccId);
        accModCmd.setGroupId(workGroupId);
        accModCmd.setAccountName("招行工资主卡");
        accModCmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        accModCmd.setCurrencyCode("CNY");
        accModCmd.setBalance(new BigDecimal("1.00")); // 故意传错误余额，验证后端忽略且不覆盖真实余额
        accModCmd.setCanExpense(Boolean.TRUE);
        accModCmd.setCanIncome(Boolean.TRUE);
        accModCmd.setCanTransferOut(Boolean.TRUE);
        accModCmd.setCanTransferIn(Boolean.TRUE);
        accModCmd.setInclude(Boolean.TRUE);
        accModCmd.setEnable(Boolean.TRUE);
        accModCmd.setCardNo(null);
        accModCmd.setRemark(null);
        fortuneAccountService.modify(accModCmd);
        FortuneAccountEntity reloadedMainAcc = fortuneAccountRepo.getById(cnyCurrentAccId);
        assertThat(reloadedMainAcc.getBalance()).isEqualByComparingTo("10500.00");
        assertThat(reloadedMainAcc.getCardNo()).isNull();
        assertThat(reloadedMainAcc.getRemark()).isEmpty();

        // 设置账本默认支出/收入/转出/转入账户并随后测试清空
        FortuneBookModifyCommand bookModCmd = new FortuneBookModifyCommand();
        bookModCmd.setBookId(bookId);
        bookModCmd.setGroupId(workGroupId);
        bookModCmd.setBookName("2026家庭主账本");
        bookModCmd.setDefaultCurrency("CNY");
        bookModCmd.setDefaultExpenseAccountId(cnyCurrentAccId);
        bookModCmd.setDefaultIncomeAccountId(cnyCurrentAccId);
        bookModCmd.setDefaultTransferOutAccountId(cnyCurrentAccId);
        bookModCmd.setDefaultTransferInAccountId(cnyCreditAccId);
        bookModCmd.setRemark(null);
        fortuneBookService.modify(bookModCmd);
        FortuneBookQuery bookQuery = new FortuneBookQuery();
        bookQuery.setGroupId(workGroupId);
        bookQuery.setRecycleBin(Boolean.FALSE);
        PageDTO<FortuneBookVo> bookPage = fortuneBookService.getPage(bookQuery);
        assertThat(bookPage.getRows()).anyMatch(b -> Objects.equals(b.getBookId(), bookId)
                && "招行工资主卡".equals(b.getDefaultExpenseAccountName()));

        // =====================================================================
        // 阶段 5：三级分类树、三级标签树、交易对象、家庭成员全创建、高度守卫与级联启停/回收站
        // =====================================================================
        FortuneCategoryModel expL1 = createCategory(bookId, "餐饮美食", CategoryTypeEnum.EXPENSE.getValue(), -1L);
        FortuneCategoryModel expL2 = createCategory(bookId, "外出就餐", CategoryTypeEnum.EXPENSE.getValue(), expL1.getCategoryId());
        FortuneCategoryModel expL3 = createCategory(bookId, "川渝火锅", CategoryTypeEnum.EXPENSE.getValue(), expL2.getCategoryId());
        // 第四级分类必须被严格拦截（高度上限 3 级）
        assertThatThrownBy(() -> createCategory(bookId, "超限四级分类", CategoryTypeEnum.EXPENSE.getValue(), expL3.getCategoryId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.TAG_HEIGHT_EXCEEDS_THREE);

        FortuneCategoryModel feeCat = createCategory(bookId, "金融手续费", CategoryTypeEnum.EXPENSE.getValue(), -1L);
        FortuneCategoryModel unusedCat = createCategory(bookId, "待删空分类", CategoryTypeEnum.EXPENSE.getValue(), -1L);
        FortuneCategoryModel incCat = createCategory(bookId, "薪资奖金", CategoryTypeEnum.INCOME.getValue(), -1L);

        // 分类级联停用 + 父级停用时子级禁止单独启用 + 级联移入回收站 + 回收站树查询
        fortuneCategoryService.disable(bookId, expL1.getCategoryId());
        assertThat(fortuneCategoryService.getEnableCategoryList(bookId, BillTypeEnum.EXPENSE.getValue()))
                .extracting("categoryId")
                .doesNotContain(expL1.getCategoryId(), expL2.getCategoryId(), expL3.getCategoryId());
        assertThatThrownBy(() -> fortuneCategoryService.enable(bookId, expL2.getCategoryId()))
                .isInstanceOf(ApiException.class);
        fortuneCategoryService.enable(bookId, expL1.getCategoryId());
        fortuneCategoryService.enable(bookId, expL2.getCategoryId());
        fortuneCategoryService.enable(bookId, expL3.getCategoryId());

        fortuneCategoryService.moveToRecycleBin(bookId, expL1.getCategoryId());
        FortuneCategoryQuery recycleCatQuery = new FortuneCategoryQuery();
        recycleCatQuery.setBookId(bookId);
        recycleCatQuery.setRecycleBin(Boolean.TRUE);
        PageDTO<FortuneCategoryVo> recycledCatTree = fortuneCategoryService.getPage(recycleCatQuery);
        assertThat(recycledCatTree.getRows()).hasSize(1);
        assertThat(recycledCatTree.getRows().get(0).getChildren()).hasSize(1);
        assertThatThrownBy(() -> fortuneCategoryService.putBack(bookId, expL2.getCategoryId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CATEGORY_PARENT_IN_RECYCLE);
        fortuneCategoryService.putBack(bookId, expL1.getCategoryId());
        fortuneCategoryService.putBack(bookId, expL2.getCategoryId());
        fortuneCategoryService.putBack(bookId, expL3.getCategoryId());

        // 三级标签树与全部开关
        FortuneTagModel tagL1 = createTag(bookId, "年度旅行", -1L);
        FortuneTagModel tagL2 = createTag(bookId, "日本行", tagL1.getTagId());
        FortuneTagModel tagL3 = createTag(bookId, "东京站", tagL2.getTagId());
        FortuneTagModel unusedTag = createTag(bookId, "待删空标签", -1L);
        assertThatThrownBy(() -> createTag(bookId, "超限四级标签", tagL3.getTagId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.TAG_HEIGHT_EXCEEDS_THREE);

        fortuneTagService.cannotExpense(bookId, tagL3.getTagId());
        fortuneTagService.canExpense(bookId, tagL3.getTagId());
        fortuneTagService.cannotIncome(bookId, tagL3.getTagId());
        fortuneTagService.canIncome(bookId, tagL3.getTagId());
        fortuneTagService.cannotTransfer(bookId, tagL3.getTagId());
        fortuneTagService.canTransfer(bookId, tagL3.getTagId());
        fortuneTagService.disable(bookId, tagL1.getTagId());
        assertThatThrownBy(() -> fortuneTagService.enable(bookId, tagL2.getTagId()))
                .isInstanceOf(ApiException.class);
        fortuneTagService.enable(bookId, tagL1.getTagId());
        fortuneTagService.enable(bookId, tagL2.getTagId());
        fortuneTagService.enable(bookId, tagL3.getTagId());

        // 修改分类与标签并清空备注
        FortuneCategoryModifyCommand catMod = new FortuneCategoryModifyCommand();
        catMod.setCategoryId(expL3.getCategoryId());
        catMod.setBookId(bookId);
        catMod.setParentId(expL2.getCategoryId());
        catMod.setCategoryName("重庆老火锅");
        catMod.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        catMod.setEnable(Boolean.TRUE);
        catMod.setRemark(null);
        fortuneCategoryService.modify(catMod);

        FortuneTagModifyCommand tagMod = new FortuneTagModifyCommand();
        tagMod.setTagId(tagL3.getTagId());
        tagMod.setBookId(bookId);
        tagMod.setParentId(tagL2.getTagId());
        tagMod.setTagName("东京新宿站");
        tagMod.setCanExpense(Boolean.TRUE);
        tagMod.setCanIncome(Boolean.TRUE);
        tagMod.setCanTransfer(Boolean.TRUE);
        tagMod.setEnable(Boolean.TRUE);
        tagMod.setRemark(null);
        fortuneTagService.modify(tagMod);

        // 交易对象与家庭成员全创建、开关切换与修改
        Long payeeId = createPayee(bookId, "海底捞门店", true, true);
        Long unusedPayeeId = createPayee(bookId, "待删商户", true, false);
        fortunePayeeService.cannotExpense(bookId, payeeId);
        fortunePayeeService.canExpense(bookId, payeeId);
        fortunePayeeService.cannotIncome(bookId, payeeId);
        fortunePayeeService.canIncome(bookId, payeeId);
        fortunePayeeService.disable(bookId, payeeId);
        fortunePayeeService.enable(bookId, payeeId);
        fortunePayeeService.moveToRecycleBin(bookId, payeeId);
        fortunePayeeService.putBack(bookId, payeeId);
        FortunePayeeModifyCommand payeeMod = new FortunePayeeModifyCommand();
        payeeMod.setPayeeId(payeeId);
        payeeMod.setBookId(bookId);
        payeeMod.setPayeeName("海底捞旗舰店");
        payeeMod.setCanExpense(Boolean.TRUE);
        payeeMod.setCanIncome(Boolean.TRUE);
        payeeMod.setEnable(Boolean.TRUE);
        payeeMod.setRemark(null);
        fortunePayeeService.modify(payeeMod);

        Long memberId = createMember(bookId, "男主人");
        Long unusedMemberId = createMember(bookId, "待删成员");
        fortuneMemberService.disable(bookId, memberId);
        fortuneMemberService.enable(bookId, memberId);
        fortuneMemberService.moveToRecycleBin(bookId, memberId);
        fortuneMemberService.putBack(bookId, memberId);
        FortuneMemberModifyCommand memMod = new FortuneMemberModifyCommand();
        memMod.setMemberId(memberId);
        memMod.setBookId(bookId);
        memMod.setMemberName("户主本人");
        memMod.setEnable(Boolean.TRUE);
        memMod.setRemark(null);
        fortuneMemberService.modify(memMod);

        // =====================================================================
        // 阶段 6：验证账户收支/转账权限开关守卫 + 全类型账单创建
        // =====================================================================
        // 6.1 验证 canExpense / canIncome / canTransferOut / canTransferIn / disable / recycleBin 开关拦截
        fortuneAccountService.cannotExpense(workGroupId, cnyCurrentAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "100.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_CANNOT_EXPENSE);
        fortuneAccountService.canExpense(workGroupId, cnyCurrentAccId);

        fortuneAccountService.cannotIncome(workGroupId, cnyCurrentAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildIncomeCommand(
                bookId, cnyCurrentAccId, incCat.getCategoryId(), "100.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_CANNOT_INCOME);
        fortuneAccountService.canIncome(workGroupId, cnyCurrentAccId);

        fortuneAccountService.cannotTransferOut(workGroupId, usdAssetAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildTransferCommand(
                bookId, usdAssetAccId, jpyCurrentAccId, "10.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_CANNOT_TRANSFER_OUT);
        fortuneAccountService.canTransferOut(workGroupId, usdAssetAccId);

        fortuneAccountService.cannotTransferIn(workGroupId, jpyCurrentAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildTransferCommand(
                bookId, usdAssetAccId, jpyCurrentAccId, "10.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_CANNOT_TRANSFER_IN);
        fortuneAccountService.canTransferIn(workGroupId, jpyCurrentAccId);

        fortuneAccountService.disable(workGroupId, cnyCurrentAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "100.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BILL_ACCOUNT_DISABLE);
        fortuneAccountService.enable(workGroupId, cnyCurrentAccId);

        fortuneAccountService.moveToRecycleBin(workGroupId, cnyCurrentAccId);
        assertThatThrownBy(() -> fortuneBillService.add(buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "100.00", true, true)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BILL_ACCOUNT_DISABLE);
        fortuneAccountService.putBack(workGroupId, cnyCurrentAccId);

        // 6.2 账单 1：已确认+计入统计 的多分类拆分支出（200+100=300）+ 手续费(5) + 优惠(20) + 2个附件 + 标签/商户/成员
        FortuneBillAddCommand bill1Cmd = new FortuneBillAddCommand();
        bill1Cmd.setBookId(bookId);
        bill1Cmd.setTitle("家庭火锅聚餐");
        bill1Cmd.setTradeTime(LocalDateTime.of(2026, 5, 10, 19, 30));
        bill1Cmd.setAccountId(cnyCurrentAccId);
        bill1Cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        bill1Cmd.setCategoryAmountPair(List.of(
                new CategoryAmountDTO(expL3.getCategoryId(), new BigDecimal("200.00")),
                new CategoryAmountDTO(expL2.getCategoryId(), new BigDecimal("100.00"))
        ));
        bill1Cmd.setPayeeId(payeeId);
        bill1Cmd.setTagIdList(List.of(tagL3.getTagId()));
        bill1Cmd.setMemberIdList(List.of(memberId));
        bill1Cmd.setConfirm(Boolean.TRUE);
        bill1Cmd.setInclude(Boolean.TRUE);
        bill1Cmd.setRemark("团购抵扣20元另收5元服务费");
        FortuneBillExtraAddCommand feeExtra = new FortuneBillExtraAddCommand();
        feeExtra.setExtraType(1);
        feeExtra.setAccountSide(1);
        feeExtra.setAmount(new BigDecimal("5.00"));
        feeExtra.setCategoryId(feeCat.getCategoryId());
        feeExtra.setRemark("服务手续费");
        FortuneBillExtraAddCommand discountExtra = new FortuneBillExtraAddCommand();
        discountExtra.setExtraType(2);
        discountExtra.setAccountSide(1);
        discountExtra.setAmount(new BigDecimal("20.00"));
        discountExtra.setRemark("代金券优惠");
        bill1Cmd.setExtras(List.of(feeExtra, discountExtra));
        // 非转账账单的附加费用/优惠未填分类时必须抛出 BILL_EXTRA_CATEGORY_REQUIRED
        assertThatThrownBy(() -> fortuneBillService.add(bill1Cmd))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BILL_EXTRA_CATEGORY_REQUIRED);
        discountExtra.setCategoryId(expL3.getCategoryId());
        bill1Cmd.setFileList(List.of(
                new MockMultipartFile("files", "hotpot-receipt.png", "image/png", "PNG_DATA_1".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "hotpot-invoice.pdf", "application/pdf", "PDF_DATA_2".getBytes(StandardCharsets.UTF_8))
        ));
        Long bill1Id = fortuneBillService.add(bill1Cmd);
        // 余额校验：10500.00 - (300.00 + 5.00 - 20.00) = 10215.00
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("10215.00");
        assertThat(fortuneFileRepo.getByBillId(bill1Id)).hasSize(2);

        // 6.3 账单 2：外币账户（USD）在 CNY 账本下的支出（100 USD -> 720.00 CNY）
        FortuneBillAddCommand bill2Cmd = buildExpenseCommand(
                bookId, usdAssetAccId, expL2.getCategoryId(), "100.00", true, true);
        bill2Cmd.setTitle("海外酒店预订");
        bill2Cmd.setTradeTime(LocalDateTime.of(2026, 5, 11, 10, 0));
        Long bill2Id = fortuneBillService.add(bill2Cmd);
        assertThat(accountBalance(usdAssetAccId)).isEqualByComparingTo("900.00");
        FortuneBillEntity bill2Entity = fortuneBillRepo.getById(bill2Id);
        assertThat(bill2Entity.getAmount()).isEqualByComparingTo("100.00");
        assertThat(bill2Entity.getConvertedAmount()).isEqualByComparingTo("720.00");
        assertThat(bill2Entity.getBookConvertedAmount()).isEqualByComparingTo("720.00");

        // 6.4 账单 3：CNY 收入流水（5000.00 CNY）
        FortuneBillAddCommand bill3Cmd = buildIncomeCommand(
                bookId, cnyCurrentAccId, incCat.getCategoryId(), "5000.00", true, true);
        bill3Cmd.setTitle("五月工资入账");
        bill3Cmd.setTradeTime(LocalDateTime.of(2026, 5, 12, 9, 0));
        Long bill3Id = fortuneBillService.add(bill3Cmd);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15215.00");

        // 6.5 账单 4：跨双外币转账（100 USD -> 15000 JPY，在 CNY 账本下 bookConvertedAmount 必须为 720.00 CNY 而非 15000 JPY！）
        FortuneBillAddCommand bill4Cmd = buildTransferCommand(
                bookId, usdAssetAccId, jpyCurrentAccId, "100.00", true, true);
        bill4Cmd.setTitle("换汇转入日元旅行卡");
        bill4Cmd.setTradeTime(LocalDateTime.of(2026, 5, 13, 14, 0));
        FortuneBillExtraAddCommand transferFromFee = new FortuneBillExtraAddCommand();
        transferFromFee.setExtraType(1);
        transferFromFee.setAccountSide(1);
        transferFromFee.setAmount(new BigDecimal("2.00"));
        bill4Cmd.setExtras(List.of(transferFromFee));
        Long bill4Id = fortuneBillService.add(bill4Cmd);
        // USD 扣除 100 + 2 = 102 -> 900 - 102 = 798.00 USD；JPY 增加 15000 -> 15000 + 15000 = 30000.00 JPY
        assertThat(accountBalance(usdAssetAccId)).isEqualByComparingTo("798.00");
        assertThat(accountBalance(jpyCurrentAccId)).isEqualByComparingTo("30000.00");
        FortuneBillEntity bill4Entity = fortuneBillRepo.getById(bill4Id);
        assertThat(bill4Entity.getConvertedAmount()).isEqualByComparingTo("15000.00");
        assertThat(bill4Entity.getBookConvertedAmount()).isEqualByComparingTo("720.00");

        // 6.6 账单 5（未确认但计入统计：88.00 CNY，不扣余额） & 账单 6（已确认但不计入统计：60.00 CNY，扣余额不进统计）
        FortuneBillAddCommand bill5Cmd = buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "88.00", false, true);
        bill5Cmd.setTitle("待确认预授权消费");
        bill5Cmd.setTradeTime(LocalDateTime.of(2026, 5, 14, 18, 0));
        Long bill5Id = fortuneBillService.add(bill5Cmd);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15215.00");

        FortuneBillAddCommand bill6Cmd = buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "60.00", true, false);
        bill6Cmd.setTitle("代垫不计入统计消费");
        bill6Cmd.setTradeTime(LocalDateTime.of(2026, 5, 15, 12, 0));
        Long bill6Id = fortuneBillService.add(bill6Cmd);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15155.00");

        // =====================================================================
        // 阶段 7：有数据统计对账 + 账单确认/反确认/计入/排除 + 修改账单（切换账户+改金额+清空字段+替换附件）
        // =====================================================================
        FortuneBillQuery statQuery = new FortuneBillQuery();
        statQuery.setBookId(bookId);
        BillStatisticsVo stats = fortuneBillService.getBillStatistics(statQuery);
        // 收入 = 5000.00；支出 = 300.00(bill1) + 720.00(bill2 USD折CNY) + 88.00(bill5 include=true) = 1108.00；结余 = 3892.00
        assertThat(stats.getIncome()).isEqualByComparingTo("5000.00");
        assertThat(stats.getExpense()).isEqualByComparingTo("1108.00");
        assertThat(stats.getSurplus()).isEqualByComparingTo("3892.00");

        // 确认与反确认 bill5，验证账户余额精准扣减与退回
        fortuneBillService.confirm(bookId, bill5Id);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15067.00");
        fortuneBillService.unConfirm(bookId, bill5Id);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15155.00");

        // 排除 bill5、计入 bill6，验证统计口径实时变化：1108 - 88 + 60 = 1080.00
        fortuneBillService.exclude(bookId, bill5Id);
        fortuneBillService.include(bookId, bill6Id);
        BillStatisticsVo toggledStats = fortuneBillService.getBillStatistics(statQuery);
        assertThat(toggledStats.getExpense()).isEqualByComparingTo("1080.00");

        // 修改 bill1：金额 300 -> 400，支付账户从招行工资主卡(退回 285 -> 15440.00) 切换为招行信用卡(-500 - (400+5-20) = -885.00)，
        // 清空 payeeId 与 remark，并将 2 个附件替换为 1 个新附件
        FortuneBillModifyCommand bill1Mod = new FortuneBillModifyCommand();
        bill1Mod.setBillId(bill1Id);
        bill1Mod.setBookId(bookId);
        bill1Mod.setTitle("家庭火锅聚餐-加菜改刷信用卡");
        bill1Mod.setTradeTime(LocalDateTime.of(2026, 5, 10, 20, 0));
        bill1Mod.setAccountId(cnyCreditAccId);
        bill1Mod.setBillType(BillTypeEnum.EXPENSE.getValue());
        bill1Mod.setCategoryAmountPair(List.of(
                new CategoryAmountDTO(expL3.getCategoryId(), new BigDecimal("400.00"))
        ));
        bill1Mod.setPayeeId(null);
        bill1Mod.setTagIdList(List.of());
        bill1Mod.setMemberIdList(List.of());
        bill1Mod.setConfirm(Boolean.TRUE);
        bill1Mod.setInclude(Boolean.TRUE);
        bill1Mod.setRemark(null);
        bill1Mod.setExtras(List.of(feeExtra, discountExtra));
        bill1Mod.setFileList(List.of(
                new MockMultipartFile("files", "updated-slip.jpg", "image/jpeg", "NEW_JPG".getBytes(StandardCharsets.UTF_8))
        ));
        fortuneBillService.modify(bill1Mod);
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15440.00");
        assertThat(accountBalance(cnyCreditAccId)).isEqualByComparingTo("-885.00");
        FortuneBillEntity bill1Reloaded = fortuneBillRepo.getById(bill1Id);
        assertThat(bill1Reloaded.getPayeeId()).isNull();
        assertThat(bill1Reloaded.getRemark()).isEmpty();
        assertThat(fortuneFileRepo.getByBillId(bill1Id)).hasSize(1);
        assertThat(fortuneFileRepo.getByBillId(bill1Id).get(0).getOriginalName()).isEqualTo("updated-slip.jpg");

        // Dashboard 看板聚合校验（自定义时间窗口覆盖 2026-05）
        DashboardQuery dashQuery = new DashboardQuery();
        dashQuery.setBookId(bookId);
        dashQuery.setPeriodType(3);
        dashQuery.setStartDate(LocalDate.of(2026, 5, 1));
        dashQuery.setEndDate(LocalDate.of(2026, 5, 31));
        DashboardVo dashVo = fortuneIncludeService.getDashboard(dashQuery);
        assertThat(dashVo.getPeriod().getIncome()).isEqualByComparingTo("5000.00");
        // bill1 改为 400 + bill2 720 + bill6 60 = 1180.00
        assertThat(dashVo.getPeriod().getExpense()).isEqualByComparingTo("1180.00");
        assertThat(dashVo.getUnconfirmedCount()).isEqualTo(1);

        // =====================================================================
        // 阶段 8：单据（FinanceOrder 借出/收回/作废/恢复/结清关闭/重开）全流程校验
        // =====================================================================
        FinanceOrderCreateCommand orderCreate = new FinanceOrderCreateCommand();
        orderCreate.setBookId(bookId);
        orderCreate.setRequestId(UUID.randomUUID().toString());
        orderCreate.setTitle("朋友周转借款单");
        orderCreate.setType(FinanceOrderTypeEnum.LOAN_OUT.getValue());
        orderCreate.setCounterpartyName("李四");
        orderCreate.setDueDate(LocalDate.of(2026, 12, 31));
        orderCreate.setRemark("短期借款");
        FinanceOrderMutationVo createdOrder = financeOrderRequestService.create(orderCreate);
        Long orderId = createdOrder.getOrderId();

        // 借出本金 1000.00 CNY -> 招行工资主卡 15440.00 -> 14440.00
        FinanceOrderMutationVo loanOutMut = addOrderPrincipalEntry(
                bookId, orderId, cnyCurrentAccId, BillTypeEnum.LOAN_OUT.getValue(),
                "1000.00", expL3.getCategoryId(), createdOrder.getVersion());
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("14440.00");

        // 收回本金 400.00 CNY -> 14440.00 -> 14840.00，待收 600.00
        FinanceOrderMutationVo recover1Mut = addOrderPrincipalEntry(
                bookId, orderId, cnyCurrentAccId, BillTypeEnum.LOAN_RECOVER.getValue(),
                "400.00", incCat.getCategoryId(), loanOutMut.getVersion());
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("14840.00");

        // 作废 400 收回分录 -> 余额回退至 14440.00；再恢复 -> 余额回到 14840.00
        FinanceOrderMutationVo voidMut = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .billId(recover1Mut.getBillId())
                .operation(FinanceOrderEntryMutation.Operation.VOID)
                .requestId(UUID.randomUUID().toString())
                .expectedVersion(recover1Mut.getVersion())
                .build());
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("14440.00");

        FinanceOrderMutationVo restoreMut = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .billId(recover1Mut.getBillId())
                .operation(FinanceOrderEntryMutation.Operation.RESTORE)
                .requestId(UUID.randomUUID().toString())
                .expectedVersion(voidMut.getVersion())
                .build());
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("14840.00");

        // 收回剩余 600.00 CNY -> 余额恢复至 15440.00，待收清零，关闭并重开单据
        FinanceOrderMutationVo recover2Mut = addOrderPrincipalEntry(
                bookId, orderId, cnyCurrentAccId, BillTypeEnum.LOAN_RECOVER.getValue(),
                "600.00", incCat.getCategoryId(), restoreMut.getVersion());
        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("15440.00");

        FinanceOrderDetailVo settledDetail = financeOrderQueryService.detail(bookId, orderId);
        assertThat(new BigDecimal(settledDetail.getPendingAmount())).isEqualByComparingTo("0.00");

        FinanceOrderTransitionCommand closeCmd = new FinanceOrderTransitionCommand();
        closeCmd.setBookId(bookId);
        closeCmd.setOrderId(orderId);
        closeCmd.setAction(FinanceOrderTransitionCommand.Action.CLOSE);
        closeCmd.setRequestId(UUID.randomUUID().toString());
        closeCmd.setExpectedVersion(recover2Mut.getVersion());
        FinanceOrderMutationVo closedMut = financeOrderRequestService.transition(closeCmd);
        assertThat(financeOrderQueryService.detail(bookId, orderId).getStatus()).isEqualTo(FinanceOrderStatusEnum.CLOSE.getValue());

        FinanceOrderTransitionCommand reopenCmd = new FinanceOrderTransitionCommand();
        reopenCmd.setBookId(bookId);
        reopenCmd.setOrderId(orderId);
        reopenCmd.setAction(FinanceOrderTransitionCommand.Action.REOPEN);
        reopenCmd.setRequestId(UUID.randomUUID().toString());
        reopenCmd.setExpectedVersion(closedMut.getVersion());
        FinanceOrderMutationVo reopenedMut = financeOrderRequestService.transition(reopenCmd);
        assertThat(financeOrderQueryService.detail(bookId, orderId).getStatus()).isEqualTo(FinanceOrderStatusEnum.USING.getValue());

        // =====================================================================
        // 阶段 9：归物（GoodsKeeper）新增 + 数据库附件持久化 + 修改替换附件/状态回切置空 + 统计校验
        // =====================================================================
        FortuneGoodsKeeperAddCommand gkAdd = new FortuneGoodsKeeperAddCommand();
        gkAdd.setBookId(bookId);
        gkAdd.setGoodsName("MacBook Pro M4");
        gkAdd.setCategoryId(expL2.getCategoryId());
        gkAdd.setTagId(tagL2.getTagId());
        gkAdd.setPrice(new BigDecimal("14999.00"));
        gkAdd.setPurchaseDate(LocalDate.now().minusDays(9));
        gkAdd.setWarrantyDate(LocalDate.now().plusDays(355));
        gkAdd.setUseByTimes(null); // 验证默认归一为 false
        gkAdd.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        gkAdd.setRemark("主力开发机-" + "备".repeat(300)); // 验证 >255 字符备注正常落库
        gkAdd.setFileList(List.of(
                new MockMultipartFile("files", "macbook-photo.png", "image/png", "MAC_IMG".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "applecare.pdf", "application/pdf", "CARE_PDF".getBytes(StandardCharsets.UTF_8))
        ));
        Long keeperId = fortuneGoodsKeeperService.add(gkAdd);

        FortuneGoodsKeeperQuery gkQuery = new FortuneGoodsKeeperQuery();
        gkQuery.setBookId(bookId);
        PageDTO<FortuneGoodsKeeperVo> gkPage = fortuneGoodsKeeperService.getPage(gkQuery);
        assertThat(gkPage.getTotal()).isEqualTo(1L);
        assertThat(gkPage.getRows().get(0).getHasFile()).isTrue();
        List<FortuneFileVo> keeperFiles = fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeperId);
        assertThat(keeperFiles).hasSize(2);
        assertThat(keeperFiles).extracting(FortuneFileVo::getGoodsKeeperId).containsOnly(keeperId);

        FortuneGoodsKeeperStatisticsVo gkStats = fortuneGoodsKeeperService.getGoodsKeeperStatistics(bookId);
        assertThat(gkStats.getAllPrice()).isEqualByComparingTo("14999.00");
        assertThat(gkStats.getActivePrice()).isEqualByComparingTo("14999.00");
        assertThat(gkStats.getAllDailyPrice()).isGreaterThan(BigDecimal.ZERO);

        // 修改归物为 SOLD（设置退役日与二手价 + 替换附件为 1 个），再改回 ACTIVE（验证退役日与二手价在 DB 中真实清空为 NULL）
        FortuneGoodsKeeperModifyCommand gkModSold = new FortuneGoodsKeeperModifyCommand();
        gkModSold.setGoodsKeeperId(keeperId);
        gkModSold.setBookId(bookId);
        gkModSold.setGoodsName("MacBook Pro M4");
        gkModSold.setCategoryId(expL2.getCategoryId());
        gkModSold.setTagId(tagL2.getTagId());
        gkModSold.setPrice(new BigDecimal("14999.00"));
        gkModSold.setPurchaseDate(LocalDate.now().minusDays(9));
        gkModSold.setUseByTimes(Boolean.TRUE);
        gkModSold.setUsageNum(10L);
        gkModSold.setStatus(GoodsKeeperStatusEnum.SOLD.getValue());
        gkModSold.setRetiredDate(LocalDate.now());
        gkModSold.setSoldPrice(new BigDecimal("9999.00"));
        gkModSold.setFileList(List.of(
                new MockMultipartFile("files", "sold-receipt.png", "image/png", "SOLD_PNG".getBytes(StandardCharsets.UTF_8))
        ));
        fortuneGoodsKeeperService.modify(gkModSold);
        assertThat(fortuneGoodsKeeperService.getFilesByGoodsKeeperId(bookId, keeperId)).hasSize(1);

        FortuneGoodsKeeperModifyCommand gkModActive = new FortuneGoodsKeeperModifyCommand();
        gkModActive.setGoodsKeeperId(keeperId);
        gkModActive.setBookId(bookId);
        gkModActive.setGoodsName("MacBook Pro M4-自留");
        gkModActive.setCategoryId(expL2.getCategoryId());
        gkModActive.setTagId(null);
        gkModActive.setPrice(new BigDecimal("14999.00"));
        gkModActive.setPurchaseDate(LocalDate.now().minusDays(9));
        gkModActive.setUseByTimes(Boolean.FALSE);
        gkModActive.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        gkModActive.setRemark(null);
        gkModActive.setFileList(List.of(
                new MockMultipartFile("files", "keep-photo.png", "image/png", "KEEP_PNG".getBytes(StandardCharsets.UTF_8))
        ));
        fortuneGoodsKeeperService.modify(gkModActive);
        var keeperEntity = fortuneGoodsKeeperRepo.getById(keeperId);
        assertThat(keeperEntity.getSoldPrice()).isNull();
        assertThat(keeperEntity.getRetiredDate()).isNull();
        assertThat(keeperEntity.getTagId()).isNull();
        assertThat(keeperEntity.getRemark()).isNull();

        // =====================================================================
        // 阶段 10：周期记账规则创建、日期区间校验及档案被引用删除保护（Reference Guards）
        // =====================================================================
        FortuneRecurringBillRuleAddCommand badDateRule = new FortuneRecurringBillRuleAddCommand();
        badDateRule.setBookId(bookId);
        badDateRule.setRuleName("非法日期周期规则");
        badDateRule.setCronExpression("0 0 9 * * ?");
        badDateRule.setEnable(Boolean.TRUE);
        badDateRule.setStartDate(LocalDate.of(2026, 10, 10));
        badDateRule.setEndDate(LocalDate.of(2026, 10, 1));
        badDateRule.setBillRequest(buildExpenseCommand(bookId, cnyCurrentAccId, expL3.getCategoryId(), "30.00", true, true));
        assertThatThrownBy(() -> fortuneRecurringBillService.addNewRule(badDateRule))
                .isInstanceOf(ApiException.class);

        FortuneRecurringBillRuleAddCommand validRuleCmd = new FortuneRecurringBillRuleAddCommand();
        validRuleCmd.setBookId(bookId);
        validRuleCmd.setRuleName("每日通勤地铁周期记账");
        validRuleCmd.setCronExpression("0 0 8 * * ?");
        validRuleCmd.setEnable(Boolean.TRUE);
        validRuleCmd.setStartDate(LocalDate.now());
        validRuleCmd.setEndDate(LocalDate.now().plusMonths(6));
        validRuleCmd.setMaxExecutions(100L);
        FortuneBillAddCommand ruleBillReq = buildExpenseCommand(
                bookId, disposableAccId, unusedCat.getCategoryId(), "12.00", true, true);
        ruleBillReq.setTagIdList(List.of(unusedTag.getTagId()));
        ruleBillReq.setPayeeId(unusedPayeeId);
        ruleBillReq.setMemberIdList(List.of(unusedMemberId));
        validRuleCmd.setBillRequest(ruleBillReq);
        fortuneRecurringBillService.addNewRule(validRuleCmd);

        FortuneRecurringBillRuleQuery ruleQuery = new FortuneRecurringBillRuleQuery();
        ruleQuery.setBookId(bookId);
        IPage<FortuneRecurringBillRuleEntity> rulePage = fortuneRecurringBillService.getRulePage(ruleQuery);
        assertThat(rulePage.getTotal()).isEqualTo(1L);
        Long ruleId = rulePage.getRecords().get(0).getRuleId();

        // 验证周期规则引用守卫：被周期记账引用的账户/分类/标签/交易对象/成员均禁止直接删除！
        assertThatThrownBy(() -> fortuneAccountService.remove(workGroupId, disposableAccId)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> fortuneCategoryService.remove(bookId, unusedCat.getCategoryId())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> fortuneTagService.remove(bookId, unusedTag.getTagId())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> fortunePayeeService.remove(bookId, unusedPayeeId)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> fortuneMemberService.remove(bookId, unusedMemberId)).isInstanceOf(ApiException.class);

        // 停用并删除周期规则后，上述未被历史账单引用的空档案即可安全删除
        fortuneRecurringBillService.disableRule(bookId, ruleId);
        fortuneRecurringBillService.removeRule(bookId, ruleId);
        fortuneAccountService.remove(workGroupId, disposableAccId);
        fortuneCategoryService.remove(bookId, unusedCat.getCategoryId());
        fortuneTagService.remove(bookId, unusedTag.getTagId());
        fortunePayeeService.remove(bookId, unusedPayeeId);
        fortuneMemberService.remove(bookId, unusedMemberId);

        // 已被真实账单/归物引用的账户与分类禁止删除
        assertThatThrownBy(() -> fortuneAccountService.remove(workGroupId, cnyCreditAccId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE);
        assertThatThrownBy(() -> fortuneCategoryService.remove(bookId, expL2.getCategoryId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CATEGORY_ALREADY_USED);

        // =====================================================================
        // 阶段 11：逐笔删除普通流水并核对所有账户余额精确回滚至初始盘点值
        // =====================================================================
        fortuneBillService.remove(bookId, bill1Id); // 信用卡退回 400+5-20=385 -> -885 + 385 = -500.00
        fortuneBillService.remove(bookId, bill2Id); // 美元户退回 100 -> 798 + 100 = 898.00
        fortuneBillService.remove(bookId, bill3Id); // 工资卡扣回 5000 -> 15440 - 5000 = 10440.00
        fortuneBillService.remove(bookId, bill4Id); // 美元户退回 100+2=102 -> 1000.00；日元卡扣回 15000 -> 15000.00
        fortuneBillService.remove(bookId, bill5Id); // 未确认账单删除不影响余额 -> 10440.00
        fortuneBillService.remove(bookId, bill6Id); // 工资卡退回 60 -> 10440 + 60 = 10500.00（恰好等于盘点调账后的 10500.00！）

        assertThat(accountBalance(cnyCurrentAccId)).isEqualByComparingTo("10500.00");
        assertThat(accountBalance(cnyCreditAccId)).isEqualByComparingTo("-500.00");
        assertThat(accountBalance(usdAssetAccId)).isEqualByComparingTo("1000.00");
        assertThat(accountBalance(jpyCurrentAccId)).isEqualByComparingTo("15000.00");
        assertThat(accountBalance(cnyLoanAccId)).isEqualByComparingTo("-3000.00");
        assertThat(fortuneFileRepo.getByBillId(bill1Id)).isEmpty();

        // 删除非默认空白账本 autoBookId
        fortuneBookService.remove(autoBookId);
        assertThat(fortuneBookRepo.getById(autoBookId)).isNull();

        // =====================================================================
        // 阶段 12：保留活跃账单/归物附件/单据/周期规则后执行账号自助注销，校验级联清理与零孤儿残留
        // =====================================================================
        // 在注销前再写入一笔带附件的账单与一条周期规则，确保注销链路覆盖全部非空子表级联清理
        FortuneBillAddCommand finalBillCmd = buildExpenseCommand(
                bookId, cnyCurrentAccId, expL3.getCategoryId(), "55.00", true, true);
        finalBillCmd.setFileList(List.of(
                new MockMultipartFile("files", "before-close.png", "image/png", "FINAL_ATTACHMENT".getBytes(StandardCharsets.UTF_8))
        ));
        Long finalBillId = fortuneBillService.add(finalBillCmd);
        assertThat(fortuneFileRepo.getByBillId(finalBillId)).hasSize(1);
        assertThat(fortuneFileRepo.getByGoodsKeeperId(keeperId)).hasSize(1);

        // 错误密码注销必须被拦截
        DeleteAccountCommand wrongDelCmd = new DeleteAccountCommand();
        wrongDelCmd.setPassword(encryptRsa("WrongPassword#123"));
        assertThatThrownBy(() -> userApplicationService.deleteAccountBySelf(mainLoginUser, wrongDelCmd))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.USER_PASSWORD_IS_NOT_CORRECT);

        // 正确 RSA 密码执行自助注销
        DeleteAccountCommand validDelCmd = new DeleteAccountCommand();
        validDelCmd.setPassword(encryptRsa(mainRawPwd));
        userApplicationService.deleteAccountBySelf(mainLoginUser, validDelCmd);

        // 1) 用户主表已逻辑删除且敏感字段已完成匿名化脱敏，会话缓存已彻底清除
        Integer activeUserRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE user_id = ? AND deleted = 0", Integer.class, mainUserId);
        assertThat(activeUserRows).isZero();
        String anonymizedName = jdbcTemplate.queryForObject(
                "SELECT username FROM sys_user WHERE user_id = ?", String.class, mainUserId);
        String anonymizedEmail = jdbcTemplate.queryForObject(
                "SELECT email FROM sys_user WHERE user_id = ?", String.class, mainUserId);
        assertThat(anonymizedName).isEqualTo("deleted_user_" + mainUserId);
        assertThat(anonymizedEmail).isEmpty();
        assertThat(cacheService.loginUserCache.getObjectById(mainLoginUser.getCachedKey())).isNull();

        // 2) 该用户独有的两个分组（initialDefaultGroupId, workGroupId）及下属账本、账户、账单、单据、归物、附件、周期规则全部 0 活跃残留！
        List<Long> ownedGroupIds = List.of(initialDefaultGroupId, workGroupId);
        for (Long gid : ownedGroupIds) {
            assertThat(countActive("fortune_group", "group_id", gid)).isZero();
            assertThat(countActive("fortune_user_group_relation", "group_id", gid)).isZero();
            assertThat(countActive("fortune_account", "group_id", gid)).isZero();
            assertThat(countActive("fortune_book", "group_id", gid)).isZero();
        }
        assertThat(countActive("fortune_bill", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_category", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_tag", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_payee", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_member", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_goods_keeper", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_finance_order", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_recurring_bill_rule", "book_id", bookId)).isZero();
        assertThat(countActive("fortune_file", "bill_id", finalBillId)).isZero();
        assertThat(countActive("fortune_file", "goods_keeper_id", keeperId)).isZero();

        // 3) 另一名独立注册用户（collabUsername）的数据完全不受影响
        Integer collabActive = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username = ? AND deleted = 0", Integer.class, collabUsername);
        assertThat(collabActive).isEqualTo(1);
    }

    private void assertEmptyQueriesConsistent(Long emptyGroupId, Long emptyBookId) {
        // 1. 账单分页与收支汇总（空账本）
        FortuneBillQuery billQuery = new FortuneBillQuery();
        billQuery.setBookId(emptyBookId);
        PageDTO<FortuneBillBo> emptyBills = fortuneBillService.getPage(billQuery);
        assertThat(emptyBills.getTotal()).isZero();
        assertThat(emptyBills.getRows()).isEmpty();

        BillStatisticsVo emptyStats = fortuneBillService.getBillStatistics(billQuery);
        assertThat(emptyStats.getIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(emptyStats.getExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(emptyStats.getSurplus()).isEqualByComparingTo(BigDecimal.ZERO);

        // 2. 首页聚合看板（空分组+空账本）
        DashboardQuery dashQuery = new DashboardQuery();
        dashQuery.setBookId(emptyBookId);
        dashQuery.setPeriodType(1);
        DashboardVo dash = fortuneIncludeService.getDashboard(dashQuery);
        assertThat(dash.getPeriod().getIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getPeriod().getExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getTotalAssets()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getTotalLiabilities()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getNetAssets()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getMaxSingleExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dash.getUnconfirmedCount()).isZero();
        assertThat(dash.getPendingReceivable()).isZero();
        assertThat(dash.getRecentTrend()).hasSize(7);

        // 3. 资产负债与信用卡总览（空分组）
        assertThat(fortuneAccountService.getTotalAssets(emptyGroupId)).isEmpty();
        assertThat(fortuneAccountService.getTotalLiabilities(emptyGroupId)).isEmpty();
        assertThat(fortuneAccountService.getAssetsByAccountType(emptyGroupId)).isEmpty();
        assertThat(fortuneAccountService.getCreditCardOverview(emptyGroupId)).isEmpty();
        FortuneAssetsLiabilitiesVo al = fortuneAccountService.getFortuneAssetsLiabilities(emptyGroupId);
        assertThat(al.getTotalAssets()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(al.getTotalLiabilities()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(al.getNetAssets()).isEqualByComparingTo(BigDecimal.ZERO);

        // 4. 分类/标签/交易对象饼图柱状图与趋势（空账本）
        CategoryIncludeQuery catInc = new CategoryIncludeQuery();
        catInc.setBookId(emptyBookId);
        assertThat(fortuneBillService.getCategoryExpense(catInc)).isEmpty();
        assertThat(fortuneBillService.getCategoryIncome(catInc)).isEmpty();

        TagIncludeQuery tagInc = new TagIncludeQuery();
        tagInc.setBookId(emptyBookId);
        assertThat(fortuneBillService.getTagExpense(tagInc)).isEmpty();
        assertThat(fortuneBillService.getTagIncome(tagInc)).isEmpty();

        PayeeIncludeQuery payeeInc = new PayeeIncludeQuery();
        payeeInc.setBookId(emptyBookId);
        assertThat(fortuneBillService.getPayeeExpense(payeeInc)).isEmpty();
        assertThat(fortuneBillService.getPayeeIncome(payeeInc)).isEmpty();

        BillTrendsQuery trendsQuery = new BillTrendsQuery();
        trendsQuery.setBookId(emptyBookId);
        trendsQuery.setTimeGranularity(1);
        trendsQuery.setTimePoint(LocalDateTime.of(2026, 5, 15, 12, 0));
        assertThat(fortuneBillService.getExpenseTrends(trendsQuery)).hasSize(7)
                .allMatch(item -> item.getValue().compareTo(BigDecimal.ZERO) == 0);
        assertThat(fortuneBillService.getIncomeTrends(trendsQuery)).hasSize(7)
                .allMatch(item -> item.getValue().compareTo(BigDecimal.ZERO) == 0);

        // 5. 收支日历与热力图（空账本）
        IncomeExpenseCalendarQuery calQuery = new IncomeExpenseCalendarQuery();
        calQuery.setBookId(emptyBookId);
        calQuery.setGranularity(2);
        calQuery.setYear(2026);
        IncomeExpenseCalendarVo calVo = fortuneIncludeService.getIncomeExpenseCalendar(calQuery);
        assertThat(calVo.getItems()).hasSize(12)
                .allMatch(i -> i.getIncome().compareTo(BigDecimal.ZERO) == 0 && i.getExpense().compareTo(BigDecimal.ZERO) == 0);

        CalendarHeatmapQuery heatQuery = new CalendarHeatmapQuery();
        heatQuery.setBookId(emptyBookId);
        heatQuery.setYear(2026);
        assertThat(fortuneIncludeService.getCalendarHeatmap(heatQuery)).hasSize(365);

        BillIncludeQuery incQuery = new BillIncludeQuery();
        incQuery.setBookId(emptyBookId);
        incQuery.setStartDate(LocalDate.of(2026, 5, 1));
        incQuery.setEndDate(LocalDate.of(2026, 5, 7));
        assertThat(fortuneIncludeService.getAccountInclude(incQuery)).isEmpty();
        assertThat(fortuneIncludeService.getMemberInclude(incQuery)).isEmpty();
        assertThat(fortuneIncludeService.getBillTypeDistribution(incQuery)).isEmpty();

        // 6. 归物空列表与空统计（COALESCE 零值保证，绝不返回 null）
        FortuneGoodsKeeperQuery gkQuery = new FortuneGoodsKeeperQuery();
        gkQuery.setBookId(emptyBookId);
        assertThat(fortuneGoodsKeeperService.getPage(gkQuery).getRows()).isEmpty();
        FortuneGoodsKeeperStatisticsVo gkEmptyStats = fortuneGoodsKeeperService.getGoodsKeeperStatistics(emptyBookId);
        assertThat(gkEmptyStats).isNotNull();
        assertThat(gkEmptyStats.getAllPrice()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gkEmptyStats.getAllDailyPrice()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gkEmptyStats.getActivePrice()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gkEmptyStats.getActiveDailyPrice()).isEqualByComparingTo(BigDecimal.ZERO);

        // 7. 单据空分页与空汇总
        FinanceOrderPageQuery orderPageQuery = new FinanceOrderPageQuery();
        orderPageQuery.setBookId(emptyBookId);
        assertThat(financeOrderQueryService.page(orderPageQuery).getRows()).isEmpty();
        FinanceOrderSummaryVo orderSummary = financeOrderQueryService.summary(emptyBookId);
        assertThat(new BigDecimal(orderSummary.getReceivableAmount())).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(new BigDecimal(orderSummary.getPayableAmount())).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(new BigDecimal(orderSummary.getReimbursementAmount())).isEqualByComparingTo(BigDecimal.ZERO);

        // 8. 分类/标签/商户/成员/账户带未命中筛选条件查询（验证不会生成空 IN () 报错）
        FortuneCategoryQuery missCat = new FortuneCategoryQuery();
        missCat.setBookId(emptyBookId);
        missCat.setRecycleBin(Boolean.FALSE);
        missCat.setCategoryName("不存在的分类关键字XYZ");
        assertThat(fortuneCategoryService.getPage(missCat).getRows()).isEmpty();

        FortuneTagQuery missTag = new FortuneTagQuery();
        missTag.setBookId(emptyBookId);
        missTag.setRecycleBin(Boolean.FALSE);
        missTag.setTagName("不存在的标签关键字XYZ");
        assertThat(fortuneTagService.getPage(missTag).getRows()).isEmpty();

        FortunePayeeQuery missPayee = new FortunePayeeQuery();
        missPayee.setBookId(emptyBookId);
        missPayee.setRecycleBin(Boolean.FALSE);
        missPayee.setPayeeName("不存在的商户XYZ");
        assertThat(fortunePayeeService.getPage(missPayee).getRecords()).isEmpty();

        FortuneMemberQuery missMember = new FortuneMemberQuery();
        missMember.setBookId(emptyBookId);
        missMember.setRecycleBin(Boolean.FALSE);
        missMember.setMemberName("不存在的成员XYZ");
        assertThat(fortuneMemberService.getPage(missMember).getRows()).isEmpty();

        FortuneAccountQuery missAcc = new FortuneAccountQuery();
        missAcc.setGroupId(emptyGroupId);
        missAcc.setRecycleBin(Boolean.FALSE);
        missAcc.setAccountName("不存在的账户XYZ");
        assertThat(fortuneAccountService.getPage(missAcc).getRecords()).isEmpty();
    }

    private void registerViaPublicApi(String username, String nickname, String rawPassword, Long roleId) {
        CaptchaDTO captcha = loginRest.getCaptchaImg().getData();
        RegisterCommand cmd = new RegisterCommand();
        cmd.setUsername(username);
        cmd.setNickname(nickname);
        cmd.setPassword(rawPassword);
        cmd.setRoleId(roleId);
        if (Boolean.TRUE.equals(captcha.getIsCaptchaOn())) {
            String answer = cacheService.captchaCache.getObjectOnlyInCacheById(captcha.getCaptchaCodeKey());
            cmd.setCaptchaCodeKey(captcha.getCaptchaCodeKey());
            cmd.setCaptchaCode(answer);
        }
        ResponseDTO<Void> res = loginRest.register(cmd);
        assertThat(res.getCode()).isEqualTo(ErrorCode.SUCCESS.code());
    }

    private TokenDTO loginViaPublicApi(String username, String rawPassword) {
        CaptchaDTO captcha = loginRest.getCaptchaImg().getData();
        LoginCommand loginCmd = new LoginCommand();
        loginCmd.setUsername(username);
        loginCmd.setPassword(encryptRsa(rawPassword));
        if (Boolean.TRUE.equals(captcha.getIsCaptchaOn())) {
            String answer = cacheService.captchaCache.getObjectOnlyInCacheById(captcha.getCaptchaCodeKey());
            loginCmd.setCaptchaCodeKey(captcha.getCaptchaCodeKey());
            loginCmd.setCaptchaCode(answer);
        }
        return loginRest.login(loginCmd).getData();
    }

    private String encryptRsa(String plainText) {
        String publicKey = loginRest.getRsaPublicKey().getData();
        return SecureUtil.rsa(null, publicKey).encryptBase64(plainText, KeyType.PublicKey);
    }

    private Long awaitDefaultGroupCreated(Long userId) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            Long defaultGroupId = userGroupRelationService.getDefaultGroupId();
            if (defaultGroupId != null && !fortuneBookService.getByGroupId(defaultGroupId).isEmpty()) {
                return defaultGroupId;
            }
            Thread.sleep(100L);
        }
        throw new AssertionError("等待用户注册异步初始化默认分组与模板账本超时, userId=" + userId);
    }

    private Long createAccount(Long groupId, String name, Integer type, String currency,
                               BigDecimal balance, BigDecimal creditLimit) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(type);
        cmd.setCurrencyCode(currency);
        cmd.setBalance(balance);
        cmd.setCreditLimit(creditLimit);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setCardNo("6222-8888");
        cmd.setRemark("初始账户备注");
        fortuneAccountService.add(cmd);

        FortuneAccountQuery query = new FortuneAccountQuery();
        query.setGroupId(groupId);
        query.setRecycleBin(Boolean.FALSE);
        query.setAccountName(name);
        return fortuneAccountService.getPage(query).getRecords().stream()
                .filter(a -> name.equals(a.getAccountName()))
                .findFirst()
                .orElseThrow()
                .getAccountId();
    }

    private FortuneCategoryModel createCategory(Long bookId, String name, Integer type, Long parentId) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type);
        cmd.setParentId(parentId);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        cmd.setRemark("分类备注");
        return fortuneCategoryService.add(cmd);
    }

    private FortuneTagModel createTag(Long bookId, String name, Long parentId) {
        FortuneTagAddCommand cmd = new FortuneTagAddCommand();
        cmd.setBookId(bookId);
        cmd.setTagName(name);
        cmd.setParentId(parentId);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransfer(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        cmd.setRemark("标签备注");
        return fortuneTagService.add(cmd);
    }

    private Long createPayee(Long bookId, String name, boolean canExpense, boolean canIncome) {
        FortunePayeeAddCommand cmd = new FortunePayeeAddCommand();
        cmd.setBookId(bookId);
        cmd.setPayeeName(name);
        cmd.setCanExpense(canExpense);
        cmd.setCanIncome(canIncome);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        cmd.setRemark("商户备注");
        fortunePayeeService.add(cmd);
        FortunePayeeQuery q = new FortunePayeeQuery();
        q.setBookId(bookId);
        q.setRecycleBin(Boolean.FALSE);
        q.setPayeeName(name);
        return fortunePayeeService.getPage(q).getRecords().stream()
                .filter(p -> name.equals(p.getPayeeName()))
                .findFirst()
                .map(FortunePayeeEntity::getPayeeId)
                .orElseThrow();
    }

    private Long createMember(Long bookId, String name) {
        FortuneMemberAddCommand cmd = new FortuneMemberAddCommand();
        cmd.setBookId(bookId);
        cmd.setMemberName(name);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        cmd.setRemark("成员备注");
        fortuneMemberService.add(cmd);
        FortuneMemberQuery q = new FortuneMemberQuery();
        q.setBookId(bookId);
        q.setRecycleBin(Boolean.FALSE);
        q.setMemberName(name);
        return fortuneMemberService.getPage(q).getRows().stream()
                .filter(m -> name.equals(m.getMemberName()))
                .findFirst()
                .map(FortuneMemberVo::getMemberId)
                .orElseThrow();
    }

    private FortuneBillAddCommand buildExpenseCommand(Long bookId, Long accountId, Long categoryId,
                                                      String amount, boolean confirm, boolean include) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setTitle("支出测试-" + amount);
        cmd.setTradeTime(LocalDateTime.of(2026, 5, 15, 12, 0));
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        cmd.setConfirm(confirm);
        cmd.setInclude(include);
        return cmd;
    }

    private FortuneBillAddCommand buildIncomeCommand(Long bookId, Long accountId, Long categoryId,
                                                     String amount, boolean confirm, boolean include) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setTitle("收入测试-" + amount);
        cmd.setTradeTime(LocalDateTime.of(2026, 5, 15, 12, 0));
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.INCOME.getValue());
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        cmd.setConfirm(confirm);
        cmd.setInclude(include);
        return cmd;
    }

    private FortuneBillAddCommand buildTransferCommand(Long bookId, Long fromAccountId, Long toAccountId,
                                                       String amount, boolean confirm, boolean include) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setTitle("转账测试-" + amount);
        cmd.setTradeTime(LocalDateTime.of(2026, 5, 15, 12, 0));
        cmd.setAccountId(fromAccountId);
        cmd.setToAccountId(toAccountId);
        cmd.setBillType(BillTypeEnum.TRANSFER.getValue());
        cmd.setAmount(new BigDecimal(amount));
        cmd.setCategoryAmountPair(List.of());
        cmd.setConfirm(confirm);
        cmd.setInclude(include);
        return cmd;
    }

    private FinanceOrderMutationVo addOrderPrincipalEntry(Long bookId, Long orderId, Long accountId,
                                                          int billType, String amount, Long categoryId,
                                                          Long expectedVersion) {
        FinanceOrderEntryCommand entry = new FinanceOrderEntryCommand();
        entry.setBookId(bookId);
        entry.setOrderId(orderId);
        entry.setTitle("单据本金分录-" + amount);
        entry.setTradeTime(LocalDateTime.of(2026, 5, 16, 10, 0));
        entry.setAccountId(accountId);
        entry.setBillType(billType);
        entry.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
        entry.setConfirm(Boolean.TRUE);
        entry.setInclude(Boolean.TRUE);
        entry.setAmount(new BigDecimal(amount));
        entry.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        entry.setRequestId(UUID.randomUUID().toString());
        entry.setExpectedVersion(expectedVersion);

        return financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(bookId)
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(entry)
                .requestId(entry.getRequestId())
                .expectedVersion(expectedVersion)
                .build());
    }

    private BigDecimal accountBalance(Long accountId) {
        return fortuneAccountRepo.getById(accountId).getBalance();
    }

    private int countActive(String table, String column, Long id) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ? AND deleted = 0",
                Integer.class, id);
        return Objects.requireNonNullElse(count, 0);
    }

    private static Path createTempDirectory(String prefix) {
        try {
            return Files.createTempDirectory(prefix);
        } catch (IOException e) {
            throw new IllegalStateException("创建临时测试目录失败", e);
        }
    }

    @AfterAll
    static void clearAuthContext() {
        SecurityContextHolder.clearContext();
    }
}
