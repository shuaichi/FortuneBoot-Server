package com.fortuneboot.audit;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.dao.fortune.FortuneBillRequestMapper;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderEntryMutation;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneRecurringBillRuleRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.idempotency.FortuneBillRequestCleanupScheduler;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.fortune.migration.BookMigrationQuarantineRegistry;
import com.fortuneboot.service.fortune.migration.FortuneM0S5LedgerMigrationService;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestService;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillExecutor;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("G-M0-03 自动化验收门禁：M0-S4 一致性修订水位与四象限双排序键集分页 + M0-S7 双部 SHA-256 幂等收据与三态响应头")
class FortuneM0P3PaginationAndIdempotencySqliteTest extends AbstractSqliteIntegrationTest {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private FortuneBootConfig fortuneBootConfig;

    @Autowired
    private FortuneGroupService fortuneGroupService;

    @Autowired
    private FortuneAccountService fortuneAccountService;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneBookRepo fortuneBookRepo;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneBillService fortuneBillService;

    @Autowired
    private FortuneCategoryService fortuneCategoryService;

    @Autowired
    private FortuneTagService fortuneTagService;

    @Autowired
    private FortuneTagRepo fortuneTagRepo;

    @Autowired
    private FortuneBillImportService fortuneBillImportService;

    @Autowired
    private FinanceOrderRequestService financeOrderRequestService;

    @Autowired
    private FortuneRecurringBillRuleRepo recurringBillRuleRepo;

    @Autowired
    private FortuneRecurringBillExecutor recurringBillExecutor;

    @Autowired
    private FortuneBillRequestMapper fortuneBillRequestMapper;

    @Autowired
    private FortuneBillRequestCleanupScheduler cleanupScheduler;

    @Autowired
    private BookMigrationQuarantineRegistry quarantineRegistry;

    @Autowired
    private FortuneM0S5LedgerMigrationService migrationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;

    private final List<Long> createdGroupIds = new ArrayList<>();
    private final List<Long> createdBookIds = new ArrayList<>();

    private record LedgerFixture(
            Long groupId,
            Long bookId,
            Long cnyAccountId,
            Long usdAccountId,
            Long eurAccountId,
            Long expenseCategoryId,
            Long incomeCategoryId,
            Long tagIdA,
            Long tagIdB
    ) {
    }

