package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.poi.excel.ExcelReader;
import cn.hutool.poi.excel.ExcelUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.common.annotation.ExcelColumn;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.ip.IpUtil;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.dao.fortune.FortuneRecurringBillRuleMapper;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.factory.system.model.ConfigModel;
import com.fortuneboot.infrastructure.exception.GlobalExceptionFilter;
import com.fortuneboot.infrastructure.exception.GlobalExceptionInterceptor;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.login.command.LoginCommand;
import jakarta.servlet.annotation.WebFilter;
import jakarta.validation.Validator;
import lombok.Data;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-12 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound12AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

    @Autowired
    private FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneCategoryRepo fortuneCategoryRepo;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;

    @Autowired
    private FortuneBillService fortuneBillService;

    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;

    @Autowired
    private FortuneRecurringBillRuleMapper fortuneRecurringBillRuleMapper;

    @Autowired
    private SysConfigRepo sysConfigRepo;

    @Autowired
    private GlobalExceptionInterceptor globalExceptionInterceptor;

    @Autowired
    private LoginService loginService;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private Validator validator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Data
    public static class FormulaExportProbeRow {
        @ExcelColumn(name = "备注")
        private String remark;
    }

    @Test
    @DisplayName("P1-1：FortuneBillService.modifyNonOrderBill 在获取分组锁与账单锁后重验 isOrderBill，拦截并发认领为单据流水的账单修改")
    void p1_1_modifyNonOrderBillRejectsConcurrentlyLinkedOrderBillAfterLock() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R12-P1-1分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneUserGroupRelationEntity rel = new FortuneUserGroupRelationEntity();
        rel.setGroupId(group.getGroupId());
        rel.setUserId(1L);
        rel.setRoleType(RoleTypeEnum.OWNER.getValue());
        rel.setDefaultGroup(Boolean.FALSE);
        fortuneUserGroupRelationRepo.save(rel);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R12-P1-1账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity account = new FortuneAccountEntity();
        account.setGroupId(group.getGroupId());
        account.setAccountName("R12-P1-1账户");
        account.setAccountType(AccountTypeEnum.ASSET.getValue());
        account.setCurrencyCode("CNY");
        account.setBalance(new BigDecimal("1000.00"));
        account.setEnable(Boolean.TRUE);
        account.setInclude(Boolean.TRUE);
        account.setRecycleBin(Boolean.FALSE);
        account.setCanExpense(Boolean.TRUE);
        account.setCanIncome(Boolean.TRUE);
        account.setCanTransferOut(Boolean.TRUE);
        account.setCanTransferIn(Boolean.TRUE);
        fortuneAccountRepo.save(account);

        FortuneCategoryEntity category = new FortuneCategoryEntity();
        category.setBookId(book.getBookId());
        category.setCategoryName("R12-支出分类");
        category.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        category.setParentId(-1L);
        category.setEnable(Boolean.TRUE);
        category.setRecycleBin(Boolean.FALSE);
        fortuneCategoryRepo.save(category);

        FortuneBillAddCommand addCmd = new FortuneBillAddCommand();
        addCmd.setBookId(book.getBookId());
        addCmd.setAccountId(account.getAccountId());
        addCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        addCmd.setTitle("R12原始普通流水");
        addCmd.setTradeTime(LocalDateTime.of(2026, 12, 21, 10, 0, 0));
        addCmd.setConfirm(Boolean.TRUE);
        addCmd.setInclude(Boolean.TRUE);
        CategoryAmountDTO pair = new CategoryAmountDTO();
        pair.setCategoryId(category.getCategoryId());
        pair.setAmount(new BigDecimal("100.00"));
        addCmd.setCategoryAmountPair(List.of(pair));
        fortuneBillService.add(addCmd);

        FortuneBillEntity savedBill = fortuneBillRepo.list().stream()
                .filter(b -> "R12原始普通流水".equals(b.getTitle()))
                .findFirst()
                .orElseThrow();

        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(book.getBookId());
        order.setTitle("R12关联单据");
        order.setType(2);
        order.setStatus(2);
        order.setOutAmount(BigDecimal.ZERO);
        order.setInAmount(BigDecimal.ZERO);
        order.setSubmitTime(LocalDateTime.now());
        fortuneFinanceOrderRepo.save(order);

        AtomicBoolean simulatedConcurrentClaim = new AtomicBoolean(false);
        FortuneBillRepo proxyBillRepo = (FortuneBillRepo) Proxy.newProxyInstance(
                FortuneBillRepo.class.getClassLoader(),
                new Class<?>[]{FortuneBillRepo.class},
                (proxy, method, args) -> {
                    try {
                        if ("lockBill".equals(method.getName()) && simulatedConcurrentClaim.compareAndSet(false, true)) {
                            // 模拟在 modify() 预检之后、进入事务抢锁之际，该账单已被单据对账/回填认领绑定至单据
                            fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                                    .eq(FortuneBillEntity::getBillId, savedBill.getBillId())
                                    .set(FortuneBillEntity::getOrderId, order.getOrderId()));
                        }
                        return method.invoke(fortuneBillRepo, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getTargetException();
                    }
                });

        Object targetBillService = org.springframework.test.util.AopTestUtils.getTargetObject(fortuneBillService);
        ReflectionTestUtils.setField(targetBillService, "fortuneBillRepo", proxyBillRepo);
        try {
            FortuneBillModifyCommand modifyCmd = new FortuneBillModifyCommand();
            modifyCmd.setBillId(savedBill.getBillId());
            modifyCmd.setBookId(book.getBookId());
            modifyCmd.setAccountId(account.getAccountId());
            modifyCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
            modifyCmd.setTitle("企图绕过单据不可变约束");
            modifyCmd.setTradeTime(LocalDateTime.of(2026, 12, 21, 11, 0, 0));
            modifyCmd.setConfirm(Boolean.TRUE);
            modifyCmd.setInclude(Boolean.TRUE);
            CategoryAmountDTO newPair = new CategoryAmountDTO();
            newPair.setCategoryId(category.getCategoryId());
            newPair.setAmount(new BigDecimal("500.00"));
            modifyCmd.setCategoryAmountPair(List.of(newPair));

            assertThatThrownBy(() -> fortuneBillService.modify(modifyCmd))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE));

            // 验证账户余额（900.00）与账单金额（100.00）绝未被篡改
            assertThat(fortuneAccountRepo.getById(account.getAccountId()).getBalance())
                    .isEqualByComparingTo("900.00");
            assertThat(fortuneBillRepo.getById(savedBill.getBillId()).getAmount())
                    .isEqualByComparingTo("100.00");
        } finally {
            ReflectionTestUtils.setField(targetBillService, "fortuneBillRepo", fortuneBillRepo);
        }
    }

    @Test
    @DisplayName("P1-2：CustomExcelUtil.sanitizeFormulaCell 拦截前导空白与换行包裹的 Excel 公式注入载荷")
    void p1_2_customExcelUtilNeutralizesLeadingWhitespaceAndNewlineFormulas() {
        assertThat(CustomExcelUtil.sanitizeFormulaCell("=HYPERLINK(\"http://evil\")"))
                .startsWith("'=");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("   =CMD|' /C calc'!A0"))
                .isEqualTo("'   =CMD|' /C calc'!A0");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("\n+1+1"))
                .isEqualTo("'\n+1+1");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("  @SUM(A1:A2)"))
                .isEqualTo("'  @SUM(A1:A2)");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("  -cmd"))
                .isEqualTo("'  -cmd");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("-128.50"))
                .isEqualTo("-128.50");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("普通餐饮备注"))
                .isEqualTo("普通餐饮备注");

        FormulaExportProbeRow row = new FormulaExportProbeRow();
        row.setRemark(" =HYPERLINK(\"http://attacker.invalid\")");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CustomExcelUtil.writeToOutputStream(List.of(row), FormulaExportProbeRow.class, out);

        try (ExcelReader reader = ExcelUtil.getReader(new ByteArrayInputStream(out.toByteArray()))) {
            List<Map<String, Object>> rows = reader.readAll();
            assertThat(rows).hasSize(1);
            assertThat(String.valueOf(rows.getFirst().get("备注"))).startsWith("' =HYPERLINK");
        }
    }

    @Test
    @DisplayName("P1-3：AbstractLambdaPageQuery 限制 MAX_PAGE_NUM=10000 并在 toPage() 中强制钳制超大页码")
    void p1_3_abstractLambdaPageQueryCapsAndClampsPageNum() {
        assertThat(AbstractLambdaPageQuery.MAX_PAGE_NUM).isEqualTo(10000);

        FortuneBillQuery query = new FortuneBillQuery();
        query.setBookId(1L);
        query.setPageNum(Integer.MAX_VALUE);
        query.setPageSize(500);

        assertThat(validator.validate(query)).isNotEmpty();

        Page<FortuneBillEntity> page = query.toPage();
        assertThat(page.getCurrent()).isEqualTo(10000L);
        assertThat(page.getSize()).isEqualTo(500L);
    }

    @Test
    @DisplayName("P1-4：IpUtil 安全处理 null/空白并拦截非 IP 字面量域名而不触发 DNS 解析")
    void p1_4_ipUtilHandlesNullAndSkipsDnsResolutionOnHostnames() {
        assertThat(IpUtil.isInnerIp(null)).isFalse();
        assertThat(IpUtil.isLocalHost(null)).isFalse();
        assertThat(IpUtil.isInnerIp("   ")).isFalse();
        assertThat(IpUtil.isInnerIp("attacker.nonexistent.invalid")).isFalse();
        assertThat(IpUtil.isInnerIp("192.168.1.1.attacker.invalid")).isFalse();
        assertThat(IpUtil.isInnerIp("evil-localhost")).isFalse();
        assertThat(IpUtil.isInnerIp("localhost")).isTrue();
        assertThat(IpUtil.isInnerIp("[::1]")).isTrue();
        assertThat(IpUtil.isInnerIp("172.16.5.9")).isTrue();
    }

    @Test
    @DisplayName("P2 合集：GlobalExceptionFilter/Interceptor 映射、ConfigModel 损坏配置 Fail-Closed、不存在账号防枚举锁定及周期规则 NULL 计数自增")
    void p2_hardeningSuite() {
        // 1. GlobalExceptionFilter 不再携带 @WebFilter 避免外部容器双重注册
        assertThat(GlobalExceptionFilter.class.isAnnotationPresent(WebFilter.class)).isFalse();

        // 2. GlobalExceptionInterceptor 将 NoResourceFoundException / IllegalArgumentException 映射为 103 客户端错误而非 500
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/nonexistent/static.js");
        ResponseDTO<?> notFoundResp = globalExceptionInterceptor.handleNoResourceFoundException(
                new NoResourceFoundException(HttpMethod.GET, "/nonexistent/static.js", "nonexistent/static.js"), req);
        assertThat(notFoundResp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());

        ResponseDTO<?> illegalArgResp = globalExceptionInterceptor.handleIllegalArgumentException(
                new IllegalArgumentException("internal detail"), req);
        assertThat(illegalArgResp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());
        assertThat(illegalArgResp.getMsg()).doesNotContain("internal detail");

        // 3. ConfigModel 读取脏 JSON 时保持空集合兼容只读展示，但修改时 Fail-Closed 拒绝写入
        SysConfigEntity corruptEntity = new SysConfigEntity();
        corruptEntity.setConfigId(9999);
        corruptEntity.setConfigKey("test.corrupt.options");
        corruptEntity.setConfigOptions("{\"broken\":true}");
        corruptEntity.setConfigValue("any");
        ConfigModel corruptModel = new ConfigModel(corruptEntity, sysConfigRepo);
        assertThat(corruptModel.getConfigOptionSet()).isEmpty();
        assertThatThrownBy(corruptModel::checkCanBeModify)
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.Business.CONFIG_VALUE_IS_NOT_IN_OPTIONS));

        // 4. 不存在的用户名登录同样返回 LOGIN_WRONG_USER_PASSWORD 并累计失败锁定（消除用户名枚举差异）
        String ghostUser = "ghost_r12_" + System.nanoTime();
        String encryptedPwd = Base64.encode(
                SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                        .encrypt("WrongPwd#123".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
        try {
            for (int i = 0; i < LoginService.MAX_LOGIN_FAILURES; i++) {
                String capKey = "r12-cap-" + i + "-" + System.nanoTime();
                cacheService.captchaCache.set(capKey, "88");
                LoginCommand cmd = new LoginCommand();
                cmd.setUsername(ghostUser);
                cmd.setPassword(encryptedPwd);
                cmd.setCaptchaCodeKey(capKey);
                cmd.setCaptchaCode("88");
                assertThatThrownBy(() -> loginService.login(cmd))
                        .isInstanceOf(ApiException.class)
                        .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                                .isEqualTo(ErrorCode.Business.LOGIN_WRONG_USER_PASSWORD));
            }
            String capKeyLocked = "r12-cap-locked-" + System.nanoTime();
            cacheService.captchaCache.set(capKeyLocked, "88");
            LoginCommand lockedCmd = new LoginCommand();
            lockedCmd.setUsername(ghostUser);
            lockedCmd.setPassword(encryptedPwd);
            lockedCmd.setCaptchaCodeKey(capKeyLocked);
            lockedCmd.setCaptchaCode("88");
            assertThatThrownBy(() -> loginService.login(lockedCmd))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        assertThat(((ApiException) ex).getErrorCode()).isEqualTo(ErrorCode.Business.LOGIN_ERROR);
                        assertThat(ex.getMessage()).contains("临时锁定");
                    });
        } finally {
            loginService.clearLoginFailures(ghostUser);
        }

        // 5. FortuneRecurringBillRuleMapper.tryAcquireExecutionSlot 对历史 NULL executed_count 使用 COALESCE 正常推进为 1
        FortuneRecurringBillRuleEntity rule = new FortuneRecurringBillRuleEntity();
        rule.setBookId(1L);
        rule.setRuleName("R12-NULL计数测试");
        rule.setCronExpression("0 0 8 * * ?");
        rule.setEnable(Boolean.TRUE);
        rule.setBillRequest("{}");
        rule.setStartDate(java.time.LocalDate.of(2026, 1, 1));
        rule.setMaxExecutions(3L);
        rule.setExecutedCount(0L);
        rule.setRecoveryStrategy(1);
        fortuneRecurringBillRuleRepo.save(rule);
        jdbcTemplate.update("UPDATE fortune_recurring_bill_rule SET executed_count = NULL WHERE rule_id = ?", rule.getRuleId());

        int acquired = fortuneRecurringBillRuleMapper.tryAcquireExecutionSlot(
                rule.getRuleId(), LocalDateTime.of(2026, 12, 21, 8, 0, 0));
        assertThat(acquired).isEqualTo(1);
        assertThat(fortuneRecurringBillRuleRepo.getById(rule.getRuleId()).getExecutedCount()).isEqualTo(1L);
    }
}
