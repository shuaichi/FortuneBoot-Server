package com.fortuneboot.audit;

import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillExtraAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.FortuneFinanceOrderQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.query.fortune.FortuneRecurringBillRuleQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.config.FlywayConfiguration;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillLogRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.rest.fortune.FortuneIncludeRest;
import com.fortuneboot.rest.system.SysUserRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortunePayeeService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.permission.DataPermissionService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("全仓 P0/P1 业务逻辑与安全基础设施缺陷回归测试套件")
class FortuneBusinessAndSecurityP0P1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private Validator validator;
    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortunePayeeService fortunePayeeService;
    @Autowired
    private FortuneTagService fortuneTagService;
    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;
    @Autowired
    private FortuneRecurringBillExecutor fortuneRecurringBillExecutor;
    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;
    @Autowired
    private FortuneRecurringBillLogRepo fortuneRecurringBillLogRepo;
    @Autowired
    private DataPermissionService dataPermissionService;
    @Autowired
    private FlywayConfiguration flywayConfiguration;

    private Long groupId;
    private Long bookId;
    private Long cnyAccountId;
    private Long cnySecondAccountId;
    private FortuneCategoryModel expenseCategory;
    private FortuneCategoryModel incomeCategory;

    @BeforeEach
    void setUp() {
        authenticateAs(1L, "admin", true);

        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName("P0P1审计回归组-" + System.nanoTime());
        gCmd.setDefaultCurrency("cny"); // 同时验证小写币种自动归一化为 CNY
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);

        FortuneGroupQuery gQuery = new FortuneGroupQuery();
        gQuery.setPageSize(100);
        FortuneGroupVo createdGroup = fortuneGroupService.getFortuneGroupPage(gQuery).getRows().stream()
                .filter(g -> g.getGroupName().equals(gCmd.getGroupName()))
                .findFirst()
                .orElseThrow();
        assertThat(createdGroup.getDefaultCurrency()).isEqualTo("CNY");
        groupId = createdGroup.getGroupId();
        bookId = createdGroup.getDefaultBookId();

        cnyAccountId = createAccount(groupId, "主资金卡", "cny", new BigDecimal("1000.00"));
        cnySecondAccountId = createAccount(groupId, "备用储蓄卡", "CNY", new BigDecimal("500.00"));
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getCurrencyCode()).isEqualTo("CNY");

        expenseCategory = createCategory(bookId, "餐饮消费", CategoryTypeEnum.EXPENSE.getValue(), -1L);
        incomeCategory = createCategory(bookId, "薪资收入", CategoryTypeEnum.INCOME.getValue(), -1L);
    }

    @AfterEach
    void tearDown() {
        if (groupId != null) {
            authenticateAs(1L, "admin", true);
            if (fortuneGroupService.getByGroupId(groupId) != null) {
                fortuneGroupService.remove(groupId);
            }
            groupId = null;
        }
    }

    @Test
    @DisplayName("[P0-1] V1 单据分页查询 FortuneFinanceOrderQuery.bookId 校验不再抛 HV000030 UnexpectedTypeException")
    void financeOrderQuery_validationWorksOnLongBookId() {
        FortuneFinanceOrderQuery validQuery = new FortuneFinanceOrderQuery();
        validQuery.setBookId(100L);
        Set<ConstraintViolation<FortuneFinanceOrderQuery>> none = validator.validate(validQuery);
        assertThat(none).isEmpty();

        FortuneFinanceOrderQuery nullQuery = new FortuneFinanceOrderQuery();
        assertThat(validator.validate(nullQuery)).isNotEmpty();

        FortuneFinanceOrderQuery negativeQuery = new FortuneFinanceOrderQuery();
        negativeQuery.setBookId(-5L);
        assertThat(validator.validate(negativeQuery)).isNotEmpty();
    }

    @Test
    @DisplayName("[P0-2] 普通账单新增与修改阻断超额优惠“反向印钞”、非法附加费用类型/方向、跨收支分类错配及残缺转账")
    void billAddAndModify_blocksBalanceMintingAndStructuralCorruption() {
        // 1. 10.00 支出 + 1000.00 优惠（超额优惠反向印钞漏洞）必须被拦截，账户余额保持 1000.00 不变
        FortuneBillAddCommand mintingExpense = buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "10.00");
        FortuneBillExtraAddCommand hugeDiscount = new FortuneBillExtraAddCommand();
        hugeDiscount.setExtraType(2);
        hugeDiscount.setAccountSide(1);
        hugeDiscount.setAmount(new BigDecimal("1000.00"));
        hugeDiscount.setCategoryId(expenseCategory.getCategoryId());
        mintingExpense.setExtras(List.of(hugeDiscount));

        assertThatThrownBy(() -> fortuneBillService.add(mintingExpense))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("1000.00");

        // 2. 收入流水携带 extras 必须被拦截，避免附加费用与余额永久失步
        FortuneBillAddCommand incomeWithExtra = new FortuneBillAddCommand();
        incomeWithExtra.setBookId(bookId);
        incomeWithExtra.setTitle("异常收入附加费");
        incomeWithExtra.setTradeTime(LocalDateTime.now());
        incomeWithExtra.setAccountId(cnyAccountId);
        incomeWithExtra.setBillType(BillTypeEnum.INCOME.getValue());
        incomeWithExtra.setConfirm(Boolean.TRUE);
        incomeWithExtra.setInclude(Boolean.TRUE);
        incomeWithExtra.setCategoryAmountPair(List.of(new CategoryAmountDTO(incomeCategory.getCategoryId(), new BigDecimal("100.00"))));
        FortuneBillExtraAddCommand feeExtra = new FortuneBillExtraAddCommand();
        feeExtra.setExtraType(1);
        feeExtra.setAccountSide(1);
        feeExtra.setAmount(new BigDecimal("5.00"));
        feeExtra.setCategoryId(incomeCategory.getCategoryId());
        incomeWithExtra.setExtras(List.of(feeExtra));

        assertThatThrownBy(() -> fortuneBillService.add(incomeWithExtra))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // 3. 支出流水绑定收入分类必须被拦截，防止污染收支分类饼图
        FortuneBillAddCommand mismatchedCategoryBill = buildExpense(bookId, cnyAccountId, incomeCategory.getCategoryId(), "50.00");
        assertThatThrownBy(() -> fortuneBillService.add(mismatchedCategoryBill))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // 4. 非转账流水设置 toAccountId 或转账流水缺少 toAccountId/amount 必须被拦截
        FortuneBillAddCommand expenseWithToAccount = buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "50.00");
        expenseWithToAccount.setToAccountId(cnySecondAccountId);
        assertThatThrownBy(() -> fortuneBillService.add(expenseWithToAccount))
                .isInstanceOf(ApiException.class);

        FortuneBillAddCommand brokenTransfer = new FortuneBillAddCommand();
        brokenTransfer.setBookId(bookId);
        brokenTransfer.setTitle("残缺转账");
        brokenTransfer.setTradeTime(LocalDateTime.now());
        brokenTransfer.setBillType(BillTypeEnum.TRANSFER.getValue());
        brokenTransfer.setAccountId(cnyAccountId);
        brokenTransfer.setConfirm(Boolean.TRUE);
        brokenTransfer.setInclude(Boolean.TRUE);
        assertThatThrownBy(() -> fortuneBillService.add(brokenTransfer))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.BILL_TRANSFER_PARAMETER_ERROR);

        // 5. 合法负数退款支出（-40.00）正常入账回款（1000.00 -> 1040.00），确保退款设计约定完整保留
        FortuneBillAddCommand validRefund = buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "-40.00");
        Long refundBillId = fortuneBillService.add(validRefund);
        assertThat(refundBillId).isNotNull();
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("1040.00");

        // 6. 正常支出 100.00 入账（1040.00 -> 940.00），随后通过 modify 注入 500.00 超额优惠必须完整回滚，余额保持 940.00
        FortuneBillAddCommand normalExpense = buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "100.00");
        Long normalBillId = fortuneBillService.add(normalExpense);
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("940.00");

        FortuneBillModifyCommand badModify = new FortuneBillModifyCommand();
        badModify.setBillId(normalBillId);
        badModify.setBookId(bookId);
        badModify.setTitle("篡改超额优惠");
        badModify.setTradeTime(LocalDateTime.now());
        badModify.setAccountId(cnyAccountId);
        badModify.setBillType(BillTypeEnum.EXPENSE.getValue());
        badModify.setConfirm(Boolean.TRUE);
        badModify.setInclude(Boolean.TRUE);
        badModify.setCategoryAmountPair(List.of(new CategoryAmountDTO(expenseCategory.getCategoryId(), new BigDecimal("100.00"))));
        badModify.setExtras(List.of(hugeDiscount));

        assertThatThrownBy(() -> fortuneBillService.modify(badModify))
                .isInstanceOf(ApiException.class);
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("940.00");
    }

    @Test
    @DisplayName("[P1-1] 分组/账本/账户严格拦截非法币种编码，防止毒化看板统计与每日资产快照任务")
    void currencyValidation_rejectsUnsupportedCurrenciesAcrossGroupBookAndAccount() {
        FortuneGroupAddCommand badGroup = new FortuneGroupAddCommand();
        badGroup.setGroupName("非法币种组");
        badGroup.setDefaultCurrency("FAKE_COIN");
        badGroup.setEnable(Boolean.TRUE);
        assertThatThrownBy(() -> fortuneGroupService.add(badGroup, 1L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CURRENCY_NOT_SUPPORTED);

        FortuneBookAddCommand badBook = new FortuneBookAddCommand();
        badBook.setGroupId(groupId);
        badBook.setBookName("非法币种账本");
        badBook.setDefaultCurrency("INVALID");
        assertThatThrownBy(() -> fortuneBookService.add(badBook))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CURRENCY_NOT_SUPPORTED);

        FortuneAccountAddCommand badAccount = new FortuneAccountAddCommand();
        badAccount.setGroupId(groupId);
        badAccount.setAccountName("空币种账户");
        badAccount.setAccountType(AccountTypeEnum.CURRENT.getValue());
        badAccount.setCurrencyCode("   ");
        assertThatThrownBy(() -> fortuneAccountService.add(badAccount))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CURRENCY_NOT_SUPPORTED);
    }

    @Test
    @DisplayName("[P1-2] 分类修改严禁篡改子分类、含子节点的父分类及已被账单引用分类的收支类型")
    void categoryModify_blocksCategoryTypeFlipOnHierarchyOrReferencedCategory() {
        FortuneCategoryModel parentExp = createCategory(bookId, "居家生活", CategoryTypeEnum.EXPENSE.getValue(), -1L);
        FortuneCategoryModel childExp = createCategory(bookId, "水电燃气", CategoryTypeEnum.EXPENSE.getValue(), parentExp.getCategoryId());

        // 1. 子分类翻转类型被拦截
        FortuneCategoryModifyCommand flipChild = new FortuneCategoryModifyCommand();
        flipChild.setCategoryId(childExp.getCategoryId());
        flipChild.setBookId(bookId);
        flipChild.setParentId(parentExp.getCategoryId());
        flipChild.setCategoryName("水电燃气");
        flipChild.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        assertThatThrownBy(() -> fortuneCategoryService.modify(flipChild))
                .isInstanceOf(ApiException.class);

        // 2. 存在子分类的父分类翻转类型被拦截
        FortuneCategoryModifyCommand flipParent = new FortuneCategoryModifyCommand();
        flipParent.setCategoryId(parentExp.getCategoryId());
        flipParent.setBookId(bookId);
        flipParent.setParentId(-1L);
        flipParent.setCategoryName("居家生活");
        flipParent.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        assertThatThrownBy(() -> fortuneCategoryService.modify(flipParent))
                .isInstanceOf(ApiException.class);

        // 3. 已被账单引用的独立根分类翻转类型被拦截
        fortuneBillService.add(buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "25.00"));
        FortuneCategoryModifyCommand flipUsed = new FortuneCategoryModifyCommand();
        flipUsed.setCategoryId(expenseCategory.getCategoryId());
        flipUsed.setBookId(bookId);
        flipUsed.setParentId(-1L);
        flipUsed.setCategoryName(expenseCategory.getCategoryName());
        flipUsed.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        assertThatThrownBy(() -> fortuneCategoryService.modify(flipUsed))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.CATEGORY_ALREADY_USED);
    }

    @Test
    @DisplayName("[P1-3] 交易对象与标签启用列表完整覆盖垫付/报销/借入/借出/收回/归还/盈利/亏损收支方向过滤")
    void payeeAndTagEnableList_supportsAllOrderLoanAndProfitBillTypes() {
        FortunePayeeAddCommand expPayeeCmd = new FortunePayeeAddCommand();
        expPayeeCmd.setBookId(bookId);
        expPayeeCmd.setPayeeName("出差酒店商户");
        expPayeeCmd.setCanExpense(Boolean.TRUE);
        expPayeeCmd.setCanIncome(Boolean.FALSE);
        expPayeeCmd.setEnable(Boolean.TRUE);
        fortunePayeeService.add(expPayeeCmd);

        FortunePayeeAddCommand incPayeeCmd = new FortunePayeeAddCommand();
        incPayeeCmd.setBookId(bookId);
        incPayeeCmd.setPayeeName("公司财务报销户");
        incPayeeCmd.setCanExpense(Boolean.FALSE);
        incPayeeCmd.setCanIncome(Boolean.TRUE);
        incPayeeCmd.setEnable(Boolean.TRUE);
        fortunePayeeService.add(incPayeeCmd);

        FortuneTagAddCommand expTagCmd = new FortuneTagAddCommand();
        expTagCmd.setBookId(bookId);
        expTagCmd.setParentId(-1L);
        expTagCmd.setTagName("差旅垫付标签");
        expTagCmd.setCanExpense(Boolean.TRUE);
        expTagCmd.setCanIncome(Boolean.FALSE);
        expTagCmd.setCanTransfer(Boolean.FALSE);
        expTagCmd.setEnable(Boolean.TRUE);
        FortuneTagModel expTag = fortuneTagService.add(expTagCmd);

        FortuneTagAddCommand incTagCmd = new FortuneTagAddCommand();
        incTagCmd.setBookId(bookId);
        incTagCmd.setParentId(-1L);
        incTagCmd.setTagName("报销回款标签");
        incTagCmd.setCanExpense(Boolean.FALSE);
        incTagCmd.setCanIncome(Boolean.TRUE);
        incTagCmd.setCanTransfer(Boolean.FALSE);
        incTagCmd.setEnable(Boolean.TRUE);
        FortuneTagModel incTag = fortuneTagService.add(incTagCmd);

        for (BillTypeEnum expDirection : List.of(
                BillTypeEnum.ADVANCE, BillTypeEnum.LOAN_OUT, BillTypeEnum.LOAN_REPAY, BillTypeEnum.LOSS)) {
            List<String> payeeNames = fortunePayeeService.getEnableList(bookId, expDirection.getValue())
                    .stream().map(FortunePayeeEntity::getPayeeName).toList();
            assertThat(payeeNames).contains("出差酒店商户").doesNotContain("公司财务报销户");

            List<Long> tagIds = fortuneTagService.getEnableList(bookId, expDirection.getValue())
                    .stream().map(FortuneTagEntity::getTagId).toList();
            assertThat(tagIds).contains(expTag.getTagId()).doesNotContain(incTag.getTagId());
        }

        for (BillTypeEnum incDirection : List.of(
                BillTypeEnum.REIMBURSE, BillTypeEnum.LOAN_RECOVER, BillTypeEnum.LOAN_IN, BillTypeEnum.PROFIT)) {
            List<String> payeeNames = fortunePayeeService.getEnableList(bookId, incDirection.getValue())
                    .stream().map(FortunePayeeEntity::getPayeeName).toList();
            assertThat(payeeNames).contains("公司财务报销户").doesNotContain("出差酒店商户");

            List<Long> tagIds = fortuneTagService.getEnableList(bookId, incDirection.getValue())
                    .stream().map(FortuneTagEntity::getTagId).toList();
            assertThat(tagIds).contains(incTag.getTagId()).doesNotContain(expTag.getTagId());
        }

        assertThat(fortunePayeeService.getEnableList(bookId, 999)).isEmpty();
        assertThat(fortuneTagService.getEnableList(bookId, 999)).isEmpty();
    }

    @Test
    @DisplayName("[P1-4] 周期记账规则拦截非法 billRequest，且在 startDate 之前触发不会累加次数或写入虚假 FAILURE 日志")
    void recurringBill_validatesBillRequestAndSkipsPreStartDateCleanly() {
        // 1. 周期规则中携带超额优惠印钞账单必须创建即被拒绝
        FortuneRecurringBillRuleAddCommand poisonedRule = new FortuneRecurringBillRuleAddCommand();
        poisonedRule.setBookId(bookId);
        poisonedRule.setRuleName("毒化印钞周期规则");
        poisonedRule.setCronExpression("0 0 9 * * ?");
        poisonedRule.setEnable(Boolean.TRUE);
        poisonedRule.setStartDate(LocalDate.now().plusDays(5));
        FortuneBillAddCommand badBillReq = buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "10.00");
        FortuneBillExtraAddCommand hugeDiscount = new FortuneBillExtraAddCommand();
        hugeDiscount.setExtraType(2);
        hugeDiscount.setAccountSide(1);
        hugeDiscount.setAmount(new BigDecimal("100.00"));
        hugeDiscount.setCategoryId(expenseCategory.getCategoryId());
        badBillReq.setExtras(List.of(hugeDiscount));
        poisonedRule.setBillRequest(badBillReq);

        assertThatThrownBy(() -> fortuneRecurringBillService.addNewRule(poisonedRule))
                .isInstanceOf(ApiException.class);

        // 2. 创建未来 startDate 的合法周期规则，在 startDate 之前触发执行器不应抛异常、不占次数、不产生 FAILURE 日志
        FortuneRecurringBillRuleAddCommand futureRule = new FortuneRecurringBillRuleAddCommand();
        futureRule.setBookId(bookId);
        futureRule.setRuleName("下月房租扣款");
        futureRule.setCronExpression("0 0 9 * * ?");
        futureRule.setEnable(Boolean.TRUE);
        futureRule.setStartDate(LocalDate.now().plusDays(10));
        futureRule.setMaxExecutions(12L);
        futureRule.setBillRequest(buildExpense(bookId, cnyAccountId, expenseCategory.getCategoryId(), "80.00"));
        fortuneRecurringBillService.addNewRule(futureRule);

        FortuneRecurringBillRuleQuery query = new FortuneRecurringBillRuleQuery();
        query.setBookId(bookId);
        FortuneRecurringBillRuleEntity savedRule = fortuneRecurringBillRuleRepo.page(
                query.toPage(), query.addQueryCondition()).getRecords().get(0);

        Long preStartBillId = fortuneRecurringBillExecutor.executeRecurringBill(
                savedRule.getRuleId(), LocalDateTime.now());
        assertThat(preStartBillId).isNull();
        assertThat(fortuneRecurringBillRuleRepo.getById(savedRule.getRuleId()).getExecutedCount()).isEqualTo(0L);
        assertThat(fortuneRecurringBillLogRepo.getByRuleId(savedRule.getRuleId())).isEmpty();
    }

    @Test
    @DisplayName("[P1-5] 账单查询非法日期返回 4xx 参数错误而非 500，且按分组清理账本回滚已确认流水余额")
    void billQueryMalformedDateAndRemoveBooksByGroupIdBalanceRollback() {
        FortuneBillQuery badDateQuery = new FortuneBillQuery();
        badDateQuery.setBookId(bookId);
        badDateQuery.setTradeTimeEndTime("2026-99-99");
        assertThatThrownBy(badDateQuery::addQueryCondition)
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);

        // 在分组下新增账本并记一笔 200.00 已确认支出（余额 500.00 -> 300.00），单独调用 removeByGroupId 后账户余额应回滚至 500.00
        FortuneBookAddCommand extraBookCmd = new FortuneBookAddCommand();
        extraBookCmd.setGroupId(groupId);
        extraBookCmd.setBookName("待清理测试子账本");
        extraBookCmd.setDefaultCurrency("CNY");
        FortuneBookModel extraBook = fortuneBookService.add(extraBookCmd);
        FortuneCategoryModel extraCat = createCategory(extraBook.getBookId(), "办公耗材", CategoryTypeEnum.EXPENSE.getValue(), -1L);

        fortuneBillService.add(buildExpense(extraBook.getBookId(), cnySecondAccountId, extraCat.getCategoryId(), "200.00"));
        assertThat(fortuneAccountRepo.getById(cnySecondAccountId).getBalance()).isEqualByComparingTo("300.00");

        fortuneBookService.removeByGroupId(groupId);
        assertThat(fortuneAccountRepo.getById(cnySecondAccountId).getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("[Security & Flyway P1] RBAC 注解、DataPermission 非管理员防枚举及 Flyway 累积结构特征检测")
    void securityAnnotationsDataScopeAndFlywayCumulativeBaseline() throws Exception {
        // 1. SysUserRest.downloadExcelTemplate 必须带 system:user:import 鉴权；FortuneIncludeRest.getBillStatistics 必须带 @Valid
        Method templateMethod = SysUserRest.class.getMethod("downloadExcelTemplate", HttpServletResponse.class);
        PreAuthorize preAuth = templateMethod.getAnnotation(PreAuthorize.class);
        assertThat(preAuth).isNotNull();
        assertThat(preAuth.value()).contains("system:user:import");

        Method statMethod = FortuneIncludeRest.class.getMethod("getBillStatistics", FortuneBillQuery.class);
        assertThat(statMethod.getParameters()[0].isAnnotationPresent(Valid.class)).isTrue();

        // 2. DataPermissionService：非管理员探测不存在的 userId 必须返回 false，超级管理员返回 true
        authenticateAs(1L, "admin", true);
        assertThat(dataPermissionService.checkUserId(99999999L)).isTrue();

        authenticateAs(2L, "normal_user", false);
        assertThat(dataPermissionService.checkUserId(99999999L)).isFalse();

        // 3. Flyway 累积结构特征：若存量库跳跃创建了 V1.8.0/V1.8.1 表列但漏掉了 V1.7.2 fortune_account.icon，baseline 必须降级停在 1.7.0 而非误判 1.8.1
        Path partialDb = Files.createTempFile("flyway-partial-", ".db");
        try {
            SingleConnectionDataSource ds = new SingleConnectionDataSource("jdbc:sqlite:" + partialDb.toAbsolutePath(), true);
            try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE sys_user (user_id INTEGER PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_member (member_id INTEGER PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_member_relation (member_relation_id INTEGER PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_balance_snapshot (snapshot_id INTEGER PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_account (account_id INTEGER PRIMARY KEY, account_name TEXT)"); // 故意缺少 icon 列
                stmt.execute("CREATE TABLE fortune_finance_order (order_id INTEGER PRIMARY KEY, reconciliation_status INTEGER)");
                stmt.execute("CREATE TABLE fortune_finance_order_request (request_id TEXT PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_finance_order_audit (audit_id INTEGER PRIMARY KEY)");
                stmt.execute("CREATE TABLE fortune_bill (bill_id INTEGER PRIMARY KEY, order_ledger_version INTEGER, book_converted_amount NUMERIC)");
                stmt.execute("CREATE TABLE fortune_file (file_id INTEGER PRIMARY KEY, goods_keeper_id INTEGER)");
            }
            Method detectMethod = FlywayConfiguration.class.getDeclaredMethod(
                    "detectBaselineVersion", javax.sql.DataSource.class, String.class);
            detectMethod.setAccessible(true);
            String detectedBaseline = (String) detectMethod.invoke(flywayConfiguration, ds, "sqlite");
            assertThat(detectedBaseline).isEqualTo("1.7.0");
            ds.destroy();
        } finally {
            Files.deleteIfExists(partialDb);
        }
    }

    private void authenticateAs(Long userId, String username, boolean isAdmin) {
        SystemLoginUser user = new SystemLoginUser();
        user.setUserId(userId);
        user.setUsername(username);
        user.setIsAdmin(isAdmin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, new ArrayList<>()));
    }

    private Long createAccount(Long targetGroupId, String name, String currency, BigDecimal balance) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(targetGroupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode(currency);
        cmd.setBalance(balance);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        fortuneAccountService.add(cmd);
        return fortuneAccountRepo.getEnableAccountList(targetGroupId).stream()
                .filter(a -> name.equals(a.getAccountName()))
                .findFirst()
                .orElseThrow()
                .getAccountId();
    }

    private FortuneCategoryModel createCategory(Long targetBookId, String name, Integer type, Long parentId) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(targetBookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type);
        cmd.setParentId(parentId);
        cmd.setEnable(Boolean.TRUE);
        return fortuneCategoryService.add(cmd);
    }

    private FortuneBillAddCommand buildExpense(Long targetBookId, Long accountId, Long categoryId, String amount) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(targetBookId);
        cmd.setTitle("测试支出流水");
        cmd.setTradeTime(LocalDateTime.now());
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        return cmd;
    }
}
