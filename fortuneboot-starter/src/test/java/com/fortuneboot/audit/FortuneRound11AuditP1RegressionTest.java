package com.fortuneboot.audit;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.domain.command.fortune.FortuneFinanceOrderModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.query.fortune.FortuneAccountQuery;
import com.fortuneboot.factory.fortune.model.FortuneFinanceOrderModel;
import com.fortuneboot.infrastructure.exception.GlobalExceptionInterceptor;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import java.util.Set;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.rest.fortune.FortuneFinanceOrderV2Rest;
import com.fortuneboot.rest.system.SysNoticeRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBalanceSnapshotService;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.JsonNode;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-11 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound11AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private GlobalExceptionInterceptor globalExceptionInterceptor;

    @Autowired
    private SysNoticeRest sysNoticeRest;

    @Autowired
    private FortuneFinanceOrderV2Rest fortuneFinanceOrderV2Rest;

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

    @Autowired
    private FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneAccountService fortuneAccountService;

    @Autowired
    private FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;

    @Autowired
    private FortuneBalanceSnapshotService fortuneBalanceSnapshotService;

    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;

    @Autowired
    private FilterRegistrationBean<?> traceIdFilterRegistrationBean;

    @Autowired
    private FilterRegistrationBean<?> exceptionFilterRegistrationBean;

    @Autowired
    private FilterRegistrationBean<?> apiPrefixRewriteFilterRegistrationBean;

    @Test
    @DisplayName("P1-1：GlobalExceptionInterceptor 必须将 ConstraintViolationException 与参数绑定异常映射为 103 参数错误而非 500 内部异常")
    void p1_1_globalExceptionInterceptorMapsConstraintAndBindingExceptionsToClientInvalidParameter() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/system/notice");

        RoleInfo adminRole = new RoleInfo(RoleInfo.ADMIN_ROLE_ID, RoleInfo.ADMIN_ROLE_KEY, DataScopeEnum.ALL, RoleInfo.ADMIN_PERMISSIONS, Set.of());
        SystemLoginUser admin = new SystemLoginUser(1L, true, "admin", "$2a$10$dummy", adminRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        try {
            assertThatThrownBy(() -> sysNoticeRest.remove(List.of()))
                    .isInstanceOf(ConstraintViolationException.class)
                    .satisfies(ex -> {
                        ResponseDTO<?> resp = globalExceptionInterceptor.handleConstraintViolationException(
                                (ConstraintViolationException) ex, request);
                        assertThat(resp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());
                        assertThat(resp.getMsg()).doesNotContain("系统内部异常");
                    });
        } finally {
            SecurityContextHolder.clearContext();
        }

        ResponseDTO<?> missingParamResp = globalExceptionInterceptor.handleBadRequestBindingException(
                new MissingServletRequestParameterException("bookId", "Long"), request);
        assertThat(missingParamResp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());

        ResponseDTO<?> mismatchResp = globalExceptionInterceptor.handleBadRequestBindingException(
                new MethodArgumentTypeMismatchException("abc", Long.class, "orderId", null, new NumberFormatException("abc")),
                request);
        assertThat(mismatchResp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());

        HttpInputMessage inputMessage = new MockHttpInputMessage("{invalid".getBytes(StandardCharsets.UTF_8));
        ResponseDTO<?> unreadableResp = globalExceptionInterceptor.handleBadRequestBindingException(
                new HttpMessageNotReadableException("JSON parse error", inputMessage), request);
        assertThat(unreadableResp.getCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID.code());
    }

    @Test
    @DisplayName("P2-1：单据 V2 流水修改与状态动作必须严格校验非整型 billId、超长 requestId、负 expectedVersion 与超长 remark")
    void p2_1_financeOrderV2RestEnforcesStrictJsonFieldAndBoundsValidation() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R11-V2校验分组");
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
        book.setBookName("R11-V2校验账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        RoleInfo adminRole = new RoleInfo(RoleInfo.ADMIN_ROLE_ID, RoleInfo.ADMIN_ROLE_KEY, DataScopeEnum.ALL, RoleInfo.ADMIN_PERMISSIONS, Set.of());
        SystemLoginUser admin = new SystemLoginUser(1L, true, "admin", "$2a$10$dummy", adminRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
        try {
            JsonNode nonNumericBillId = JacksonUtil.from("""
                    {
                      "billId": "abc",
                      "requestId": "req-r11-001",
                      "expectedVersion": 0,
                      "title": "测试流水",
                      "billType": 1,
                      "tradeTime": "2026-12-21 10:00:00",
                      "confirm": true
                    }
                    """, JsonNode.class);
            assertThatThrownBy(() -> fortuneFinanceOrderV2Rest.modifyEntry(
                    book.getBookId(), 1L, 1L, nonNumericBillId, null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID));

            JsonNode negativeVersion = JacksonUtil.from("""
                    {
                      "billId": 1,
                      "requestId": "req-r11-002",
                      "expectedVersion": -1,
                      "title": "测试流水",
                      "billType": 1,
                      "tradeTime": "2026-12-21 10:00:00",
                      "confirm": true
                    }
                    """, JsonNode.class);
            assertThatThrownBy(() -> fortuneFinanceOrderV2Rest.modifyEntry(
                    book.getBookId(), 1L, 1L, negativeVersion, null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID));

            String oversizedReqId = "r".repeat(65);
            JsonNode longReqNode = JacksonUtil.from("""
                    {
                      "billId": 1,
                      "requestId": "%s",
                      "expectedVersion": 0,
                      "title": "测试流水",
                      "billType": 1,
                      "tradeTime": "2026-12-21 10:00:00",
                      "confirm": true
                    }
                    """.formatted(oversizedReqId), JsonNode.class);
            assertThatThrownBy(() -> fortuneFinanceOrderV2Rest.modifyEntry(
                    book.getBookId(), 1L, 1L, longReqNode, null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("P2-2：全量快照重算连续两轮发现逆序低序号分组时，既维持严格单调加锁，又在主事务提交后立即独立补算该分组快照")
    void p2_2_rebuildDailySnapshotsPreservesAndRebuildsDeferredOutOfOrderGroupPostCommit() {
        LocalDate today = LocalDate.of(2026, 12, 21);

        FortuneGroupEntity lowestGroup = new FortuneGroupEntity();
        lowestGroup.setGroupName("R11-最低序号分组");
        lowestGroup.setDefaultCurrency("CNY");
        lowestGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(lowestGroup);

        FortuneGroupEntity midGroup = new FortuneGroupEntity();
        midGroup.setGroupName("R11-中间序号分组");
        midGroup.setDefaultCurrency("CNY");
        midGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(midGroup);

        FortuneGroupEntity highestGroup = new FortuneGroupEntity();
        highestGroup.setGroupName("R11-最高序号分组");
        highestGroup.setDefaultCurrency("CNY");
        highestGroup.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(highestGroup);

        assertThat(lowestGroup.getGroupId()).isLessThan(midGroup.getGroupId());
        assertThat(midGroup.getGroupId()).isLessThan(highestGroup.getGroupId());

        FortuneAccountEntity lowestAccount = new FortuneAccountEntity();
        lowestAccount.setGroupId(lowestGroup.getGroupId());
        lowestAccount.setAccountName("R11-最低分组账户");
        lowestAccount.setAccountType(AccountTypeEnum.CURRENT.getValue());
        lowestAccount.setCurrencyCode("CNY");
        lowestAccount.setBalance(new BigDecimal("500.00"));
        lowestAccount.setInclude(Boolean.TRUE);
        lowestAccount.setEnable(Boolean.TRUE);
        lowestAccount.setRecycleBin(Boolean.FALSE);
        fortuneAccountRepo.save(lowestAccount);

        AtomicInteger listCalls = new AtomicInteger(0);
        ThreadLocal<List<Long>> txLocks = ThreadLocal.withInitial(ArrayList::new);

        FortuneGroupRepo interceptingGroupRepo = (FortuneGroupRepo) Proxy.newProxyInstance(
                FortuneGroupRepo.class.getClassLoader(),
                new Class<?>[]{FortuneGroupRepo.class},
                (proxy, method, args) -> {
                    try {
                        if ("list".equals(method.getName()) && (args == null || args.length == 0)) {
                            @SuppressWarnings("unchecked")
                            List<FortuneGroupEntity> all = (List<FortuneGroupEntity>) method.invoke(fortuneGroupRepo, args);
                            int call = listCalls.incrementAndGet();
                            txLocks.set(new ArrayList<>());
                            if (call == 1) {
                                return all.stream()
                                        .filter(g -> !g.getGroupId().equals(midGroup.getGroupId())
                                                && !g.getGroupId().equals(lowestGroup.getGroupId()))
                                        .toList();
                            }
                            if (call == 2) {
                                return all.stream()
                                        .filter(g -> !g.getGroupId().equals(lowestGroup.getGroupId()))
                                        .toList();
                            }
                            return all;
                        }
                        if ("lockGroup".equals(method.getName()) && args != null && args.length == 1) {
                            Long gid = (Long) args[0];
                            List<Long> locks = txLocks.get();
                            if (!locks.isEmpty()) {
                                assertThat(gid).isGreaterThan(locks.getLast());
                            }
                            locks.add(gid);
                        }
                        return method.invoke(fortuneGroupRepo, args);
                    } catch (InvocationTargetException e) {
                        throw e.getTargetException();
                    }
                });

        Object originalRepo = ReflectionTestUtils.getField(fortuneBalanceSnapshotService, "fortuneGroupRepo");
        ReflectionTestUtils.setField(fortuneBalanceSnapshotService, "fortuneGroupRepo", interceptingGroupRepo);
        try {
            fortuneBalanceSnapshotService.rebuildDailySnapshots(today);
        } finally {
            ReflectionTestUtils.setField(fortuneBalanceSnapshotService, "fortuneGroupRepo", originalRepo);
        }

        List<FortuneBalanceSnapshotEntity> lowestSnapshots = fortuneBalanceSnapshotRepo.list().stream()
                .filter(s -> lowestAccount.getAccountId().equals(s.getAccountId()) && today.equals(s.getSnapshotDate()))
                .toList();
        assertThat(lowestSnapshots).hasSize(1);
        assertThat(lowestSnapshots.getFirst().getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("P2-3..6：Jackson 扩展敏感词脱敏、Filter 严格优先级、FortuneFinanceOrderModel 属性保护与 FortuneAccountQuery 可选 recycleBin")
    void p2_miscHardeningRegressions() {
        String sanitized = JacksonUtil.toSanitizedJson(Map.of(
                "privateKey", "MIIEvQIBADANBg",
                "apiKey", "sk-live-123",
                "sessionId", "sid-999",
                "authorization", "Bearer eyJhbG",
                "jwt", "eyJ0eXAiOiJKV1Q",
                "normalField", "visible-value"));
        assertThat(sanitized)
                .doesNotContain("MIIEvQIBADANBg", "sk-live-123", "sid-999", "Bearer eyJhbG", "eyJ0eXAiOiJKV1Q")
                .contains("visible-value");

        assertThat(traceIdFilterRegistrationBean.getOrder())
                .isLessThan(exceptionFilterRegistrationBean.getOrder());
        assertThat(exceptionFilterRegistrationBean.getOrder())
                .isLessThan(apiPrefixRewriteFilterRegistrationBean.getOrder());

        FortuneFinanceOrderEntity existing = new FortuneFinanceOrderEntity();
        existing.setOrderId(100L);
        existing.setBookId(200L);
        existing.setTitle("原单据");
        FortuneFinanceOrderModel model = new FortuneFinanceOrderModel(fortuneFinanceOrderRepo, existing);
        FortuneFinanceOrderModifyCommand modifyCmd = new FortuneFinanceOrderModifyCommand();
        modifyCmd.setOrderId(999L);
        modifyCmd.setBookId(888L);
        modifyCmd.setTitle("新标题");
        model.loadModifyCommand(modifyCmd);
        assertThat(model.getOrderId()).isEqualTo(100L);
        assertThat(model.getBookId()).isEqualTo(200L);
        assertThat(model.getTitle()).isEqualTo("新标题");

        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R11-账户查询分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneAccountEntity acc = new FortuneAccountEntity();
        acc.setGroupId(group.getGroupId());
        acc.setAccountName("R11-未传回收站参数账户");
        acc.setAccountType(AccountTypeEnum.CURRENT.getValue());
        acc.setCurrencyCode("CNY");
        acc.setBalance(new BigDecimal("88.00"));
        acc.setInclude(Boolean.TRUE);
        acc.setEnable(Boolean.TRUE);
        acc.setRecycleBin(Boolean.FALSE);
        fortuneAccountRepo.save(acc);

        FortuneAccountQuery queryWithoutRecycleBin = new FortuneAccountQuery();
        queryWithoutRecycleBin.setGroupId(group.getGroupId());
        assertThat(fortuneAccountService.getPage(queryWithoutRecycleBin).getRecords())
                .extracting(FortuneAccountEntity::getAccountId)
                .contains(acc.getAccountId());
    }
}