    @BeforeEach
    void setUp() {
        authenticateAdmin();
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @AfterEach
    void tearDown() {
        try {
            // 清理共享 SQLite 测试库中的临时分组/账本/隔离记录，避免跨测试类污染 userId=1 的默认分页窗口（pageSize=10）
            for (Long bookId : createdBookIds) {
                jdbcTemplate.update("DELETE FROM fortune_bill_request WHERE book_id = ?", bookId);
                jdbcTemplate.update("DELETE FROM fortune_migration_quarantine WHERE book_id = ?", bookId);
                jdbcTemplate.update("UPDATE fortune_recurring_bill_rule SET deleted = 1, enable = 0 WHERE book_id = ?", bookId);
                jdbcTemplate.update("UPDATE fortune_bill SET deleted = 1 WHERE book_id = ?", bookId);
                jdbcTemplate.update("UPDATE fortune_book SET deleted = 1 WHERE book_id = ?", bookId);
            }
            for (Long groupId : createdGroupIds) {
                jdbcTemplate.update("UPDATE fortune_account SET deleted = 1 WHERE group_id = ?", groupId);
                jdbcTemplate.update("UPDATE fortune_user_group_relation SET deleted = 1 WHERE group_id = ?", groupId);
                jdbcTemplate.update("UPDATE fortune_group SET deleted = 1 WHERE group_id = ?", groupId);
            }
            if (!createdBookIds.isEmpty()) {
                migrationService.reconcileAll();
            }
        } finally {
            createdBookIds.clear();
            createdGroupIds.clear();
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("G-M0-03-1：MockMvc 真实 JSON 四象限分页契约、bookConvertedAmount 双排序严格单调性、空页 total 不归零与脏账本自动降级 OFFSET")
    void g_m0_03_1_fourQuadrantJsonContractBookConvertedAmountMonotonicityAndDirtyFallback() throws Exception {
        LedgerFixture fx = createIsolatedLedger("M0P3-Quad-" + UUID.randomUUID().toString().substring(0, 6));

        // 构造 7 笔覆盖「同秒多笔」、「同额多笔」与「跨币种转账（USD -> EUR 在 CNY 账本下 convertedAmount != bookConvertedAmount）」的账套
        LocalDateTime sameSecond = LocalDateTime.of(2026, 6, 15, 10, 20, 30);
        Long b1 = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "同秒-1", "12.34", sameSecond);
        Long b2 = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "同秒-2", "56.78", sameSecond);
        Long b3 = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "同秒-3", "88.88", sameSecond);

        Long b4 = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "同额-1", "88.88",
                LocalDateTime.of(2026, 6, 16, 8, 0, 0));
        Long b5 = addIncome(fx.bookId(), fx.cnyAccountId(), fx.incomeCategoryId(), "同额-2", "88.88",
                LocalDateTime.of(2026, 6, 16, 9, 0, 0));
        Long b6 = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "整数尾零", "72.00",
                LocalDateTime.of(2026, 6, 17, 12, 0, 0));

        // USD -> EUR 跨币种转账（账本本位币 CNY）：amount = 100.00 USD，convertedAmount 为 EUR，bookConvertedAmount 为 CNY
        FortuneBillAddCommand crossTransfer = new FortuneBillAddCommand();
        crossTransfer.setBookId(fx.bookId());
        crossTransfer.setTitle("USD转EUR跨币种");
        crossTransfer.setBillType(BillTypeEnum.TRANSFER.getValue());
        crossTransfer.setAccountId(fx.usdAccountId());
        crossTransfer.setToAccountId(fx.eurAccountId());
        crossTransfer.setAmount(new BigDecimal("100.00"));
        crossTransfer.setCategoryAmountPair(List.of());
        crossTransfer.setTradeTime(LocalDateTime.of(2026, 6, 18, 15, 30, 0));
        crossTransfer.setConfirm(Boolean.TRUE);
        crossTransfer.setInclude(Boolean.TRUE);
        Long b7 = fortuneBillService.add(crossTransfer);

        Set<Long> expectedAllIds = Set.of(b1, b2, b3, b4, b5, b6, b7);
        long expectedRevision = 7L;

        // 1) 象限一（KEYSET 非空页 - 时间降序默认首页）
        JsonNode q1Time = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("pageSize", "3"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(q1Time.get("total").asLong()).isEqualTo(7L);
        assertThat(q1Time.get("bookRevision").asLong()).isEqualTo(expectedRevision);
        assertThat(q1Time.get("paginationMode").asText()).isEqualTo("KEYSET");
        assertThat(q1Time.get("rows").size()).isEqualTo(3);
        assertThat(q1Time.get("nextCursorTradeTime").isNull()).isFalse();
        assertThat(q1Time.get("nextCursorBillId").isNull()).isFalse();
        assertThat(q1Time.get("nextCursorAmount").isNull()).isTrue();

        // 验证跨币种转账行在控制器 JSON 中准确返回 bookConvertedAmount 且 convertedAmount != bookConvertedAmount
        JsonNode firstRow = q1Time.get("rows").get(0);
        assertThat(firstRow.get("billId").asLong()).isEqualTo(b7);
        assertThat(firstRow.has("bookConvertedAmount")).isTrue();
        assertThat(firstRow.get("bookConvertedAmount").isNull()).isFalse();
        BigDecimal transferConverted = new BigDecimal(firstRow.get("convertedAmount").asText());
        BigDecimal transferBookConverted = new BigDecimal(firstRow.get("bookConvertedAmount").asText());
        assertThat(transferBookConverted).isGreaterThan(new BigDecimal("500"));
        assertThat(transferBookConverted.compareTo(transferConverted)).isNotEqualTo(0);

        // 2) 象限二（KEYSET 空页 - 传入比最小时间更早的游标，断言 total 仍为 7 绝不归零，且三个 nextCursor* 全为 null）
        JsonNode q2TimeEmpty = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("pageSize", "3")
                        .param("orderColumn", "tradeTime")
                        .param("orderDirection", "descending")
                        .param("cursorTradeTime", "2020-01-01 00:00:00")
                        .param("cursorBillId", "1"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(q2TimeEmpty.get("rows").size()).isZero();
        assertThat(q2TimeEmpty.get("total").asLong()).isEqualTo(7L);
        assertThat(q2TimeEmpty.get("bookRevision").asLong()).isEqualTo(expectedRevision);
        assertThat(q2TimeEmpty.get("paginationMode").asText()).isEqualTo("KEYSET");
        assertAllThreeCursorsNull(q2TimeEmpty);

        // 3) 象限三（OFFSET 非空页 - 显式 paginationMode=OFFSET，断言三个 nextCursor* 全为 null）
        JsonNode q3OffsetNonEmpty = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("paginationMode", "OFFSET")
                        .param("pageNum", "2")
                        .param("pageSize", "3"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(q3OffsetNonEmpty.get("rows").size()).isEqualTo(3);
        assertThat(q3OffsetNonEmpty.get("total").asLong()).isEqualTo(7L);
        assertThat(q3OffsetNonEmpty.get("bookRevision").asLong()).isEqualTo(expectedRevision);
        assertThat(q3OffsetNonEmpty.get("paginationMode").asText()).isEqualTo("OFFSET");
        assertAllThreeCursorsNull(q3OffsetNonEmpty);

        // 4) 象限四（OFFSET 超尾页空页 - pageNum=99，断言 total 仍为 7 绝不归零，三个 nextCursor* 全为 null）
        JsonNode q4OffsetEmpty = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("paginationMode", "OFFSET")
                        .param("pageNum", "99")
                        .param("pageSize", "3"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(q4OffsetEmpty.get("rows").size()).isZero();
        assertThat(q4OffsetEmpty.get("total").asLong()).isEqualTo(7L);
        assertThat(q4OffsetEmpty.get("bookRevision").asLong()).isEqualTo(expectedRevision);
        assertThat(q4OffsetEmpty.get("paginationMode").asText()).isEqualTo("OFFSET");
        assertAllThreeCursorsNull(q4OffsetEmpty);

        // 5) 全页跨页游标步进验证：覆盖 tradeTime (DESC/ASC) 与 convertedAmount (DESC/ASC) 四种顺序，0 漏单、0 重单、严格同向单调
        verifyFullKeysetWalkByTime(fx.bookId(), 2, false, expectedAllIds);
        verifyFullKeysetWalkByTime(fx.bookId(), 2, true, expectedAllIds);
        verifyFullKeysetWalkByAmount(fx.bookId(), 2, false, expectedAllIds);
        verifyFullKeysetWalkByAmount(fx.bookId(), 2, true, expectedAllIds);

        // 6) 脏账本自动安全降级测试 A：插入一笔缺汇率隔离流水（book_converted_amount IS NULL），断言金额排序自动降级 OFFSET 且不漏行
        Long dirtyFxAccountId = createAccount(fx.groupId(), "XTS-Dirty", "CNY", new BigDecimal("500.00"));
        jdbcTemplate.update("UPDATE fortune_account SET currency_code = 'XTS' WHERE account_id = ?", dirtyFxAccountId);
        jdbcTemplate.update("""
                INSERT INTO fortune_bill (book_id, title, trade_time, account_id, amount, converted_amount,
                    book_converted_amount, bill_type, confirm, include, recycle_bin, remark, deleted)
                VALUES (?, '缺汇率外币流水', '2026-06-19 10:00:00', ?, 50.00, NULL, NULL, 1, 1, 1, 0, '', 0)
                """, fx.bookId(), dirtyFxAccountId);
        migrationService.reconcileQuarantinedFxBills();
        assertThat(quarantineRegistry.getFxQuarantinedCount(fx.bookId())).isEqualTo(1);

        JsonNode degradedAmountPage = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("orderColumn", "convertedAmount")
                        .param("orderDirection", "descending")
                        .param("paginationMode", "KEYSET")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(degradedAmountPage.get("paginationMode").asText()).isEqualTo("OFFSET");
        assertThat(degradedAmountPage.get("total").asLong()).isEqualTo(8L);
        assertThat(degradedAmountPage.get("rows").size()).isEqualTo(8);
        assertAllThreeCursorsNull(degradedAmountPage);

        // 7) 脏账本自动安全降级测试 B：插入一笔双空时间历史流水（trade_time/create_time/update_time 全 NULL），断言登记 MISSING_TRADE_TIME 且时间排序自动降级 OFFSET
        jdbcTemplate.update("""
                INSERT INTO fortune_bill (book_id, title, trade_time, create_time, update_time, account_id,
                    amount, converted_amount, book_converted_amount, bill_type, confirm, include, recycle_bin, remark, deleted)
                VALUES (?, '历史双空时间流水', NULL, NULL, NULL, ?, 10.00, 10.00, 10.00, 1, 1, 1, 0, '', 0)
                """, fx.bookId(), fx.cnyAccountId());
        migrationService.reconcileAll();
        assertThat(quarantineRegistry.getMissingTradeTimeCount(fx.bookId())).isEqualTo(1);

        JsonNode degradedTimePage = getPageDataJson(mockMvc.perform(get("/fortune/bill/getPage")
                        .param("bookId", String.valueOf(fx.bookId()))
                        .param("orderColumn", "tradeTime")
                        .param("paginationMode", "KEYSET")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(degradedTimePage.get("paginationMode").asText()).isEqualTo("OFFSET");
        assertThat(degradedTimePage.get("total").asLong()).isEqualTo(9L);
        assertThat(degradedTimePage.get("rows").size()).isEqualTo(9);
        assertAllThreeCursorsNull(degradedTimePage);
    }

    @Test
    @DisplayName("G-M0-03-2：半游标、跨模式异类游标、OFFSET 混传游标与非法 paginationMode 100% 返回错误码 103")
    void g_m0_03_2_halfCursorCrossModeCursorAndInvalidPaginationModeReturn103() throws Exception {
        LedgerFixture fx = createIsolatedLedger("M0P3-Neg-" + UUID.randomUUID().toString().substring(0, 6));

        // 1. 仅传 cursorBillId
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("cursorBillId", "10")).andReturn());

        // 2. 仅传 cursorTradeTime（缺 cursorBillId）
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("cursorTradeTime", "2026-06-15 10:00:00")).andReturn());

        // 3. 仅传 cursorAmount（缺 cursorBillId）
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("orderColumn", "convertedAmount")
                .param("cursorAmount", "50.00")).andReturn());

        // 4. 同时传 cursorTradeTime 与 cursorAmount
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("cursorTradeTime", "2026-06-15 10:00:00")
                .param("cursorAmount", "50.00")
                .param("cursorBillId", "10")).andReturn());

        // 5. 时间排序混传 cursorAmount
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("orderColumn", "tradeTime")
                .param("cursorAmount", "50.00")
                .param("cursorBillId", "10")).andReturn());

        // 6. 金额排序混传 cursorTradeTime
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("orderColumn", "convertedAmount")
                .param("cursorTradeTime", "2026-06-15 10:00:00")
                .param("cursorBillId", "10")).andReturn());

        // 7. paginationMode=OFFSET 混传游标
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("paginationMode", "OFFSET")
                .param("cursorTradeTime", "2026-06-15 10:00:00")
                .param("cursorBillId", "10")).andReturn());

        // 8. 非法 paginationMode=FOO
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("paginationMode", "FOO")).andReturn());

        // 9. 非法 cursorTradeTime 格式 & 非正数 cursorBillId
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("cursorTradeTime", "2026-99-99 00:00:00")
                .param("cursorBillId", "10")).andReturn());
        assertGetPageReturns103(mockMvc.perform(get("/fortune/bill/getPage")
                .param("bookId", String.valueOf(fx.bookId()))
                .param("cursorTradeTime", "2026-06-15 10:00:00")
                .param("cursorBillId", "0")).andReturn());
    }

    @Test
    @DisplayName("G-M0-03-3：新增/导入空 tradeTime 秒级兜底 vs 编辑保留历史 tradeTime + 10 类写操作 bill_revision 单调 +1 + 单一快照防并发撕裂")
    void g_m0_03_3_tradeTimeAddImportFallbackVsModifyPreserveTenWriteRevisionsAndSnapshotConsistency() throws Exception {
        LedgerFixture fx = createIsolatedLedger("M0P3-Rev-" + UUID.randomUUID().toString().substring(0, 6));
        ZoneId serverZone = ZoneId.of(fortuneBootConfig.resolveEffectiveTimezone());

        // 初始新建账本 bill_revision = 0
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isZero();

        // [写路径 1] POST /fortune/bill/add 未传 tradeTime -> 自动补齐 serverTimezone 秒级时间 & bill_revision 0 -> 1
        LocalDateTime beforeAdd = LocalDateTime.now(serverZone).withNano(0);
        String addNoTimeJson = """
                {
                  "bookId": %d,
                  "title": "未传时间新增支出",
                  "accountId": %d,
                  "billType": 1,
                  "categoryAmountPair": [{"categoryId": %d, "amount": "25.00"}],
                  "confirm": true,
                  "include": true
                }
                """.formatted(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId());
        JsonNode addResp = parseJson(mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(addNoTimeJson)))
                .andExpect(status().isOk())
                .andReturn());
        LocalDateTime afterAdd = LocalDateTime.now(serverZone).withNano(0);
        assertThat(addResp.get("code").asInt()).isZero();
        long noTimeBillId = addResp.get("data").asLong();
        FortuneBillEntity savedNoTimeBill = fortuneBillRepo.getById(noTimeBillId);
        assertThat(savedNoTimeBill.getTradeTime()).isNotNull();
        assertThat(savedNoTimeBill.getTradeTime().getNano()).isZero();
        assertThat(savedNoTimeBill.getTradeTime()).isBetween(beforeAdd.minusSeconds(1), afterAdd.plusSeconds(1));
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(1L);

        // 先新增一笔带明确历史时间 2023-04-18 07:45:12 的账单（bill_revision 1 -> 2）
        LocalDateTime historicalTime = LocalDateTime.of(2023, 4, 18, 7, 45, 12);
        Long histBillId = addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(), "历史时间账单", "30.00", historicalTime);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(2L);

        // [写路径 2] PUT /fortune/bill/modify 未传 tradeTime -> 100% 保留原历史 tradeTime（绝不变当前时间或 null）& bill_revision 2 -> 3
        String modifyNoTimeJson = """
                {
                  "billId": %d,
                  "bookId": %d,
                  "title": "编辑后保留原历史时间",
                  "accountId": %d,
                  "billType": 1,
                  "categoryAmountPair": [{"categoryId": %d, "amount": "35.00"}],
                  "confirm": true,
                  "include": true,
                  "remark": "未传tradeTime编辑"
                }
                """.formatted(histBillId, fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId());
        JsonNode modResp = parseJson(mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modifyNoTimeJson)))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(modResp.get("code").asInt()).isZero();
        FortuneBillEntity afterModifyBill = fortuneBillRepo.getById(histBillId);
        assertThat(afterModifyBill.getTradeTime()).isEqualTo(historicalTime);
        assertThat(afterModifyBill.getAmount()).isEqualByComparingTo("35.00");
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(3L);

        // 校验失败回滚时 bill_revision 绝不自增
        assertThatThrownBy(() -> {
            FortuneBillAddCommand invalidCmd = new FortuneBillAddCommand();
            invalidCmd.setBookId(fx.bookId());
            invalidCmd.setTitle("非法分类回滚");
            invalidCmd.setAccountId(fx.cnyAccountId());
            invalidCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
            invalidCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(99999999L, new BigDecimal("10.00"))));
            invalidCmd.setConfirm(Boolean.TRUE);
            invalidCmd.setInclude(Boolean.TRUE);
            fortuneBillService.add(invalidCmd);
        }).isInstanceOf(ApiException.class);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(3L);

        // [写路径 3] 取消确认 unConfirm (3 -> 4)
        fortuneBillService.unConfirm(fx.bookId(), histBillId);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(4L);

        // [写路径 4] 确认 confirm (4 -> 5)
        fortuneBillService.confirm(fx.bookId(), histBillId);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(5L);

        // [写路径 5] 计入/不计入统计切换 exclude (5 -> 6) & include (6 -> 7)
        fortuneBillService.exclude(fx.bookId(), histBillId);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(6L);
        fortuneBillService.include(fx.bookId(), histBillId);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(7L);

        // [写路径 6] 账户余额调平（未传 tradeTime 自动补齐当前整秒，bill_revision 7 -> 8）
        FortuneAccountEntity currentCny = fortuneAccountRepo.getById(fx.cnyAccountId());
        FortuneAccountAdjustCommand adjustCmd = new FortuneAccountAdjustCommand();
        adjustCmd.setBookId(fx.bookId());
        adjustCmd.setAccountId(fx.cnyAccountId());
        adjustCmd.setBalance(currentCny.getBalance().add(new BigDecimal("100.00")));
        adjustCmd.setTitle("月度余额调平");
        adjustCmd.setTradeTime(null);
        fortuneAccountService.balanceAdjust(adjustCmd);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(8L);

        // [写路径 7 & 8] 单据 V2 分录新增（空 tradeTime 自动补齐，8 -> 9）、单据分录编辑（空 tradeTime 保留原值，9 -> 10）、
        // 移入回收站 VOID（10 -> 11）与移出回收站 RESTORE（11 -> 12）
        FinanceOrderCreateCommand orderCreate = new FinanceOrderCreateCommand();
        orderCreate.setBookId(fx.bookId());
        orderCreate.setRequestId(UUID.randomUUID().toString());
        orderCreate.setTitle("差旅报销单");
        orderCreate.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        orderCreate.setCounterpartyName("差旅平台");
        orderCreate.setRemark("");
        Long orderId = financeOrderRequestService.create(orderCreate).getOrderId();

        FinanceOrderEntryCommand orderAddEntry = new FinanceOrderEntryCommand();
        orderAddEntry.setBookId(fx.bookId());
        orderAddEntry.setOrderId(orderId);
        orderAddEntry.setTitle("酒店垫付");
        orderAddEntry.setTradeTime(null); // 未传 tradeTime -> 自动补齐秒级时间
        orderAddEntry.setAccountId(fx.cnyAccountId());
        orderAddEntry.setBillType(BillTypeEnum.ADVANCE.getValue());
        orderAddEntry.setOrderComponent("PRINCIPAL");
        orderAddEntry.setCategoryAmountPair(List.of(new CategoryAmountDTO(fx.expenseCategoryId(), new BigDecimal("200.00"))));
        orderAddEntry.setConfirm(Boolean.TRUE);
        orderAddEntry.setInclude(Boolean.TRUE);
        Long orderBillId = financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(fx.bookId())
                .orderId(orderId)
                .operation(FinanceOrderEntryMutation.Operation.ADD)
                .entryCommand(orderAddEntry)
                .requestId(UUID.randomUUID().toString())
                .fileList(List.of())
                .build()).getBillId();
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(9L);
        LocalDateTime orderEntryInitialTime = fortuneBillRepo.getById(orderBillId).getTradeTime();
        assertThat(orderEntryInitialTime).isNotNull();

        FinanceOrderEntryCommand orderModEntry = new FinanceOrderEntryCommand();
        orderModEntry.setBookId(fx.bookId());
        orderModEntry.setOrderId(orderId);
        orderModEntry.setTitle("酒店垫付-改金额");
        orderModEntry.setTradeTime(null); // 编辑未传 tradeTime -> 严格保留原值
        orderModEntry.setAccountId(fx.cnyAccountId());
        orderModEntry.setBillType(BillTypeEnum.ADVANCE.getValue());
        orderModEntry.setOrderComponent("PRINCIPAL");
        orderModEntry.setCategoryAmountPair(List.of(new CategoryAmountDTO(fx.expenseCategoryId(), new BigDecimal("210.00"))));
        orderModEntry.setConfirm(Boolean.TRUE);
        orderModEntry.setInclude(Boolean.TRUE);
        financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(fx.bookId())
                .orderId(orderId)
                .billId(orderBillId)
                .operation(FinanceOrderEntryMutation.Operation.MODIFY)
                .entryCommand(orderModEntry)
                .requestId(UUID.randomUUID().toString())
                .fileList(List.of())
                .build());
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(10L);
        assertThat(fortuneBillRepo.getById(orderBillId).getTradeTime()).isEqualTo(orderEntryInitialTime);

        // 单据分录作废（移入回收站 recycle_bin=1）与恢复（移出回收站 recycle_bin=0）
        financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(fx.bookId())
                .orderId(orderId)
                .billId(orderBillId)
                .operation(FinanceOrderEntryMutation.Operation.VOID)
                .requestId(UUID.randomUUID().toString())
                .build());
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(11L);
        assertThat(fortuneBillRepo.getById(orderBillId).getRecycleBin()).isTrue();

        financeOrderRequestService.mutateEntry(FinanceOrderEntryMutation.builder()
                .bookId(fx.bookId())
                .orderId(orderId)
                .billId(orderBillId)
                .operation(FinanceOrderEntryMutation.Operation.RESTORE)
                .requestId(UUID.randomUUID().toString())
                .build());
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(12L);
        assertThat(fortuneBillRepo.getById(orderBillId).getRecycleBin()).isFalse();

        // [写路径 9] Excel 无日期批量导入（空 tradeTime 自动补齐默认整秒，bill_revision 12 -> 13）
        byte[] excelBytes = buildImportWorkbookWithBlankTradeTime("无日期导入午餐", "餐饮:18.80");
        MockMultipartFile importFile = new MockMultipartFile(
                "file", "import-no-time.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excelBytes);
        MvcResult importMvcRes = mockMvc.perform(multipart("/fortune/bill/{bookId}/import", fx.bookId())
                        .file(importFile))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode importJson = parseJson(importMvcRes);
        assertThat(importJson.get("code").asInt()).isZero();
        long importedBillId = importJson.get("data").get("billIdList").get(0).asLong();
        FortuneBillEntity importedBill = fortuneBillRepo.getById(importedBillId);
        assertThat(importedBill.getTradeTime()).isNotNull();
        assertThat(importedBill.getTradeTime().getNano()).isZero();
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(13L);

        // [写路径 10a] 周期记账执行器入账（bill_revision 13 -> 14）
        FortuneBillAddCommand ruleBillTemplate = new FortuneBillAddCommand();
        ruleBillTemplate.setBookId(fx.bookId());
        ruleBillTemplate.setTitle("每月宽带扣费");
        ruleBillTemplate.setAccountId(fx.cnyAccountId());
        ruleBillTemplate.setBillType(BillTypeEnum.EXPENSE.getValue());
        ruleBillTemplate.setCategoryAmountPair(List.of(new CategoryAmountDTO(fx.expenseCategoryId(), new BigDecimal("99.00"))));
        ruleBillTemplate.setConfirm(Boolean.TRUE);
        ruleBillTemplate.setInclude(Boolean.TRUE);

        com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity ruleEntity =
                new com.fortuneboot.domain.entity.fortune.FortuneRecurringBillRuleEntity();
        ruleEntity.setBookId(fx.bookId());
        ruleEntity.setRuleName("宽带周期规则");
        ruleEntity.setCronExpression("0 0 8 1 * ?");
        ruleEntity.setEnable(Boolean.TRUE);
        ruleEntity.setBillRequest(JacksonUtil.to(ruleBillTemplate));
        ruleEntity.setStartDate(LocalDate.now(serverZone).minusDays(5));
        ruleEntity.setExecutedCount(0L);
        recurringBillRuleRepo.save(ruleEntity);

        Long recurringBillId = recurringBillExecutor.executeRecurringBill(
                ruleEntity.getRuleId(), LocalDateTime.now(serverZone).withNano(0));
        assertThat(recurringBillId).isNotNull();
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(14L);

        // [写路径 10b] 软删除流水（bill_revision 14 -> 15）
        mockMvc.perform(delete("/fortune/bill/{bookId}/{billId}/remove", fx.bookId(), noTimeBillId))
                .andExpect(status().isOk());
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(15L);

        // 并发/交错读写单一快照防撕裂验证：写线程连续新增 15 笔账单，读线程高频调用 getPage，断言 total 与 bookRevision 恒满足不变量
        long baseRevision = fortuneBookRepo.getBillRevision(fx.bookId());
        FortuneBillQuery snapQuery = new FortuneBillQuery();
        snapQuery.setBookId(fx.bookId());
        snapQuery.setPageSize(100);
        long baseTotal = fortuneBillService.getPage(snapQuery).getTotal();

        AtomicBoolean writerDone = new AtomicBoolean(false);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            Future<?> writerFuture = pool.submit(() -> {
                authenticateAdmin();
                try {
                    for (int i = 0; i < 15; i++) {
                        addExpense(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                                "并发快照写入-" + i, "1.00", LocalDateTime.of(2026, 7, 1, 10, 0, i));
                    }
                } finally {
                    writerDone.set(true);
                    SecurityContextHolder.clearContext();
                }
            });

            Callable<Integer> readerTask = () -> {
                authenticateAdmin();
                int checks = 0;
                try {
                    while (!writerDone.get() || checks < 15) {
                        FortuneBillQuery q = new FortuneBillQuery();
                        q.setBookId(fx.bookId());
                        q.setPageSize(100);
                        PageDTO<FortuneBillBo> snap = fortuneBillService.getPage(q);
                        long expectedTotalForRevision = baseTotal + (snap.getBookRevision() - baseRevision);
                        assertThat(snap.getTotal())
                                .as("单一快照内 total(%s) 必须与 bookRevision(%s) 严格代数对齐（拒绝旧行配新水位撕裂）",
                                        snap.getTotal(), snap.getBookRevision())
                                .isEqualTo(expectedTotalForRevision);
                        assertThat(snap.getRows()).hasSize((int) expectedTotalForRevision);
                        checks++;
                    }
                    return checks;
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };

            Future<Integer> r1 = pool.submit(readerTask);
            Future<Integer> r2 = pool.submit(readerTask);
            writerFuture.get(15, TimeUnit.SECONDS);
            assertThat(r1.get(15, TimeUnit.SECONDS)).isGreaterThanOrEqualTo(15);
            assertThat(r2.get(15, TimeUnit.SECONDS)).isGreaterThanOrEqualTo(15);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("G-M0-03-4：M0-S7 双部 SHA-256 摘要幂等、三态响应头（ACTIVE/RECYCLED/DELETED）、28016 冲突、并发重放与 >1000 条过期分批清理")
    void g_m0_03_4_twoPartIdempotencyThreeLifecycleHeadersConflict28016ConcurrencyAndBatchCleanup() throws Exception {
        LedgerFixture fx = createIsolatedLedger("M0P3-Idem-" + UUID.randomUUID().toString().substring(0, 6));

        // 1) requestId 边界校验：空白串、65 字符超长串返回 103；null 保持旧无幂等直通兼容
        String blankReqIdJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                "   ", "空白幂等ID", "10.00", null, List.of());
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add").file(jsonDataPart(blankReqIdJson)))
                .andReturn()).get("code").asInt()).isEqualTo(103);

        String overlongReqIdJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                "r".repeat(65), "超长幂等ID", "10.00", null, List.of());
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add").file(jsonDataPart(overlongReqIdJson)))
                .andReturn()).get("code").asInt()).isEqualTo(103);

        String nullReqIdJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                null, "旧版无requestId直通", "10.00", "2026-06-20 10:00:00", List.of());
        MvcResult legacyRes1 = mockMvc.perform(multipart("/fortune/bill/add").file(jsonDataPart(nullReqIdJson)))
                .andExpect(status().isOk()).andReturn();
        MvcResult legacyRes2 = mockMvc.perform(multipart("/fortune/bill/add").file(jsonDataPart(nullReqIdJson)))
                .andExpect(status().isOk()).andReturn();
        assertThat(parseJson(legacyRes1).get("data").asLong())
                .isNotEqualTo(parseJson(legacyRes2).get("data").asLong());
        assertThat(legacyRes1.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isNull();

        // 2) 携带 requestId + 未传 tradeTime + 多附件 Multipart 首次执行与跨秒原样重放（含标签顺序打乱容忍）
        BigDecimal balanceBefore = fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance();
        long revBefore = fortuneBookRepo.getBillRevision(fx.bookId());

        String addReqId = "req-add-m0s7-001";
        byte[] file1Bytes = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02};
        byte[] file2Bytes = "%PDF-1.4 sample invoice payload".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile attach1 = new MockMultipartFile("files", "receipt-1.png", MediaType.IMAGE_PNG_VALUE, file1Bytes);
        MockMultipartFile attach2 = new MockMultipartFile("files", "invoice-2.pdf", MediaType.APPLICATION_PDF_VALUE, file2Bytes);

        // 首次提交：tradeTime 为 null，tagIdList = [tagIdB, tagIdA]
        String firstAddJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                addReqId, "带双附件幂等支出", "66.50", null, List.of(fx.tagIdB(), fx.tagIdA()));
        MvcResult firstAddMvc = mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(firstAddJson))
                        .file(attach1)
                        .file(attach2))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstAddNode = parseJson(firstAddMvc);
        assertThat(firstAddNode.get("code").asInt()).isZero();
        long createdBillId = firstAddNode.get("data").asLong();
        assertThat(firstAddMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("false");
        assertThat(firstAddMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("ACTIVE");

        BigDecimal balanceAfterFirst = fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance();
        assertThat(balanceAfterFirst).isEqualByComparingTo(balanceBefore.subtract(new BigDecimal("66.50")));
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(revBefore + 1L);

        // 等待跨过整秒，确保服务端当前秒变化绝不影响未传 tradeTime 的原始入参摘要；同时交换标签顺序 [tagIdA, tagIdB]
        Thread.sleep(1100L);
        String replayAddJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                addReqId, "带双附件幂等支出", "66.5", null, List.of(fx.tagIdA(), fx.tagIdB()));
        MvcResult replayAddActiveMvc = mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(replayAddJson))
                        .file(attach1)
                        .file(attach2))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode replayAddActiveNode = parseJson(replayAddActiveMvc);
        assertThat(replayAddActiveNode.get("code").asInt()).isZero();
        assertThat(replayAddActiveNode.get("data").asLong()).isEqualTo(createdBillId);
        assertThat(replayAddActiveMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replayAddActiveMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("ACTIVE");
        assertThat(fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance()).isEqualByComparingTo(balanceAfterFirst);
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(revBefore + 1L);

        // 3) 双部摘要冲突反例（ADD 与 MODIFY 均严格返回 28016）
        // 3a. 相同 requestId 修改 1 分钱金额 -> 28016
        String oneCentDiffAddJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                addReqId, "带双附件幂等支出", "66.51", null, List.of(fx.tagIdA(), fx.tagIdB()));
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(oneCentDiffAddJson))
                        .file(attach1)
                        .file(attach2))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 3b. 相同 requestId 修改标签实质集合（删掉一个标签）-> 28016
        String tagSetDiffAddJson = buildExpenseJson(fx.bookId(), fx.cnyAccountId(), fx.expenseCategoryId(),
                addReqId, "带双附件幂等支出", "66.50", null, List.of(fx.tagIdA()));
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(tagSetDiffAddJson))
                        .file(attach1)
                        .file(attach2))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 3c. 相同 requestId 篡改附件中 1 个字节 -> 28016
        byte[] tamperedFile1Bytes = file1Bytes.clone();
        tamperedFile1Bytes[tamperedFile1Bytes.length - 1] ^= 0x01;
        MockMultipartFile tamperedAttach1 = new MockMultipartFile("files", "receipt-1.png", MediaType.IMAGE_PNG_VALUE, tamperedFile1Bytes);
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(replayAddJson))
                        .file(tamperedAttach1)
                        .file(attach2))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 3d. 相同 requestId 减少附件数量 -> 28016
        assertThat(parseJson(mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(replayAddJson))
                        .file(attach1))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 3e. 将 ADD 的 requestId 跨动作复用于 MODIFY -> 28016
        String crossActionModJson = buildModifyExpenseJson(createdBillId, fx.bookId(), fx.cnyAccountId(),
                fx.expenseCategoryId(), addReqId, "带双附件幂等支出", "66.50", List.of(fx.tagIdA(), fx.tagIdB()));
        assertThat(parseJson(mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(crossActionModJson))
                        .file(attach1)
                        .file(attach2))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 4) MODIFY 幂等首次执行、冲突 28016 与三态生命周期响应头（ACTIVE -> RECYCLED -> DELETED）全链路验证
        String modReqId = "req-mod-m0s7-001";
        String modJson = buildModifyExpenseJson(createdBillId, fx.bookId(), fx.cnyAccountId(),
                fx.expenseCategoryId(), modReqId, "幂等编辑后标题", "70.00", List.of(fx.tagIdA(), fx.tagIdB()));
        MvcResult firstModMvc = mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modJson))
                        .file(attach1))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parseJson(firstModMvc).get("code").asInt()).isZero();
        assertThat(parseJson(firstModMvc).get("data").isNull()).isTrue();
        assertThat(firstModMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("false");
        assertThat(firstModMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("ACTIVE");
        long revAfterMod = fortuneBookRepo.getBillRevision(fx.bookId());
        BigDecimal balanceAfterMod = fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance();
        assertThat(balanceAfterMod).isEqualByComparingTo(balanceBefore.subtract(new BigDecimal("70.00")));

        // MODIFY 冲突反例：改 1 分钱 & 改 1 字节附件 -> 28016
        String modOneCentDiff = buildModifyExpenseJson(createdBillId, fx.bookId(), fx.cnyAccountId(),
                fx.expenseCategoryId(), modReqId, "幂等编辑后标题", "70.01", List.of(fx.tagIdA(), fx.tagIdB()));
        assertThat(parseJson(mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modOneCentDiff))
                        .file(attach1))
                .andReturn()).get("code").asInt()).isEqualTo(28016);
        assertThat(parseJson(mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modJson))
                        .file(tamperedAttach1))
                .andReturn()).get("code").asInt()).isEqualTo(28016);

        // 将账单置入回收站（recycle_bin = 1）后重放 ADD 与 MODIFY -> 响应体 data 保持 Long / null，响应头返回 RECYCLED
        jdbcTemplate.update("UPDATE fortune_bill SET recycle_bin = 1 WHERE bill_id = ?", createdBillId);

        MvcResult replayAddRecycledMvc = mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(replayAddJson))
                        .file(attach1)
                        .file(attach2))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parseJson(replayAddRecycledMvc).get("code").asInt()).isZero();
        assertThat(parseJson(replayAddRecycledMvc).get("data").asLong()).isEqualTo(createdBillId);
        assertThat(replayAddRecycledMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replayAddRecycledMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("RECYCLED");

        MvcResult replayModRecycledMvc = mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modJson))
                        .file(attach1))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parseJson(replayModRecycledMvc).get("code").asInt()).isZero();
        assertThat(parseJson(replayModRecycledMvc).get("data").isNull()).isTrue();
        assertThat(replayModRecycledMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replayModRecycledMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("RECYCLED");

        // 恢复 recycle_bin = 0 后调用 /remove 软删除该账单，再次重放 ADD 与 MODIFY -> 响应头精准返回 DELETED
        jdbcTemplate.update("UPDATE fortune_bill SET recycle_bin = 0 WHERE bill_id = ?", createdBillId);
        mockMvc.perform(delete("/fortune/bill/{bookId}/{billId}/remove", fx.bookId(), createdBillId))
                .andExpect(status().isOk());
        long revAfterDelete = fortuneBookRepo.getBillRevision(fx.bookId());
        assertThat(revAfterDelete).isEqualTo(revAfterMod + 1L);

        MvcResult replayAddDeletedMvc = mockMvc.perform(multipart("/fortune/bill/add")
                        .file(jsonDataPart(replayAddJson))
                        .file(attach1)
                        .file(attach2))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parseJson(replayAddDeletedMvc).get("code").asInt()).isZero();
        assertThat(parseJson(replayAddDeletedMvc).get("data").asLong()).isEqualTo(createdBillId);
        assertThat(replayAddDeletedMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replayAddDeletedMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("DELETED");

        MvcResult replayModDeletedMvc = mockMvc.perform(multipartPut("/fortune/bill/modify")
                        .file(jsonDataPart(modJson))
                        .file(attach1))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parseJson(replayModDeletedMvc).get("code").asInt()).isZero();
        assertThat(parseJson(replayModDeletedMvc).get("data").isNull()).isTrue();
        assertThat(replayModDeletedMvc.getResponse().getHeader(FortuneBillService.HEADER_IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replayModDeletedMvc.getResponse().getHeader(FortuneBillService.HEADER_BILL_LIFECYCLE)).isEqualTo("DELETED");
        assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(revAfterDelete);

        // 5) 多线程并发同 requestId 竞态重放：只落库 1 笔账单、余额只扣 1 次、bill_revision 只增 1
        String raceReqId = "req-race-" + UUID.randomUUID().toString().substring(0, 12);
        BigDecimal balanceBeforeRace = fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance();
        long revBeforeRace = fortuneBookRepo.getBillRevision(fx.bookId());
        int threads = 6;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService racePool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Long>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(racePool.submit(() -> {
                    authenticateAdmin();
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
                        cmd.setBookId(fx.bookId());
                        cmd.setRequestId(raceReqId);
                        cmd.setTitle("并发同键幂等请求");
                        cmd.setAccountId(fx.cnyAccountId());
                        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
                        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(fx.expenseCategoryId(), new BigDecimal("15.00"))));
                        cmd.setConfirm(Boolean.TRUE);
                        cmd.setInclude(Boolean.TRUE);
                        return fortuneBillService.add(cmd);
                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            Set<Long> returnedIds = new HashSet<>();
            for (Future<Long> f : futures) {
                returnedIds.add(f.get(15, TimeUnit.SECONDS));
            }
            assertThat(returnedIds).hasSize(1);
            assertThat(fortuneAccountRepo.getById(fx.cnyAccountId()).getBalance())
                    .isEqualByComparingTo(balanceBeforeRace.subtract(new BigDecimal("15.00")));
            assertThat(fortuneBookRepo.getBillRevision(fx.bookId())).isEqualTo(revBeforeRace + 1L);
            Integer receiptRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM fortune_bill_request WHERE book_id = ? AND request_id = ?",
                    Integer.class, fx.bookId(), raceReqId);
            assertThat(receiptRows).isEqualTo(1);
        } finally {
            racePool.shutdownNow();
        }

        // 6) > 1000 条过期 fortune_bill_request 收据分批 LIMIT 1000 清理测试
        ZoneId serverZone = ZoneId.of(fortuneBootConfig.resolveEffectiveTimezone());
        LocalDateTime now = LocalDateTime.now(serverZone).withNano(0);
        String expiredCreated = DT_FMT.format(now.minusDays(95));
        String expiredAt = DT_FMT.format(now.minusDays(5));
        String activeCreated = DT_FMT.format(now);
        String activeExpiresAt = DT_FMT.format(now.plusDays(89));

        int expiredTotal = 2350;
        int activeSeedCount = 15;
        String batchTag = UUID.randomUUID().toString().substring(0, 8);
        List<Object[]> expiredBatchArgs = new ArrayList<>(expiredTotal);
        for (int i = 0; i < expiredTotal; i++) {
            expiredBatchArgs.add(new Object[]{
                    fx.bookId(), 1L, "exp-" + batchTag + "-" + i, "ADD",
                    "0".repeat(64), 1L, expiredCreated, expiredAt
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO fortune_bill_request
                    (book_id, user_id, request_id, action_type, payload_sha256, bill_id, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, expiredBatchArgs);

        List<Object[]> activeBatchArgs = new ArrayList<>(activeSeedCount);
        for (int i = 0; i < activeSeedCount; i++) {
            activeBatchArgs.add(new Object[]{
                    fx.bookId(), 1L, "act-" + batchTag + "-" + i, "ADD",
                    "f".repeat(64), 1L, activeCreated, activeExpiresAt
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO fortune_bill_request
                    (book_id, user_id, request_id, action_type, payload_sha256, bill_id, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, activeBatchArgs);

        int cleaned = cleanupScheduler.cleanupExpiredReceipts(now);
        assertThat(cleaned).isGreaterThanOrEqualTo(expiredTotal);

        Integer remainingExpired = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fortune_bill_request WHERE book_id = ? AND request_id LIKE ?",
                Integer.class, fx.bookId(), "exp-" + batchTag + "-%");
        Integer remainingActive = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fortune_bill_request WHERE book_id = ? AND request_id LIKE ?",
                Integer.class, fx.bookId(), "act-" + batchTag + "-%");
        assertThat(remainingExpired).isZero();
        assertThat(remainingActive).isEqualTo(activeSeedCount);
    }

    // ==================== 测试辅助方法 ====================

    private void verifyFullKeysetWalkByTime(Long bookId, int pageSize, boolean ascending, Set<Long> expectedIds) throws Exception {
        String direction = ascending ? "ascending" : "descending";
        List<Long> visitedIds = new ArrayList<>();
        String cursorTime = null;
        Long cursorId = null;
        LocalDateTime prevTime = null;
        Long prevBillId = null;

        while (true) {
            var req = get("/fortune/bill/getPage")
                    .param("bookId", String.valueOf(bookId))
                    .param("pageSize", String.valueOf(pageSize))
                    .param("orderColumn", "tradeTime")
                    .param("orderDirection", direction)
                    .param("paginationMode", "KEYSET");
            if (cursorTime != null) {
                req = req.param("cursorTradeTime", cursorTime)
                        .param("cursorBillId", String.valueOf(cursorId));
            }
            JsonNode pageData = getPageDataJson(mockMvc.perform(req).andExpect(status().isOk()).andReturn());
            assertThat(pageData.get("paginationMode").asText()).isEqualTo("KEYSET");
            assertThat(pageData.get("total").asLong()).isEqualTo(expectedIds.size());

            JsonNode rows = pageData.get("rows");
            if (rows.isEmpty()) {
                assertAllThreeCursorsNull(pageData);
                break;
            }
            for (JsonNode row : rows) {
                long id = row.get("billId").asLong();
                String rawTradeTime = row.get("tradeTime").asText();
                LocalDateTime rowTime = rawTradeTime.contains("T")
                        ? LocalDateTime.parse(rawTradeTime)
                        : LocalDateTime.parse(rawTradeTime, DT_FMT);
                assertThat(row.get("bookConvertedAmount").isNull()).isFalse();
                if (prevTime != null) {
                    int cmp = rowTime.compareTo(prevTime);
                    if (ascending) {
                        assertThat(cmp > 0 || (cmp == 0 && id > prevBillId)).isTrue();
                    } else {
                        assertThat(cmp < 0 || (cmp == 0 && id < prevBillId)).isTrue();
                    }
                }
                prevTime = rowTime;
                prevBillId = id;
                visitedIds.add(id);
            }
            assertThat(pageData.get("nextCursorAmount").isNull()).isTrue();
            cursorTime = pageData.get("nextCursorTradeTime").asText();
            cursorId = pageData.get("nextCursorBillId").asLong();
            assertThat(cursorTime).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
            assertThat(cursorId).isEqualTo(prevBillId);
        }

        assertThat(visitedIds).hasSize(expectedIds.size());
        assertThat(new HashSet<>(visitedIds)).isEqualTo(expectedIds);
    }

    private void verifyFullKeysetWalkByAmount(Long bookId, int pageSize, boolean ascending, Set<Long> expectedIds) throws Exception {
        String direction = ascending ? "ascending" : "descending";
        List<Long> visitedIds = new ArrayList<>();
        String cursorAmt = null;
        Long cursorId = null;
        BigDecimal prevAmt = null;
        Long prevBillId = null;

        while (true) {
            var req = get("/fortune/bill/getPage")
                    .param("bookId", String.valueOf(bookId))
                    .param("pageSize", String.valueOf(pageSize))
                    .param("orderColumn", "convertedAmount")
                    .param("orderDirection", direction)
                    .param("paginationMode", "KEYSET");
            if (cursorAmt != null) {
                req = req.param("cursorAmount", cursorAmt)
                        .param("cursorBillId", String.valueOf(cursorId));
            }
            JsonNode pageData = getPageDataJson(mockMvc.perform(req).andExpect(status().isOk()).andReturn());
            assertThat(pageData.get("paginationMode").asText()).isEqualTo("KEYSET");
            assertThat(pageData.get("total").asLong()).isEqualTo(expectedIds.size());

            JsonNode rows = pageData.get("rows");
            if (rows.isEmpty()) {
                assertAllThreeCursorsNull(pageData);
                break;
            }
            for (JsonNode row : rows) {
                long id = row.get("billId").asLong();
                BigDecimal rowAmt = new BigDecimal(row.get("bookConvertedAmount").asText());
                if (prevAmt != null) {
                    int cmp = rowAmt.compareTo(prevAmt);
                    if (ascending) {
                        assertThat(cmp > 0 || (cmp == 0 && id > prevBillId)).isTrue();
                    } else {
                        assertThat(cmp < 0 || (cmp == 0 && id < prevBillId)).isTrue();
                    }
                }
                prevAmt = rowAmt;
                prevBillId = id;
                visitedIds.add(id);
            }
            assertThat(pageData.get("nextCursorTradeTime").isNull()).isTrue();
            cursorAmt = pageData.get("nextCursorAmount").asText();
            cursorId = pageData.get("nextCursorBillId").asLong();
            assertThat(cursorAmt).isNotBlank();
            assertThat(cursorId).isEqualTo(prevBillId);
        }

        assertThat(visitedIds).hasSize(expectedIds.size());
        assertThat(new HashSet<>(visitedIds)).isEqualTo(expectedIds);
    }

    private void assertAllThreeCursorsNull(JsonNode pageData) {
        assertThat(pageData.has("nextCursorTradeTime") && pageData.get("nextCursorTradeTime").isNull()).isTrue();
        assertThat(pageData.has("nextCursorAmount") && pageData.get("nextCursorAmount").isNull()).isTrue();
        assertThat(pageData.has("nextCursorBillId") && pageData.get("nextCursorBillId").isNull()).isTrue();
    }

    private void assertGetPageReturns103(MvcResult result) {
        JsonNode root = parseJson(result);
        assertThat(root.get("code").asInt()).isEqualTo(103);
    }

    private JsonNode getPageDataJson(MvcResult result) {
        JsonNode root = parseJson(result);
        assertThat(root.get("code").asInt()).isZero();
        return root.get("data");
    }

    private JsonNode parseJson(MvcResult result) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JacksonUtil.readTree(body);
    }

    private MockMultipartFile jsonDataPart(String json) {
        return new MockMultipartFile("data", null, MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8));
    }

    private MockMultipartHttpServletRequestBuilder multipartPut(String urlTemplate, Object... uriVariables) {
        return multipart(HttpMethod.PUT, urlTemplate, uriVariables);
    }

    private byte[] buildImportWorkbookWithBlankTradeTime(String title, String categoryAmount) throws Exception {
        byte[] templateBytes = fortuneBillImportService.template();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(templateBytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            for (int r = sheet.getLastRowNum(); r > 0; r--) {
                Row existing = sheet.getRow(r);
                if (existing != null) {
                    sheet.removeRow(existing);
                }
            }
            Row dataRow = sheet.createRow(1);
            dataRow.createCell(0).setCellValue(title);
            // 故意留空第 1 列（交易时间），验证 M0-S4 导入空时间自动补齐
            dataRow.createCell(2).setCellValue("支出");
            dataRow.createCell(3).setCellValue("CNY现金");
            dataRow.createCell(7).setCellValue(categoryAmount);
            dataRow.createCell(11).setCellValue("是");
            dataRow.createCell(12).setCellValue("是");
            wb.write(out);
            return out.toByteArray();
        }
    }

    private String buildExpenseJson(Long bookId, Long accountId, Long categoryId, String requestId,
                                    String title, String amount, String tradeTime, List<Long> tagIds) {
        String reqIdPart = requestId == null ? "" : "\"requestId\":\"" + requestId + "\",";
        String timePart = tradeTime == null ? "" : "\"tradeTime\":\"" + tradeTime + "\",";
        return """
                {%s%s"bookId":%d,"title":"%s","accountId":%d,"billType":1,
                 "categoryAmountPair":[{"categoryId":%d,"amount":"%s"}],
                 "tagIdList":%s,"confirm":true,"include":true,"remark":""}
                """.formatted(reqIdPart, timePart, bookId, title, accountId, categoryId, amount, JacksonUtil.to(tagIds));
    }

    private String buildModifyExpenseJson(Long billId, Long bookId, Long accountId, Long categoryId,
                                          String requestId, String title, String amount, List<Long> tagIds) {
        return """
                {"billId":%d,"requestId":"%s","bookId":%d,"title":"%s","accountId":%d,"billType":1,
                 "categoryAmountPair":[{"categoryId":%d,"amount":"%s"}],
                 "tagIdList":%s,"confirm":true,"include":true,"remark":"编辑备注"}
                """.formatted(billId, requestId, bookId, title, accountId, categoryId, amount, JacksonUtil.to(tagIds));
    }

    private Long addExpense(Long bookId, Long accountId, Long categoryId, String title, String amount, LocalDateTime tradeTime) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setTitle(title);
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        cmd.setTradeTime(tradeTime);
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        return fortuneBillService.add(cmd);
    }

    private Long addIncome(Long bookId, Long accountId, Long categoryId, String title, String amount, LocalDateTime tradeTime) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setTitle(title);
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.INCOME.getValue());
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        cmd.setTradeTime(tradeTime);
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        return fortuneBillService.add(cmd);
    }

    private LedgerFixture createIsolatedLedger(String groupName) {
        FortuneGroupAddCommand groupCmd = new FortuneGroupAddCommand();
        groupCmd.setGroupName(groupName);
        groupCmd.setDefaultCurrency("CNY");
        groupCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(groupCmd, 1L);

        FortuneGroupVo createdGroup = fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> groupName.equals(g.getGroupName()))
                .findFirst()
                .orElseThrow();
        Long groupId = createdGroup.getGroupId();
        Long bookId = createdGroup.getDefaultBookId();
        createdGroupIds.add(groupId);
        createdBookIds.add(bookId);

        Long cnyAccountId = createAccount(groupId, "CNY现金", "CNY", new BigDecimal("10000.00"));
        Long usdAccountId = createAccount(groupId, "USD外币卡", "USD", new BigDecimal("2000.00"));
        Long eurAccountId = createAccount(groupId, "EUR欧元卡", "EUR", new BigDecimal("1000.00"));

        FortuneCategoryAddCommand expCatCmd = new FortuneCategoryAddCommand();
        expCatCmd.setBookId(bookId);
        expCatCmd.setCategoryName("餐饮");
        expCatCmd.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        expCatCmd.setParentId(-1L);
        expCatCmd.setEnable(Boolean.TRUE);
        FortuneCategoryModel expCat = fortuneCategoryService.add(expCatCmd);

        FortuneCategoryAddCommand incCatCmd = new FortuneCategoryAddCommand();
        incCatCmd.setBookId(bookId);
        incCatCmd.setCategoryName("薪资");
        incCatCmd.setCategoryType(CategoryTypeEnum.INCOME.getValue());
        incCatCmd.setParentId(-1L);
        incCatCmd.setEnable(Boolean.TRUE);
        FortuneCategoryModel incCat = fortuneCategoryService.add(incCatCmd);

        Long tagA = createTag(bookId, "日常标签A");
        Long tagB = createTag(bookId, "日常标签B");

        return new LedgerFixture(groupId, bookId, cnyAccountId, usdAccountId, eurAccountId,
                expCat.getCategoryId(), incCat.getCategoryId(), tagA, tagB);
    }

    private Long createAccount(Long groupId, String name, String currency, BigDecimal initialBalance) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode(currency);
        cmd.setBalance(initialBalance);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        fortuneAccountService.add(cmd);
        return fortuneAccountRepo.getEnableAccountList(groupId).stream()
                .filter(a -> name.equals(a.getAccountName()))
                .findFirst()
                .orElseThrow()
                .getAccountId();
    }

    private Long createTag(Long bookId, String tagName) {
        FortuneTagAddCommand tagCmd = new FortuneTagAddCommand();
        tagCmd.setBookId(bookId);
        tagCmd.setTagName(tagName);
        tagCmd.setParentId(-1L);
        tagCmd.setCanExpense(Boolean.TRUE);
        tagCmd.setCanIncome(Boolean.TRUE);
        tagCmd.setCanTransfer(Boolean.TRUE);
        tagCmd.setEnable(Boolean.TRUE);
        fortuneTagService.add(tagCmd);
        return fortuneTagRepo.list().stream()
                .filter(t -> bookId.equals(t.getBookId()) && tagName.equals(t.getTagName()))
                .map(FortuneTagEntity::getTagId)
                .findFirst()
                .orElseThrow();
    }

    private void authenticateAdmin() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }
}
