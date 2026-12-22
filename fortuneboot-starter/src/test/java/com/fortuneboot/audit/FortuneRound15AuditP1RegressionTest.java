package com.fortuneboot.audit;

import com.fortuneboot.common.constant.Constants.UploadSubDir;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderComponentEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.ip.IpUtil;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderRequestEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity;
import com.fortuneboot.domain.entity.system.SysConfigEntity;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderOptionQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderPageQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderPageUtil;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillDownloadVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillExtraRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRelationRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFileRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRequestRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRelationRepo;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneTagRelationRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.repository.system.SysLoginTokenRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.fortune.order.FinanceOrderQueryService;
import com.fortuneboot.service.fortune.order.FinanceOrderReconciliationService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationOrderScan;
import com.fortuneboot.service.fortune.order.reconciliation.FinanceOrderReconciliationScanner;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import com.fortuneboot.service.system.UserApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-15 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound15AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneCategoryRepo fortuneCategoryRepo;

    @Autowired
    private FortuneCategoryRelationRepo fortuneCategoryRelationRepo;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneBillExtraRepo fortuneBillExtraRepo;

    @Autowired
    private FortuneFileRepo fortuneFileRepo;

    @Autowired
    private FortuneFinanceOrderRepo fortuneFinanceOrderRepo;

    @Autowired
    private FortuneFinanceOrderRequestRepo fortuneFinanceOrderRequestRepo;

    @Autowired
    private FortuneMemberRepo fortuneMemberRepo;

    @Autowired
    private FortuneMemberRelationRepo fortuneMemberRelationRepo;

    @Autowired
    private FortunePayeeRepo fortunePayeeRepo;

    @Autowired
    private FortuneTagRepo fortuneTagRepo;

    @Autowired
    private FortuneTagRelationRepo fortuneTagRelationRepo;

    @Autowired
    private FortuneRecurringBillRuleRepo fortuneRecurringBillRuleRepo;

    @Autowired
    private SysLoginTokenRepo sysLoginTokenRepo;

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private SysConfigRepo sysConfigRepo;

    @Autowired
    private FinanceOrderQueryService financeOrderQueryService;

    @Autowired
    private FinanceOrderReconciliationService financeOrderReconciliationService;

    @Autowired
    private FinanceOrderReconciliationScanner financeOrderReconciliationScanner;

    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;

    @Autowired
    private FortuneRecurringBillExecutor fortuneRecurringBillExecutor;

    @Autowired
    private UserApplicationService userApplicationService;

    @Test
    @DisplayName("P1-1：FinanceOrderPageUtil.paginate 与三大单据 V2 分页查询接口在超大 pageNum 下不发生 32 位整数溢出")
    void p1_1_financeOrderPaginatePreventsIntegerOverflowAcrossAllV2Endpoints() {
        List<String> sample = List.of("A", "B", "C");
        assertThat(FinanceOrderPageUtil.paginate(sample, 22_000_000, 100)).isEmpty();
        assertThat(FinanceOrderPageUtil.paginate(sample, Integer.MAX_VALUE, 100)).isEmpty();
        assertThat(FinanceOrderPageUtil.paginate(null, 1, 20)).isEmpty();

        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R15分页分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R15分页账本");
        book.setDefaultCurrency("CNY");
        book.setSort(1);
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(book.getBookId());
        order.setTitle("R15分页单据");
        order.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        order.setStatus(FinanceOrderStatusEnum.USING.getValue());
        order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.READY.getValue());
        order.setCurrencyCode("CNY");
        order.setCounterpartyName("测试对手方");
        order.setOutAmount(BigDecimal.ZERO);
        order.setInAmount(BigDecimal.ZERO);
        order.setVersion(0L);
        fortuneFinanceOrderRepo.save(order);
        try {
            FinanceOrderPageQuery pageQuery = new FinanceOrderPageQuery();
            pageQuery.setBookId(book.getBookId());
            pageQuery.setSettlementState("UNSETTLED");
            pageQuery.setPageNum(22_000_000);
            pageQuery.setPageSize(100);
            assertThat(financeOrderQueryService.page(pageQuery).getRows()).isEmpty();

            assertThat(financeOrderReconciliationService.page(book.getBookId(), 22_000_000, 100).getRows()).isEmpty();

            FinanceOrderOptionQuery optQuery = new FinanceOrderOptionQuery();
            optQuery.setBookId(book.getBookId());
            optQuery.setBillType(BillTypeEnum.ADVANCE.getValue());
            optQuery.setPageNum(22_000_000);
            optQuery.setPageSize(100);
            assertThat(financeOrderQueryService.options(optQuery).getRows()).isEmpty();
        } finally {
            fortuneFinanceOrderRepo.removeById(order.getOrderId());
            fortuneBookRepo.removeById(book.getBookId());
            fortuneGroupRepo.removeById(group.getGroupId());
        }
    }

    @Test
    @DisplayName("P2-1 & P2-2 & P2-3：对账扫描器大小写币种兼容、单据分录数值等价重放幂等与下载 VO 判空保护")
    void p2_orderScannerCaseInsensitiveCurrencyScaleReplayAndDownloadVoNullGuard() {
        FortuneBillDownloadVo emptyVo = new FortuneBillDownloadVo(null);
        assertThat(emptyVo.getBillId()).isNull();

        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R15单据分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R15单据账本");
        book.setDefaultCurrency("CNY");
        book.setSort(1);
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity acc = new FortuneAccountEntity();
        acc.setGroupId(group.getGroupId());
        acc.setAccountName("R15单据账户");
        acc.setAccountType(AccountTypeEnum.CURRENT.getValue());
        acc.setCurrencyCode("cny");
        acc.setBalance(new BigDecimal("1000.00"));
        acc.setCanExpense(Boolean.TRUE);
        acc.setCanIncome(Boolean.TRUE);
        acc.setCanTransferOut(Boolean.TRUE);
        acc.setCanTransferIn(Boolean.TRUE);
        acc.setInclude(Boolean.TRUE);
        acc.setEnable(Boolean.TRUE);
        acc.setRecycleBin(Boolean.FALSE);
        acc.setSort(1);
        fortuneAccountRepo.save(acc);

        FortuneCategoryEntity cat = new FortuneCategoryEntity();
        cat.setBookId(book.getBookId());
        cat.setCategoryName("R15垫付分类");
        cat.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        cat.setParentId(-1L);
        cat.setEnable(Boolean.TRUE);
        cat.setRecycleBin(Boolean.FALSE);
        fortuneCategoryRepo.save(cat);

        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(book.getBookId());
        order.setTitle("R15报销核对单");
        order.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        order.setStatus(FinanceOrderStatusEnum.USING.getValue());
        order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.READY.getValue());
        order.setCurrencyCode("CNY");
        order.setCounterpartyName("报销方");
        order.setOutAmount(BigDecimal.ZERO);
        order.setInAmount(BigDecimal.ZERO);
        order.setVersion(0L);
        fortuneFinanceOrderRepo.save(order);

        Long createdBillId = null;
        String reqId = "r15-idem-" + UUID.randomUUID();
        try {
            CategoryAmountDTO pairScale0 = new CategoryAmountDTO();
            pairScale0.setCategoryId(cat.getCategoryId());
            pairScale0.setAmount(new BigDecimal("10"));

            FinanceOrderEntryCommand cmd1 = new FinanceOrderEntryCommand();
            cmd1.setBookId(book.getBookId());
            cmd1.setOrderId(order.getOrderId());
            cmd1.setBillType(BillTypeEnum.ADVANCE.getValue());
            cmd1.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
            cmd1.setAccountId(acc.getAccountId());
            cmd1.setTitle("差旅打车");
            cmd1.setTradeTime(LocalDateTime.of(2026, 12, 21, 9, 0));
            cmd1.setConfirm(Boolean.TRUE);
            cmd1.setInclude(Boolean.TRUE);
            cmd1.setCategoryAmountPair(List.of(pairScale0));
            cmd1.setRequestId(reqId);
            cmd1.setExpectedVersion(0L);

            FinanceOrderMutationVo firstResp = financeOrderRequestService.mutateEntry(
                    FinanceOrderEntryMutation.builder()
                            .bookId(book.getBookId())
                            .orderId(order.getOrderId())
                            .operation(FinanceOrderEntryMutation.Operation.ADD)
                            .entryCommand(cmd1)
                            .requestId(reqId)
                            .expectedVersion(0L)
                            .build());
            assertThat(firstResp.getReplayed()).isFalse();
            createdBillId = firstResp.getBillId();

            // 相同 requestId 以 "10.00" 数值等价重放，必须命中幂等回放而非误报 ORDER_REQUEST_CONFLICT
            CategoryAmountDTO pairScale2 = new CategoryAmountDTO();
            pairScale2.setCategoryId(cat.getCategoryId());
            pairScale2.setAmount(new BigDecimal("10.00"));
            FinanceOrderEntryCommand cmd2 = new FinanceOrderEntryCommand();
            cmd2.setBookId(book.getBookId());
            cmd2.setOrderId(order.getOrderId());
            cmd2.setBillType(BillTypeEnum.ADVANCE.getValue());
            cmd2.setOrderComponent(FinanceOrderComponentEnum.PRINCIPAL.getValue());
            cmd2.setAccountId(acc.getAccountId());
            cmd2.setTitle("差旅打车");
            cmd2.setTradeTime(LocalDateTime.of(2026, 12, 21, 9, 0));
            cmd2.setConfirm(Boolean.TRUE);
            cmd2.setInclude(Boolean.TRUE);
            cmd2.setCategoryAmountPair(List.of(pairScale2));
            cmd2.setRequestId(reqId);
            cmd2.setExpectedVersion(0L);

            FinanceOrderMutationVo replayResp = financeOrderRequestService.mutateEntry(
                    FinanceOrderEntryMutation.builder()
                            .bookId(book.getBookId())
                            .orderId(order.getOrderId())
                            .operation(FinanceOrderEntryMutation.Operation.ADD)
                            .entryCommand(cmd2)
                            .requestId(reqId)
                            .expectedVersion(0L)
                            .build());
            assertThat(replayResp.getReplayed()).isTrue();
            assertThat(replayResp.getBillId()).isEqualTo(createdBillId);

            // 对账扫描器对账户 "cny" 与单据 "CNY" 视为一致，不误报 CURRENCY_MISMATCH
            FinanceOrderReconciliationOrderScan scan =
                    financeOrderReconciliationScanner.scanSingleOrder(book.getBookId(), order.getOrderId());
            assertThat(scan).isNotNull();
            assertThat(scan.getIssueCodes()).doesNotContain("CURRENCY_MISMATCH");
        } finally {
            FortuneFinanceOrderRequestEntity receipt =
                    fortuneFinanceOrderRequestRepo.findByBookIdAndRequestId(book.getBookId(), reqId);
            if (receipt != null) {
                fortuneFinanceOrderRequestRepo.removeById(receipt.getId());
            }
            if (createdBillId != null) {
                FortuneBillEntity bill = fortuneBillRepo.getById(createdBillId);
                if (bill != null) {
                    fortuneBillRepo.removeById(createdBillId);
                }
            }
            fortuneFinanceOrderRepo.removeById(order.getOrderId());
            fortuneCategoryRepo.removeById(cat.getCategoryId());
            fortuneAccountRepo.removeById(acc.getAccountId());
            fortuneBookRepo.removeById(book.getBookId());
            fortuneGroupRepo.removeById(group.getGroupId());
        }
    }

    @Test
    @DisplayName("P2 合集：可信代理 IP 提取、文件上传精确错误码透传、匿名查重注册开关收敛、全仓 Repo 空值清洗与周期记账软删账本容错")
    void p2_securityIpUploadCheckRepeatRepoSanitizeAndRecurringSoftDeletedBookSuite() {
        // 1. 公网直连客户端伪造 X-Forwarded-For 一律被拒绝，内网反向代理转发合法 IP 正常透传，非法载荷自动回退
        MockHttpServletRequest untrustedDirect = new MockHttpServletRequest();
        untrustedDirect.setRemoteAddr("203.0.113.9");
        untrustedDirect.addHeader("X-Forwarded-For", "1.2.3.4");
        assertThat(IpUtil.getSafeClientIp(untrustedDirect)).isEqualTo("203.0.113.9");

        MockHttpServletRequest trustedProxyValid = new MockHttpServletRequest();
        trustedProxyValid.setRemoteAddr("127.0.0.1");
        trustedProxyValid.addHeader("X-Forwarded-For", "110.81.189.80");
        assertThat(IpUtil.getSafeClientIp(trustedProxyValid)).isEqualTo("110.81.189.80");

        MockHttpServletRequest trustedProxyGarbage = new MockHttpServletRequest();
        trustedProxyGarbage.setRemoteAddr("127.0.0.1");
        trustedProxyGarbage.addHeader("X-Forwarded-For", "evil.invalid.host<script>");
        assertThat(IpUtil.getSafeClientIp(trustedProxyGarbage)).isEqualTo("127.0.0.1");

        // 2. FileUploadUtils.upload 透传精细业务错误码 UPLOAD_FILE_TYPE_NOT_ALLOWED 而非笼统包装为 UPLOAD_FILE_FAILED
        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "payload.exe", "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> FileUploadUtils.upload(UploadSubDir.UPLOAD_PATH, exeFile))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.UPLOAD_FILE_TYPE_NOT_ALLOWED);

        // 3. 关闭注册时匿名调用 checkRepeat 被拒绝
        SysConfigEntity regCfg = sysConfigRepo.list().stream()
                .filter(c -> ConfigKeyEnum.REGISTER.getValue().equals(c.getConfigKey()))
                .findFirst()
                .orElse(null);
        String originalVal = regCfg == null ? null : regCfg.getConfigValue();
        Authentication previousAuth = SecurityContextHolder.getContext().getAuthentication();
        try {
            if (regCfg != null) {
                regCfg.setConfigValue("false");
                sysConfigRepo.updateById(regCfg);
            }
            SecurityContextHolder.clearContext();
            assertThatThrownBy(() -> userApplicationService.checkRepeat("admin"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previousAuth);
            if (regCfg != null && originalVal != null) {
                regCfg.setConfigValue(originalVal);
                sysConfigRepo.updateById(regCfg);
            }
        }

        // 4. 全仓其余 13 个 *RepoImpl 的批量方法均安全处理含 null / 全 null / 重复 ID 列表
        List<Long> dirty = new ArrayList<>();
        dirty.add(null);
        dirty.add(9999995L);
        dirty.add(9999995L);
        List<Long> allNull = Collections.singletonList(null);

        assertThat(fortuneBillExtraRepo.getByBillIdList(dirty)).isEmpty();
        assertThat(fortuneBillExtraRepo.getByBillIdList(allNull)).isEmpty();
        assertThat(fortuneCategoryRelationRepo.getByBillIdList(dirty)).isEmpty();
        assertThat(fortuneCategoryRepo.getByIds(dirty)).isEmpty();
        assertThat(fortuneCategoryRepo.getByParentIds(dirty)).isEmpty();
        assertThat(fortuneFileRepo.findBillIdsWithFiles(dirty)).isEmpty();
        assertThat(fortuneFileRepo.findGoodsKeeperIdsWithFiles(dirty)).isEmpty();
        assertThat(fortuneFinanceOrderRepo.existAnyByBookIdsIncludeDeleted(dirty)).isFalse();
        assertThat(fortuneGroupRepo.getEnableByGroupIds(dirty)).isEmpty();
        assertThat(fortuneMemberRelationRepo.getByBillIdList(dirty)).isEmpty();
        assertThat(fortuneMemberRepo.getByIds(dirty)).isEmpty();
        assertThat(fortunePayeeRepo.getByIdList(dirty)).isEmpty();
        assertThat(fortuneTagRelationRepo.getByBillIdList(dirty)).isEmpty();
        assertThat(fortuneTagRepo.getByIds(dirty)).isEmpty();
        assertThat(fortuneTagRepo.getByParentIds(dirty)).isEmpty();
        assertThat(sysLoginTokenRepo.listTokenKeysByUserIds(dirty)).isEmpty();
        assertThat(sysUserRepo.getUsersByIds(dirty)).isEmpty();

        // 5. 周期记账规则所属账本已不存在/并发软删时，executeRecurringBill 静默跳过返回 null 而非抛异常
        FortuneRecurringBillRuleEntity orphanRule = new FortuneRecurringBillRuleEntity();
        orphanRule.setBookId(9999996L);
        orphanRule.setRuleName("R15孤儿账本规则");
        orphanRule.setCronExpression("0 0 8 * * ?");
        orphanRule.setEnable(Boolean.TRUE);
        orphanRule.setBillRequest("{}");
        orphanRule.setExecutedCount(0L);
        fortuneRecurringBillRuleRepo.save(orphanRule);
        try {
            assertThat(fortuneRecurringBillExecutor.executeRecurringBill(
                    orphanRule.getRuleId(), LocalDateTime.of(2026, 12, 21, 8, 0))).isNull();
        } finally {
            fortuneRecurringBillRuleRepo.removeById(orphanRule.getRuleId());
        }
    }
}
