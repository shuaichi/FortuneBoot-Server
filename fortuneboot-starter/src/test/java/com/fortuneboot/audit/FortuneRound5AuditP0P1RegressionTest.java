package com.fortuneboot.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.RecoveryStrategyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleModifyCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderReconciliationConfirmCommand;
import com.fortuneboot.domain.command.user.RegisterCommand;
import com.fortuneboot.domain.common.vo.SelectOptionsVo;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderReconciliationVo;
import com.fortuneboot.factory.fortune.factory.FortuneRecurringBillRuleFactory;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneRecurringBillRuleModel;
import com.fortuneboot.infrastructure.filter.ApiPrefixRewriteFilter;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.rest.fortune.FortuneGroupRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.exporter.FortuneBillImportExcelExporter;
import com.fortuneboot.service.fortune.importer.FortuneBillImportResponse;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.fortune.order.FinanceOrderReconciliationService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillRecoveryService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.system.UserApplicationService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("第五轮全仓审计 P0/P1 缺陷修复回归测试套件")
class FortuneRound5AuditP0P1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneGroupRest fortuneGroupRest;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneBillImportService fortuneBillImportService;
    @Autowired
    private FortuneBillImportExcelExporter fortuneBillImportExcelExporter;
    @Autowired
    private FortuneBillRepo fortuneBillRepo;
    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;
    @Autowired
    private FinanceOrderReconciliationService financeOrderReconciliationService;
    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillRecoveryService fortuneRecurringBillRecoveryService;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillRuleFactory fortuneRecurringBillRuleFactory;
    @Autowired
    private UserApplicationService userApplicationService;
    @Autowired
    private SysRoleRepo sysRoleRepo;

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
    @DisplayName("P0-1：Excel 导入金额留空且分类正负相抵为 0 叠加优惠附加费时前置拦截，绝不凭空向账户入账")
    void p0_1_zeroNetCategorySumWithDiscountRejectedInExcelImport() {
        FortuneGroupVo group = createTestGroup("R5-P01零额印钞拦截组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "导入支票卡", new BigDecimal("500.00"), new BigDecimal("500.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "导入支票卡");
        addCategory(bookId, "餐饮", CategoryTypeEnum.EXPENSE);
        addCategory(bookId, "购物", CategoryTypeEnum.EXPENSE);

        FortuneBillImportExcelVo rowVo = new FortuneBillImportExcelVo();
        rowVo.setTitle("零额套利单");
        rowVo.setTradeTime(LocalDateTime.of(2026, 12, 20, 12, 0));
        rowVo.setBillType("支出");
        rowVo.setAccount("导入支票卡");
        rowVo.setCategoryAmounts("餐饮:50；购物:-50");
        rowVo.setAmount(null);
        rowVo.setConfirm("是");
        rowVo.setInclude("是");
        rowVo.setExtras("优惠:100:转出账户:餐饮");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CustomExcelUtil.writeToOutputStream(List.of(rowVo), FortuneBillImportExcelVo.class, baos);
        MockMultipartFile file = new MockMultipartFile(
                "file", "zero_mint.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                baos.toByteArray());

        FortuneBillImportResponse response = fortuneBillImportService.importByExcel(bookId, file);
        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getErrorFile()).isNotEmpty();
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("P0-2：自助注册来源（UserSourceEnum.REGISTER）强制校验目标角色 allow_register=true 且处于启用状态")
    void p0_2_selfRegistrationRejectsNonRegisterableOrDisabledRole() {
        SysRoleEntity internalOpsRole = new SysRoleEntity();
        internalOpsRole.setRoleName("内部审计员-" + System.nanoTime());
        internalOpsRole.setRoleKey("internal_auditor_" + System.nanoTime());
        internalOpsRole.setRoleSort(10);
        internalOpsRole.setDataScope(1);
        internalOpsRole.setStatus(StatusEnum.ENABLE.getValue());
        internalOpsRole.setAllowRegister(Boolean.FALSE);
        internalOpsRole.setIsAdmin(Boolean.FALSE);
        sysRoleRepo.save(internalOpsRole);

        SysRoleEntity disabledRegRole = new SysRoleEntity();
        disabledRegRole.setRoleName("停用开放角色-" + System.nanoTime());
        disabledRegRole.setRoleKey("disabled_reg_" + System.nanoTime());
        disabledRegRole.setRoleSort(11);
        disabledRegRole.setDataScope(5);
        disabledRegRole.setStatus(StatusEnum.DISABLE.getValue());
        disabledRegRole.setAllowRegister(Boolean.TRUE);
        disabledRegRole.setIsAdmin(Boolean.FALSE);
        sysRoleRepo.save(disabledRegRole);

        SecurityContextHolder.clearContext();

        RegisterCommand cmdDisallow = new RegisterCommand();
        cmdDisallow.setUsername("reg_hack_" + System.nanoTime());
        cmdDisallow.setNickname("越权测试");
        cmdDisallow.setPassword("Pass_123456");
        cmdDisallow.setRoleId(internalOpsRole.getRoleId());
        cmdDisallow.setSource(UserSourceEnum.REGISTER.getValue());
        cmdDisallow.setStatus(StatusEnum.ENABLE.getValue());

        assertThatThrownBy(() -> userApplicationService.addUser(cmdDisallow))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);

        RegisterCommand cmdDisabled = new RegisterCommand();
        cmdDisabled.setUsername("reg_dis_" + System.nanoTime());
        cmdDisabled.setNickname("停用角色注册");
        cmdDisabled.setPassword("Pass_123456");
        cmdDisabled.setRoleId(disabledRegRole.getRoleId());
        cmdDisabled.setSource(UserSourceEnum.REGISTER.getValue());
        cmdDisabled.setStatus(StatusEnum.ENABLE.getValue());

        assertThatThrownBy(() -> userApplicationService.addUser(cmdDisabled))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
    }

    @Test
    @DisplayName("P1-1 & P1-4：已启用周期规则改 Cron 推进 lastRecoveryCheck 不误补账；RECENT_N_RECOVERY 超千次停机精准恢复最近 N 次")
    void p1_1_and_p1_4_recurringModifyScheduleAdvancesBaselineAndRecentNRecoversLatestWindow() {
        FortuneGroupVo group = createTestGroup("R5-周期记账回归组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "周期主账户", new BigDecimal("5000.00"), new BigDecimal("5000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "周期主账户");
        FortuneCategoryModel expCat = addCategory(bookId, "房租订阅", CategoryTypeEnum.EXPENSE);

        // 1. P1-1：已启用月度规则 -> 模拟上次执行在 5 天前 -> 在启用态下将 Cron 修改为每小时 -> 重启补偿必须 0 误补单
        FortuneRecurringBillRuleAddCommand addCmd = buildRecurringCommand(
                bookId, acc.getAccountId(), expCat.getCategoryId(), "月度改每小时规则",
                "0 0 9 1 * ?", RecoveryStrategyEnum.FULL_RECOVERY.getValue(), null);
        fortuneRecurringBillService.addNewRule(addCmd);

        FortuneRecurringBillRuleEntity rule = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                                .eq(FortuneRecurringBillRuleEntity::getRuleName, "月度改每小时规则"))
                .getFirst();

        LocalDateTime fiveDaysAgo = LocalDateTime.now().minusDays(5);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, rule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, fiveDaysAgo)
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, fiveDaysAgo));

        FortuneRecurringBillRuleModifyCommand modifyCronCmd = new FortuneRecurringBillRuleModifyCommand();
        modifyCronCmd.setRuleId(rule.getRuleId());
        modifyCronCmd.setBookId(bookId);
        modifyCronCmd.setRuleName("月度改每小时规则");
        modifyCronCmd.setCronExpression("0 0 * * * ?");
        modifyCronCmd.setEnable(Boolean.TRUE);
        modifyCronCmd.setStartDate(LocalDate.now().minusDays(10));
        modifyCronCmd.setRecoveryStrategy(RecoveryStrategyEnum.FULL_RECOVERY.getValue());
        modifyCronCmd.setBillRequest(addCmd.getBillRequest());

        LocalDateTime beforeModify = LocalDateTime.now().minusSeconds(1);
        fortuneRecurringBillService.modifyRule(modifyCronCmd);

        FortuneRecurringBillRuleModel updatedModel = fortuneRecurringBillRuleFactory.loadById(rule.getRuleId());
        assertThat(updatedModel.getLastRecoveryCheck()).isAfterOrEqualTo(beforeModify);

        fortuneRecurringBillRecoveryService.performRecovery(updatedModel);
        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("5000.00");
        fortuneRecurringBillService.removeRule(bookId, rule.getRuleId());

        // 2. P1-4：RECENT_N_RECOVERY(maxRecoveryCount=2) 在每小时 Cron 停机 1200 小时（50天 > 1000 次）时，精准恢复最近 2 小时
        FortuneRecurringBillRuleAddCommand recentCmd = buildRecurringCommand(
                bookId, acc.getAccountId(), expCat.getCategoryId(), "超千次停机恢复规则",
                "0 0 * * * ?", RecoveryStrategyEnum.RECENT_N_RECOVERY.getValue(), 2L);
        recentCmd.setStartDate(LocalDate.now().minusDays(60));
        fortuneRecurringBillService.addNewRule(recentCmd);

        FortuneRecurringBillRuleEntity recentRule = fortuneRecurringBillRuleRepo.list(
                        new LambdaQueryWrapper<FortuneRecurringBillRuleEntity>()
                                .eq(FortuneRecurringBillRuleEntity::getBookId, bookId)
                                .eq(FortuneRecurringBillRuleEntity::getRuleName, "超千次停机恢复规则"))
                .getFirst();

        LocalDateTime twelveHundredHoursAgo = LocalDateTime.now().minusHours(1200);
        fortuneRecurringBillRuleRepo.update(null, new LambdaUpdateWrapper<FortuneRecurringBillRuleEntity>()
                .eq(FortuneRecurringBillRuleEntity::getRuleId, recentRule.getRuleId())
                .set(FortuneRecurringBillRuleEntity::getCreateTime, twelveHundredHoursAgo)
                .set(FortuneRecurringBillRuleEntity::getLastExecutedTime, twelveHundredHoursAgo)
                .set(FortuneRecurringBillRuleEntity::getLastRecoveryCheck, twelveHundredHoursAgo));

        FortuneRecurringBillRuleModel recentModel = fortuneRecurringBillRuleFactory.loadById(recentRule.getRuleId());
        fortuneRecurringBillRecoveryService.performRecovery(recentModel);

        assertThat(fortuneAccountRepo.getById(acc.getAccountId()).getBalance()).isEqualByComparingTo("4800.00");
        FortuneRecurringBillRuleEntity afterRecentRecover = fortuneRecurringBillRuleRepo.getById(recentRule.getRuleId());
        assertThat(afterRecentRecover.getLastExecutedTime()).isAfter(LocalDateTime.now().minusHours(3));
        fortuneRecurringBillService.removeRule(bookId, recentRule.getRuleId());
    }

    @Test
    @DisplayName("P1-2：单据 V2 对账扫描精准识别跨账本关联流水（CROSS_BOOK），阻断错误安全回填与人工确认")
    void p1_2_reconciliationScannerDetectsCrossBookBillsAndBlocksBackfillAndManualConfirm() {
        FortuneGroupVo group = createTestGroup("R5-跨账本单据对账组");
        Long groupId = group.getGroupId();
        Long bookIdA = group.getDefaultBookId();

        FortuneBookAddCommand bookBCmd = new FortuneBookAddCommand();
        bookBCmd.setGroupId(groupId);
        bookBCmd.setBookName("副账本B");
        bookBCmd.setDefaultCurrency("CNY");
        FortuneBookModel bookB = fortuneBookService.add(bookBCmd);
        Long bookIdB = bookB.getBookId();

        fortuneAccountService.add(buildAccountAddCmd(groupId, "对账卡", new BigDecimal("1000.00"), new BigDecimal("1000.00")));
        FortuneAccountEntity acc = findAccountByName(groupId, "对账卡");

        FortuneFinanceOrderEntity orderA = new FortuneFinanceOrderEntity();
        orderA.setBookId(bookIdA);
        orderA.setTitle("待核对跨账本报销单");
        orderA.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        orderA.setStatus(FinanceOrderStatusEnum.USING.getValue());
        orderA.setCurrencyCode("CNY");
        orderA.setOutAmount(new BigDecimal("100.00"));
        orderA.setInAmount(BigDecimal.ZERO);
        orderA.setAdjustedAmount(BigDecimal.ZERO);
        orderA.setSubmitTime(LocalDateTime.now().minusDays(1));
        orderA.setVersion(0L);
        orderA.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.REVIEW_REQUIRED.getValue());
        fortuneFinanceOrderRepo.save(orderA);

        FortuneBillEntity crossBookBill = new FortuneBillEntity();
        crossBookBill.setBookId(bookIdB);
        crossBookBill.setOrderId(orderA.getOrderId());
        crossBookBill.setAccountId(acc.getAccountId());
        crossBookBill.setBillType(BillTypeEnum.ADVANCE.getValue());
        crossBookBill.setTitle("错挂在副账本B的垫付流水");
        crossBookBill.setAmount(new BigDecimal("100.00"));
        crossBookBill.setConvertedAmount(new BigDecimal("100.00"));
        crossBookBill.setTradeTime(LocalDateTime.now().minusHours(2));
        crossBookBill.setConfirm(Boolean.TRUE);
        crossBookBill.setInclude(Boolean.TRUE);
        crossBookBill.setRecycleBin(Boolean.FALSE);
        crossBookBill.setOrderLedgerVersion(0);
        fortuneBillRepo.save(crossBookBill);

        List<FinanceOrderReconciliationVo> reportsA = financeOrderReconciliationService.backfillSafe(bookIdA);
        assertThat(reportsA).anySatisfy(r -> {
            assertThat(r.getOrderId()).isEqualTo(orderA.getOrderId());
            assertThat(r.getIssueCodes()).contains("CROSS_BOOK");
            assertThat(r.isCashEffectKnown()).isFalse();
        });
        assertThat(fortuneFinanceOrderRepo.getById(orderA.getOrderId()).getReconciliationStatus())
                .isEqualTo(FinanceOrderReconciliationStatusEnum.REVIEW_REQUIRED.getValue());

        FinanceOrderReconciliationConfirmCommand confirmCmd = new FinanceOrderReconciliationConfirmCommand();
        confirmCmd.setBookId(bookIdA);
        confirmCmd.setOrderId(orderA.getOrderId());
        confirmCmd.setExpectedVersion(0L);
        confirmCmd.setRequestId(UUID.randomUUID().toString());
        assertThatThrownBy(() -> financeOrderRequestService.confirmReconciliation(confirmCmd))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.Business.ORDER_RECONCILIATION_REQUIRED);

        List<FinanceOrderReconciliationVo> reportsB = financeOrderReconciliationService.preview(bookIdB);
        assertThat(reportsB).anySatisfy(r -> {
            assertThat(r.getBillId()).isEqualTo(crossBookBill.getBillId());
            assertThat(r.getIssueCodes()).contains("CROSS_BOOK");
        });
    }

    @Test
    @DisplayName("P1-3 & P1-6 & P2：分组货币模板下拉过滤零汇率币种、冲正转账导出回导闭环防 NPE，以及非根 context-path API 前缀重写")
    void p1_3_p1_6_and_p2_currencyDropdownExportRoundTripAndContextPathRewrite() throws Exception {
        // 1. P1-3：GET /fortune/group/getCurrencyTemplate 不再暴露 BTC/XAU/XPD/XPT 零汇率占位项
        ResponseDTO<List<SelectOptionsVo>> currencyResp = fortuneGroupRest.getCurrencyTemplate();
        Set<String> labels = currencyResp.getData().stream()
                .map(SelectOptionsVo::getLabel)
                .collect(Collectors.toSet());
        assertThat(labels).contains("CNY", "USD")
                .doesNotContain("BTC", "XAU", "XPD", "XPT");

        // 2. P1-6：账单列表若存在 null 标签/成员元素，可回导导出不抛 NullPointerException，且冲正负数转账可直接回导
        FortuneGroupVo group = createTestGroup("R5-冲正导出回导组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();
        fortuneAccountService.add(buildAccountAddCmd(groupId, "卡A", new BigDecimal("100.00"), new BigDecimal("100.00")));
        fortuneAccountService.add(buildAccountAddCmd(groupId, "卡B", new BigDecimal("200.00"), new BigDecimal("200.00")));
        FortuneAccountEntity accA = findAccountByName(groupId, "卡A");
        FortuneAccountEntity accB = findAccountByName(groupId, "卡B");

        FortuneBillBo bo = new FortuneBillBo(new FortuneBillEntity());
        bo.setTitle("含历史软删标签冲正转账");
        bo.setTradeTime(LocalDateTime.of(2026, 12, 20, 10, 0));
        bo.setBillType(BillTypeEnum.TRANSFER.getValue());
        bo.setAccountName("卡A");
        bo.setToAccountName("卡B");
        bo.setAmount(new BigDecimal("-50.00"));
        bo.setConfirm(Boolean.TRUE);
        bo.setInclude(Boolean.TRUE);
        FortuneTagEntity validTag = new FortuneTagEntity();
        validTag.setTagName("已删标签");
        FortuneMemberEntity validMember = new FortuneMemberEntity();
        validMember.setMemberName("已删成员");
        bo.setTagList(Arrays.asList(null, validTag));
        bo.setMemberList(Arrays.asList(validMember, null));

        List<FortuneBillImportExcelVo> exported = fortuneBillImportExcelExporter.toImportExcelRows(List.of(bo));
        assertThat(exported).hasSize(1);
        assertThat(exported.getFirst().getTags()).isEqualTo("已删标签");
        assertThat(exported.getFirst().getMembers()).isEqualTo("已删成员");
        assertThat(exported.getFirst().getAmount()).isEqualByComparingTo("-50.00");

        // 清空未创建标签/成员后回导冲正转账，验证转出账户 +50、转入账户 -50 闭环入账
        exported.getFirst().setTags(null);
        exported.getFirst().setMembers(null);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CustomExcelUtil.writeToOutputStream(exported, FortuneBillImportExcelVo.class, baos);
        MockMultipartFile file = new MockMultipartFile(
                "file", "reversal_transfer.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                baos.toByteArray());
        FortuneBillImportResponse importResp = fortuneBillImportService.importByExcel(bookId, file);
        assertThat(importResp.isSuccess()).isTrue();
        assertThat(fortuneAccountRepo.getById(accA.getAccountId()).getBalance()).isEqualByComparingTo("150.00");
        assertThat(fortuneAccountRepo.getById(accB.getAccountId()).getBalance()).isEqualByComparingTo("150.00");

        // 3. P2：非根 contextPath WAR 部署下 ApiPrefixRewriteFilter.getServletPath() 剥离 contextPath
        ApiPrefixRewriteFilter filter = new ApiPrefixRewriteFilter("/prod-api");
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/fortuneboot/prod-api/login");
        req.setContextPath("/fortuneboot");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicReference<String> rewrittenUri = new AtomicReference<>();
        AtomicReference<String> rewrittenServletPath = new AtomicReference<>();
        filter.doFilter(req, resp, (request, response) -> {
            HttpServletRequest httpReq = (HttpServletRequest) request;
            rewrittenUri.set(httpReq.getRequestURI());
            rewrittenServletPath.set(httpReq.getServletPath());
        });
        assertThat(rewrittenUri.get()).isEqualTo("/fortuneboot/login");
        assertThat(rewrittenServletPath.get()).isEqualTo("/login");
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
