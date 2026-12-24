package com.fortuneboot.audit;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.dao.fortune.FortuneBillMapper;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneMemberAddCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.include.AccountIncludeVo;
import com.fortuneboot.domain.vo.fortune.include.BillCompareQuery;
import com.fortuneboot.domain.vo.fortune.include.BillCompareVo;
import com.fortuneboot.domain.vo.fortune.include.BillIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.BillRankQuery;
import com.fortuneboot.domain.vo.fortune.include.BillStatisticsVo;
import com.fortuneboot.domain.vo.fortune.include.BillTrendsQuery;
import com.fortuneboot.domain.vo.fortune.include.BillTypeDistributionVo;
import com.fortuneboot.domain.vo.fortune.include.CalendarHeatmapQuery;
import com.fortuneboot.domain.vo.fortune.include.CategoryIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.DashboardQuery;
import com.fortuneboot.domain.vo.fortune.include.DashboardVo;
import com.fortuneboot.domain.vo.fortune.include.FortuneBarVo;
import com.fortuneboot.domain.vo.fortune.include.FortuneLineVo;
import com.fortuneboot.domain.vo.fortune.include.FortunePieVo;
import com.fortuneboot.domain.vo.fortune.include.HeatmapVo;
import com.fortuneboot.domain.vo.fortune.include.IncomeExpenseCalendarQuery;
import com.fortuneboot.domain.vo.fortune.include.IncomeExpenseCalendarVo;
import com.fortuneboot.domain.vo.fortune.include.PayeeIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.TagIncludeQuery;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.domain.entity.fortune.FortuneMemberEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.repository.fortune.FortuneMemberRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneIncludeService;
import com.fortuneboot.service.fortune.FortuneMemberService;
import com.fortuneboot.service.fortune.FortunePayeeService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.migration.BookMigrationQuarantineRegistry;
import com.fortuneboot.service.fortune.migration.FortuneDatabaseBackupVerifier;
import com.fortuneboot.service.fortune.migration.FortuneM0S5LedgerMigrationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("G-M0-P2 自动化验收门禁：M0-S5 迁移隔离表、双库备份对账、59 处跨币种 SQL 防回退、策略对齐多币种回填与 T1~T8 时间归一化")
class FortuneM0P2MigrationAndFxGuardSqliteTest extends AbstractSqliteIntegrationTest {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private DataSource dataSource;

    @Autowired
    private FortuneBootConfig fortuneBootConfig;

    @Autowired
    private ApplicationScopeBo applicationScopeBo;

    @Autowired
    private FortuneDatabaseBackupVerifier backupVerifier;

    @Autowired
    private BookMigrationQuarantineRegistry quarantineRegistry;

    @Autowired
    private FortuneM0S5LedgerMigrationService migrationService;

    @Autowired
    private FortuneGroupService fortuneGroupService;

    @Autowired
    private FortuneAccountService fortuneAccountService;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneCategoryService fortuneCategoryService;

    @Autowired
    private FortuneTagService fortuneTagService;

    @Autowired
    private FortunePayeeService fortunePayeeService;

    @Autowired
    private FortuneMemberService fortuneMemberService;

    @Autowired
    private FortunePayeeRepo fortunePayeeRepo;

    @Autowired
    private FortuneMemberRepo fortuneMemberRepo;

    @Autowired
    private FortuneBillService fortuneBillService;

    @Autowired
    private FortuneBillRepo fortuneBillRepo;

    @Autowired
    private FortuneBillMapper fortuneBillMapper;

    @Autowired
    private FortuneIncludeService fortuneIncludeService;

    @BeforeEach
    void setUp() {
        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("1. Flyway V1.8.2.1 隔离表结构与唯一索引契约校验")
    void contract1_quarantineTableSchemaAndUniqueIndexEnforced() throws SQLException {
        Set<String> columns = new HashSet<>();
        Set<String> indexes = new HashSet<>();
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("PRAGMA table_info('fortune_migration_quarantine')")) {
                while (rs.next()) {
                    columns.add(rs.getString("name"));
                }
            }
            try (ResultSet rs = stmt.executeQuery("PRAGMA index_list('fortune_migration_quarantine')")) {
                while (rs.next()) {
                    indexes.add(rs.getString("name"));
                }
            }

            assertThat(columns).containsExactlyInAnyOrder(
                    "quarantine_id", "source_table", "record_pk", "book_id",
                    "column_name", "raw_value", "reason_code", "resolved",
                    "create_time", "update_time"
            );
            assertThat(indexes).contains(
                    "uk_fortune_migration_quarantine_target",
                    "idx_fortune_migration_quarantine_book_open"
            );

            // 验证唯一索引 (source_table, record_pk, column_name, reason_code) 真实拦截重复脏写
            long probePk = -999001L;
            try {
                stmt.executeUpdate("INSERT INTO fortune_migration_quarantine "
                        + "(source_table, record_pk, book_id, column_name, raw_value, reason_code, resolved) "
                        + "VALUES ('fortune_bill', " + probePk + ", null, 'trade_time', 'bad-1', 'UNPARSEABLE_DATETIME', 0)");
                assertThatThrownBy(() -> stmt.executeUpdate("INSERT INTO fortune_migration_quarantine "
                        + "(source_table, record_pk, book_id, column_name, raw_value, reason_code, resolved) "
                        + "VALUES ('fortune_bill', " + probePk + ", null, 'trade_time', 'bad-2', 'UNPARSEABLE_DATETIME', 0)"))
                        .isInstanceOf(SQLException.class);
            } finally {
                stmt.executeUpdate("DELETE FROM fortune_migration_quarantine WHERE record_pk = " + probePk);
            }
        }
    }

    @Test
    @DisplayName("2. 全仓跨币种统计 SQL 静态防回退扫描：零裸 COALESCE(book_converted_amount) 与零无条件 ELSE cr.amount")
    void contract3_staticScanEnsuresZeroBareCoalesceOrRawCategoryFallback() throws IOException {
        Path repoRoot = resolveRepoRoot();
        Path mapperJavaPath = repoRoot.resolve("fortuneboot-dao/src/main/java/com/fortuneboot/dao/fortune/FortuneBillMapper.java");
        Path mapperXmlPath = repoRoot.resolve("fortuneboot-dao/src/main/resources/mapper/fortune/FortuneBillMapper.xml");

        assertThat(mapperJavaPath).exists();
        assertThat(mapperXmlPath).exists();

        String javaSource = Files.readString(mapperJavaPath, StandardCharsets.UTF_8);
        String xmlSource = Files.readString(mapperXmlPath, StandardCharsets.UTF_8);

        // 剥离注释后扫描，防止任何未受币种一致性保护的裸 COALESCE(*book_converted_amount, ...) 回退残留
        String javaNoComments = javaSource.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
        String xmlNoComments = xmlSource.replaceAll("(?s)<!--.*?-->", "");

        Pattern forbiddenBareCoalesce = Pattern.compile(
                "COALESCE\\s*\\(\\s*(?:b\\.|bill\\.)?book_converted_amount\\b",
                Pattern.CASE_INSENSITIVE);
        assertThat(forbiddenBareCoalesce.matcher(javaNoComments).find())
                .as("FortuneBillMapper.java 不得残留裸 COALESCE(bill.book_converted_amount, ...) 原币回退")
                .isFalse();
        assertThat(forbiddenBareCoalesce.matcher(xmlNoComments).find())
                .as("FortuneBillMapper.xml 不得残留裸 COALESCE([b.]book_converted_amount, ...) 原币回退")
                .isFalse();

        Pattern forbiddenElseCrAmount = Pattern.compile("ELSE\\s+cr\\.amount\\b", Pattern.CASE_INSENSITIVE);
        assertThat(forbiddenElseCrAmount.matcher(xmlNoComments).find())
                .as("FortuneBillMapper.xml getCategoryInclude 不得存在无条件 ELSE cr.amount 原币分类分摊回退")
                .isFalse();

        assertThat(javaNoComments).contains("UPPER(TRIM(fa_fx.currency_code)) = UPPER(TRIM(fb_fx.default_currency))");
        assertThat(xmlNoComments).contains("<sql id=\"safeBookConvertedAmountB\">");
        assertThat(xmlNoComments).contains("WHEN fb.book_converted_amount IS NULL THEN NULL");
    }

    @Test
    @DisplayName("3. M0-S5 双库物理备份与恢复对账：SQLite VACUUM INTO + integrity_check + foreign_key_check + SHA-256 摘要校验")
    void contract2_sqliteOnlineBackupAndDigestReconciliation(@TempDir Path tempDir) throws Exception {
        FortuneGroupVo group = createGroup("M0P2备份对账组-" + System.nanoTime(), "CNY");
        Long bookId = group.getDefaultBookId();
        Long accountId = createAccount(group.getGroupId(), "备份测试账户", "CNY", new BigDecimal("1000.00"));
        insertRawBill(bookId, accountId, null, BillTypeEnum.EXPENSE.getValue(),
                "备份流水-1", "2026-06-01 10:00:00",
                new BigDecimal("88.50"), new BigDecimal("88.50"), new BigDecimal("88.50"));

        // 预先放置旧残留临时文件，验证 backupAndVerifySqlite 自动安全清理并成功生成新快照
        Path backupFile = tempDir.resolve("backup").resolve("fortuneboot-pre-upgrade.db");
        Files.createDirectories(backupFile.getParent());
        Files.writeString(backupFile, "stale-placeholder", StandardCharsets.UTF_8);

        FortuneDatabaseBackupVerifier.SqliteBackupVerificationResult result =
                backupVerifier.backupAndVerifySqlite(backupFile);

        assertThat(result.backupFile()).exists();
        assertThat(Files.size(result.backupFile())).isGreaterThan(1024L);
        assertThat(result.integrityCheckResult()).isEqualToIgnoringCase("ok");
        assertThat(result.foreignKeyViolationCount()).isZero();
        assertThat(result.sourceDigest().sha256Hex()).matches("^[0-9a-f]{64}$");
        assertThat(result.backupDigest()).isEqualTo(result.sourceDigest());

        FortuneDatabaseBackupVerifier.LedgerSnapshotDigest liveDigest = backupVerifier.captureLedgerSnapshotDigest();
        backupVerifier.verifyRestoredDigestEquals(result.sourceDigest(), liveDigest);

        // 反向断言：任意篡改金额或摘要必须立即触发对账失败异常
        FortuneDatabaseBackupVerifier.LedgerSnapshotDigest tampered = new FortuneDatabaseBackupVerifier.LedgerSnapshotDigest(
                liveDigest.activeBookCount(),
                liveDigest.activeAccountCount(),
                liveDigest.totalAccountBalance(),
                liveDigest.activeBillCount(),
                liveDigest.totalBillAmount().add(new BigDecimal("0.01")),
                liveDigest.nonNullBookConvertedCount(),
                liveDigest.totalBookConvertedAmount(),
                liveDigest.sha256Hex()
        );
        assertThatThrownBy(() -> backupVerifier.verifyRestoredDigestEquals(liveDigest, tampered))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("totalBillAmount");
    }

    @Test
    @DisplayName("4. 多币种 5 场景回填、全统计接口跨币种原币防穿透、隔离状态透出与汇率补齐自愈闭环")
    void contract3_4_5_multiCurrencyFiveScenariosIsolationAndSelfHealing() throws Exception {
        List<CurrencyTemplateBo> originalRates = applicationScopeBo.getCurrencyTemplateBoList();
        Long xtsCurrencyRowId = null;
        try {
            // 固定测试汇率表：1 USD = 7.20 CNY（无 XTS 汇率）
            List<CurrencyTemplateBo> deterministicRates = new ArrayList<>();
            deterministicRates.add(new CurrencyTemplateBo(1L, "USD", new BigDecimal("1.00")));
            deterministicRates.add(new CurrencyTemplateBo(2L, "CNY", new BigDecimal("7.20")));
            deterministicRates.add(new CurrencyTemplateBo(3L, "EUR", new BigDecimal("0.90")));
            applicationScopeBo.setCurrencyTemplateBoList(deterministicRates);

            FortuneGroupVo group = createGroup("M0P2多币种防穿透组-" + System.nanoTime(), "CNY");
            Long groupId = group.getGroupId();
            Long bookId = group.getDefaultBookId();

            FortuneCategoryModel sharedExpCat = createCategory(bookId, "综合消费", CategoryTypeEnum.EXPENSE.getValue());
            FortuneCategoryModel isolatedOnlyCat = createCategory(bookId, "海外稀缺币种专属分类", CategoryTypeEnum.EXPENSE.getValue());
            FortuneTagModel expTag = createTag(bookId, "跨境差旅");
            FortunePayeeEntity expPayee = createPayee(bookId, "国际商户");
            FortuneMemberEntity expMember = createMember(bookId, "主理人");

            Long cnyAccountId = createAccount(groupId, "人民币主卡", "CNY", new BigDecimal("5000.00"));
            Long usdAccountId = createAccount(groupId, "美元信用卡", "USD", new BigDecimal("1000.00"));
            // 原生 SQL 构造历史遗留无汇率外币账户 XTS（绕过新接口白名单拦截以模拟存量升级库）
            Long xtsAccountId = insertRawAccount(groupId, "历史XTS外币账户", "XTS", new BigDecimal("800.00"));

            LocalDate today = LocalDate.now();
            String tradeTimeStr = DT_FMT.format(today.atTime(12, 0, 0));

            // 场景 1：无账户流水（account_id = NULL, amount = 50.00, 折算列双 NULL）-> 对齐 AbstractBillStrategy 回填 50.00
            long bill1NoAcc = insertRawBill(bookId, null, null, BillTypeEnum.EXPENSE.getValue(),
                    "场景1-无账户现金支出", tradeTimeStr,
                    new BigDecimal("50.00"), null, null, expPayee.getPayeeId());
            attachRelations(bill1NoAcc, sharedExpCat.getCategoryId(), new BigDecimal("50.00"),
                    expTag.getTagId(), expMember.getMemberId());

            // 场景 2：同币种 CNY 账户支出（amount = 200.00, book_converted_amount = NULL）-> 回填 200.00
            long bill2Cny = insertRawBill(bookId, cnyAccountId, null, BillTypeEnum.EXPENSE.getValue(),
                    "场景2-同币种人民币支出", tradeTimeStr,
                    new BigDecimal("200.00"), null, null, expPayee.getPayeeId());
            attachRelations(bill2Cny, sharedExpCat.getCategoryId(), new BigDecimal("200.00"),
                    expTag.getTagId(), expMember.getMemberId());

            // 场景 3：有汇率 USD 账户支出（1 USD = 7.20 CNY, amount = 10.00），模拟 V1.8.1 盲拷贝遗留 converted_amount=NULL, book_converted_amount=10.00 -> 纠偏为 72.00
            long bill3UsdV181Dirty = insertRawBill(bookId, usdAccountId, null, BillTypeEnum.EXPENSE.getValue(),
                    "场景3-USD历史V181盲拷贝支出", tradeTimeStr,
                    new BigDecimal("10.00"), null, new BigDecimal("10.00"), expPayee.getPayeeId());
            attachRelations(bill3UsdV181Dirty, sharedExpCat.getCategoryId(), new BigDecimal("10.00"),
                    expTag.getTagId(), expMember.getMemberId());

            // 场景 4：无汇率 XTS 外币账户支出（amount = 100.00，模拟 V1.8.1 盲拷贝或空值，同时挂接分类分摊 cr.amount = 100.00）
            // 另设单笔原币 100.00 + 独立分类/共享分类分摊（50 + 50 = 100），验证共享分类不混入 50 XTS、独立分类不产出 null 饼图分片
            long bill4XtsNoRate = insertRawBill(bookId, xtsAccountId, null, BillTypeEnum.EXPENSE.getValue(),
                    "场景4-无汇率XTS外币支出", tradeTimeStr,
                    new BigDecimal("100.00"), null, new BigDecimal("100.00"), expPayee.getPayeeId());
            insertCategoryRelation(bill4XtsNoRate, sharedExpCat.getCategoryId(), new BigDecimal("60.00"));
            insertCategoryRelation(bill4XtsNoRate, isolatedOnlyCat.getCategoryId(), new BigDecimal("40.00"));
            insertTagRelation(bill4XtsNoRate, expTag.getTagId());
            insertMemberRelation(bill4XtsNoRate, expMember.getMemberId());

            // 额外创建独立账本验证：
            // (a) 历史合法锁定汇率快照（converted_amount=68.50, book_converted_amount=68.50）绝不被覆盖；
            // (b) 跨币种转账（USD -> CNY / XTS -> USD）与无账户转账策略对齐回填。
            FortuneGroupVo auxGroup = createGroup("M0P2快照保护与转账对账组-" + System.nanoTime(), "CNY");
            Long auxBookId = auxGroup.getDefaultBookId();
            Long auxUsdAccId = createAccount(auxGroup.getGroupId(), "辅助USD户", "USD", new BigDecimal("500.00"));
            Long auxCnyAccId = createAccount(auxGroup.getGroupId(), "辅助CNY户", "CNY", new BigDecimal("500.00"));
            long lockedSnapshotBill = insertRawBill(auxBookId, auxUsdAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "历史锁定汇率快照", tradeTimeStr,
                    new BigDecimal("10.00"), new BigDecimal("68.50"), new BigDecimal("68.50"));
            long transferUsdToCny = insertRawBill(auxBookId, auxUsdAccId, auxCnyAccId, BillTypeEnum.TRANSFER.getValue(),
                    "USD转CNY转账回填", tradeTimeStr,
                    new BigDecimal("10.00"), null, null);

            // 执行 M0-S5 迁移对账
            migrationService.reconcileAll();

            // 核验落库列状态
            assertBillAmounts(bill1NoAcc, "50.00", "50.00");
            assertBillAmounts(bill2Cny, "200.00", "200.00");
            assertBillAmounts(bill3UsdV181Dirty, "72.00", "72.00");
            assertBillAmounts(bill4XtsNoRate, null, null);
            assertBillAmounts(lockedSnapshotBill, "68.50", "68.50");
            assertBillAmounts(transferUsdToCny, "72.00", "72.00");

            // 核验隔离表记录：bill4XtsNoRate 处于 MISSING_FX_RATE & resolved = 0
            assertQuarantineState("fortune_bill", bill4XtsNoRate, "book_converted_amount",
                    BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE, 0);
            assertThat(quarantineRegistry.getFxQuarantinedCount(bookId)).isEqualTo(1);

            // 核验全部统计接口：总支出严格等于 50 + 200 + 72 = 322.00，绝不混入 100.00 XTS 原币！
            BigDecimal expectedIsolatedTotal = new BigDecimal("322.00");

            // (1) FortuneBillService.getBillStatistics
            FortuneBillQuery statQuery = new FortuneBillQuery();
            statQuery.setBookId(bookId);
            BillStatisticsVo billStats = fortuneBillService.getBillStatistics(statQuery);
            assertThat(billStats.getExpense()).isEqualByComparingTo(expectedIsolatedTotal);
            assertThat(billStats.getFxQuarantinedCount()).isEqualTo(1);
            assertThat(billStats.getConversionIncomplete()).isTrue();

            // (2) FortuneIncludeService.getDashboard
            DashboardQuery dashQuery = new DashboardQuery();
            dashQuery.setBookId(bookId);
            dashQuery.setPeriodType(3);
            dashQuery.setStartDate(today.minusDays(1));
            dashQuery.setEndDate(today);
            DashboardVo dashboard = fortuneIncludeService.getDashboard(dashQuery);
            assertThat(dashboard.getPeriod().getExpense()).isEqualByComparingTo(expectedIsolatedTotal);
            assertThat(dashboard.getFxQuarantinedCount()).isEqualTo(1);
            assertThat(dashboard.getConversionIncomplete()).isTrue();
            assertThat(dashboard.getPeriod().getFxQuarantinedCount()).isEqualTo(1);
            assertThat(dashboard.getPeriod().getConversionIncomplete()).isTrue();
            assertThat(dashboard.getMaxSingleExpense()).isEqualByComparingTo("200.00");

            // (3) getCategoryInclude（分类饼图：共享分类仅含 50 + 200 + 72 = 322.00，纯隔离分类不产出 null 分片）
            CategoryIncludeQuery catQuery = new CategoryIncludeQuery();
            catQuery.setBookId(bookId);
            catQuery.setStartDate(today.minusDays(1));
            catQuery.setEndDate(today);
            List<FortunePieVo> catPies = fortuneBillService.getCategoryExpense(catQuery);
            assertThat(catPies).hasSize(1);
            assertThat(catPies.get(0).getName()).isEqualTo("综合消费");
            assertThat(catPies.get(0).getValue()).isEqualByComparingTo(expectedIsolatedTotal);

            // (4) getBillTrends
            BillTrendsQuery trendsQuery = new BillTrendsQuery();
            trendsQuery.setBookId(bookId);
            trendsQuery.setBillType(BillTypeEnum.EXPENSE.getValue());
            trendsQuery.setTimeGranularity(1);
            trendsQuery.setTimePoint(today.atTime(23, 59, 59));
            List<FortuneLineVo> trends = fortuneBillService.getExpenseTrends(trendsQuery);
            BigDecimal trendsSum = trends.stream().map(FortuneLineVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(trendsSum).isEqualByComparingTo(expectedIsolatedTotal);

            // (5) getDateInclude / getTagExpense / getPayeeExpense / getMemberInclude / getAccountInclude
            BillIncludeQuery incQuery = new BillIncludeQuery();
            incQuery.setBookId(bookId);
            incQuery.setBillType(BillTypeEnum.EXPENSE.getValue());
            incQuery.setStartDate(today.minusDays(1));
            incQuery.setEndDate(today);
            incQuery.setInclude(Boolean.TRUE);

            BigDecimal dateSum = fortuneIncludeService.getDateInclude(incQuery).stream()
                    .map(FortuneLineVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(dateSum).isEqualByComparingTo(expectedIsolatedTotal);

            TagIncludeQuery tagQuery = new TagIncludeQuery();
            tagQuery.setBookId(bookId);
            tagQuery.setStartDate(today.minusDays(1));
            tagQuery.setEndDate(today);
            BigDecimal tagSum = fortuneBillService.getTagExpense(tagQuery).stream()
                    .map(FortuneBarVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(tagSum).isEqualByComparingTo(expectedIsolatedTotal);

            PayeeIncludeQuery payeeQuery = new PayeeIncludeQuery();
            payeeQuery.setBookId(bookId);
            payeeQuery.setStartDate(today.minusDays(1));
            payeeQuery.setEndDate(today);
            BigDecimal payeeSum = fortuneBillService.getPayeeExpense(payeeQuery).stream()
                    .map(FortunePieVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(payeeSum).isEqualByComparingTo(expectedIsolatedTotal);

            BigDecimal memberSum = fortuneIncludeService.getMemberInclude(incQuery).stream()
                    .map(FortuneBarVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(memberSum).isEqualByComparingTo(expectedIsolatedTotal);

            // getAccountInclude 仅 INNER JOIN 有账户的流水（同币种 200 + USD 折算 72 = 272.00；XTS 账户隔离金额为 0）
            BigDecimal accountSum = fortuneIncludeService.getAccountInclude(incQuery).stream()
                    .map(AccountIncludeVo::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(accountSum).isEqualByComparingTo("272.00");

            // (6) getBillCompare / getIncomeExpenseCalendar / getCalendarHeatmap / getBillTypeDistribution / getBillStatisticsByIncludeQuery
            BillCompareQuery compareQuery = new BillCompareQuery();
            compareQuery.setBookId(bookId);
            compareQuery.setCompareType(1);
            compareQuery.setStartDate(today.withDayOfMonth(1));
            compareQuery.setEndDate(today);
            BigDecimal compareExpSum = fortuneIncludeService.getBillCompare(compareQuery).stream()
                    .map(BillCompareVo::getExpense).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(compareExpSum).isEqualByComparingTo(expectedIsolatedTotal);

            IncomeExpenseCalendarQuery calQuery = new IncomeExpenseCalendarQuery();
            calQuery.setBookId(bookId);
            calQuery.setGranularity(1);
            calQuery.setYear(today.getYear());
            calQuery.setMonth(today.getMonthValue());
            IncomeExpenseCalendarVo calVo = fortuneIncludeService.getIncomeExpenseCalendar(calQuery);
            BigDecimal calExpSum = calVo.getItems().stream()
                    .map(i -> i.getExpense()).reduce(BigDecimal.ZERO, BigDecimal::add);
            int calExpCnt = calVo.getItems().stream().mapToInt(i -> i.getExpenseCount()).sum();
            assertThat(calExpSum).isEqualByComparingTo(expectedIsolatedTotal);
            assertThat(calExpCnt).isEqualTo(3);

            CalendarHeatmapQuery heatQuery = new CalendarHeatmapQuery();
            heatQuery.setBookId(bookId);
            heatQuery.setYear(today.getYear());
            heatQuery.setBillType(BillTypeEnum.EXPENSE.getValue());
            BigDecimal heatSum = fortuneIncludeService.getCalendarHeatmap(heatQuery).stream()
                    .map(HeatmapVo::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(heatSum).isEqualByComparingTo(expectedIsolatedTotal);

            BigDecimal distExp = fortuneIncludeService.getBillTypeDistribution(incQuery).stream()
                    .filter(d -> Objects.equals(d.getBillType(), BillTypeEnum.EXPENSE.getValue()))
                    .map(BillTypeDistributionVo::getValue)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(distExp).isEqualByComparingTo(expectedIsolatedTotal);

            BillStatisticsVo includeStats = fortuneBillRepo.getBillStatisticsByIncludeQuery(incQuery);
            assertThat(includeStats.getExpense()).isEqualByComparingTo(expectedIsolatedTotal);

            // (7) getBillRank 与 getMaxSingleExpense（排行榜不得出现被隔离的 XTS 账单或 null value）
            BillRankQuery rankQuery = new BillRankQuery();
            rankQuery.setBookId(bookId);
            rankQuery.setBillType(BillTypeEnum.EXPENSE.getValue());
            rankQuery.setStartDate(today.minusDays(1));
            rankQuery.setEndDate(today);
            rankQuery.setTopN(10);
            List<FortuneBarVo> ranks = fortuneIncludeService.getBillRank(rankQuery);
            assertThat(ranks).hasSize(3);
            assertThat(ranks).allSatisfy(r -> assertThat(r.getValue()).isNotNull());
            assertThat(ranks).extracting(FortuneBarVo::getName).doesNotContain("场景4-无汇率XTS外币支出");
            assertThat(fortuneBillRepo.getMaxSingleExpense(incQuery)).isEqualByComparingTo("200.00");

            // 场景 5：向 fortune_currency 表补充 XTS 汇率（1 USD = 3.60 XTS，即 1 XTS = 2.00 CNY，100 XTS = 200.00 CNY）并触发重跑自愈
            xtsCurrencyRowId = insertRawCurrencyRate("XTS", new BigDecimal("3.60"));
            FortuneM0S5LedgerMigrationService.ReconciliationSummary healSummary =
                    migrationService.reconcileQuarantinedFxBills();

            assertThat(healSummary.backfilledFxBills()).isGreaterThanOrEqualTo(1);
            assertThat(healSummary.resolvedFxQuarantines()).isEqualTo(1);
            assertBillAmounts(bill4XtsNoRate, "200.00", "200.00");
            assertQuarantineState("fortune_bill", bill4XtsNoRate, "book_converted_amount",
                    BookMigrationQuarantineRegistry.REASON_MISSING_FX_RATE, 1);
            assertThat(quarantineRegistry.getFxQuarantinedCount(bookId)).isZero();

            // 自愈后统计总额自动加上折算后的 200.00 CNY -> 322.00 + 200.00 = 522.00 CNY，且隔离标识归零
            BigDecimal expectedHealedTotal = new BigDecimal("522.00");
            BillStatisticsVo healedStats = fortuneBillService.getBillStatistics(statQuery);
            assertThat(healedStats.getExpense()).isEqualByComparingTo(expectedHealedTotal);
            assertThat(healedStats.getFxQuarantinedCount()).isZero();
            assertThat(healedStats.getConversionIncomplete()).isFalse();

            DashboardVo healedDashboard = fortuneIncludeService.getDashboard(dashQuery);
            assertThat(healedDashboard.getPeriod().getExpense()).isEqualByComparingTo(expectedHealedTotal);
            assertThat(healedDashboard.getFxQuarantinedCount()).isZero();
            assertThat(healedDashboard.getConversionIncomplete()).isFalse();

            List<FortunePieVo> healedCatPies = fortuneBillService.getCategoryExpense(catQuery);
            assertThat(healedCatPies).hasSize(2);
            BigDecimal healedCatSum = healedCatPies.stream()
                    .map(FortunePieVo::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            // 共享分类 322 + (60/100)*200 = 442.00；独立分类 (40/100)*200 = 80.00；总计 522.00
            assertThat(healedCatSum).isEqualByComparingTo(expectedHealedTotal);

            // 二次重跑完全幂等（0 新增回填、0 开放隔离）
            FortuneM0S5LedgerMigrationService.ReconciliationSummary secondRun = migrationService.reconcileAll();
            assertThat(secondRun.backfilledFxBills()).isZero();
            assertThat(quarantineRegistry.getFxQuarantinedCount(bookId)).isZero();
        } finally {
            applicationScopeBo.setCurrencyTemplateBoList(originalRates);
            if (xtsCurrencyRowId != null) {
                deleteRawCurrencyRate(xtsCurrencyRowId);
            }
        }
    }

    @Test
    @DisplayName("5. T1~T8 八类历史时间文本确定性归一化与非法时间值保留原值隔离契约")
    void contract4_t1ToT8DateTimeNormalizationAndBadValueQuarantine() throws Exception {
        String originalTz = fortuneBootConfig.getTimezone();
        try {
            fortuneBootConfig.setTimezone("Asia/Shanghai");

            FortuneGroupVo group = createGroup("M0P2时间归一化组-" + System.nanoTime(), "CNY");
            Long bookId = group.getDefaultBookId();
            Long cnyAccId = createAccount(group.getGroupId(), "时间测试账户", "CNY", new BigDecimal("1000.00"));

            // T1: 标准 yyyy-MM-dd HH:mm:ss（不写库）
            long idT1 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T1-标准格式", "2026-03-15 09:05:03",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T2: yyyy-MM-dd HH:mm -> 补 :00
            long idT2 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T2-缺秒格式", "2026-03-15 09:05",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T3: 无偏移 ISO 本地时间 yyyy-MM-dd'T'HH:mm:ss
            long idT3 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T3-ISO本地时间", "2026-03-15T14:20:35",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T4: 带 Z 偏移 ISO-8601 时间（UTC 16:30 -> Asia/Shanghai 次日 00:30:00）
            long idT4Utc = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T4-ISO带Z偏移", "2026-03-15T16:30:00Z",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T5: 斜杠分隔单双位日期时间 yyyy/M/d H:m:s
            long idT5 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T5-斜杠日期时间", "2026/3/5 8:7:6",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T6: 纯日期 yyyy/M/d -> 补 00:00:00
            long idT6 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T6-纯日期", "2026/3/15",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T7a: 10 位 Epoch 秒（1710000000 -> 2024-03-10 00:00:00 Asia/Shanghai）
            long idT7Sec = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T7a-10位秒级时间戳", "1710000000",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T7b: 13 位 Epoch 毫秒（1710003661789 -> 2024-03-10 01:01:01 Asia/Shanghai）
            long idT7Ms = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T7b-13位毫秒时间戳", "1710003661789",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // T8: 带首尾空白与微秒后缀
            long idT8 = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "T8-微秒与空白后缀", "  2026-03-15 09:05:03.123456  ",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));
            // 非法时间字符串：不得抛异常、不得篡改原值、幂等登记 UNPARSEABLE_DATETIME
            long idBad = insertRawBill(bookId, cnyAccId, null, BillTypeEnum.EXPENSE.getValue(),
                    "非法时间记录", "not-a-valid-time",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"));

            FortuneM0S5LedgerMigrationService.ReconciliationSummary firstRun = migrationService.reconcileAll();
            assertThat(firstRun.normalizedDateTimeCells()).isGreaterThanOrEqualTo(8);
            assertThat(firstRun.quarantinedDateTimeCells()).isGreaterThanOrEqualTo(1);

            assertThat(readRawBillTradeTime(idT1)).isEqualTo("2026-03-15 09:05:03");
            assertThat(readRawBillTradeTime(idT2)).isEqualTo("2026-03-15 09:05:00");
            assertThat(readRawBillTradeTime(idT3)).isEqualTo("2026-03-15 14:20:35");
            assertThat(readRawBillTradeTime(idT4Utc)).isEqualTo("2026-03-16 00:30:00");
            assertThat(readRawBillTradeTime(idT5)).isEqualTo("2026-03-05 08:07:06");
            assertThat(readRawBillTradeTime(idT6)).isEqualTo("2026-03-15 00:00:00");
            assertThat(readRawBillTradeTime(idT7Sec)).isEqualTo("2024-03-10 00:00:00");
            assertThat(readRawBillTradeTime(idT7Ms)).isEqualTo("2024-03-10 01:01:01");
            assertThat(readRawBillTradeTime(idT8)).isEqualTo("2026-03-15 09:05:03");

            // 非法值原样保留未破坏，且已写入隔离表
            assertThat(readRawBillTradeTime(idBad)).isEqualTo("not-a-valid-time");
            assertQuarantineState("fortune_bill", idBad, "trade_time",
                    BookMigrationQuarantineRegistry.REASON_UNPARSEABLE_DATETIME, 0);

            // 二次重跑：已归一化行不再重复写库，非法行在唯一键保护下幂等更新不翻倍
            FortuneM0S5LedgerMigrationService.ReconciliationSummary secondRun = migrationService.reconcileAll();
            assertThat(secondRun.normalizedDateTimeCells()).isZero();
            assertThat(countQuarantineRows("fortune_bill", idBad, "trade_time",
                    BookMigrationQuarantineRegistry.REASON_UNPARSEABLE_DATETIME)).isEqualTo(1);
        } finally {
            fortuneBootConfig.setTimezone(originalTz);
        }
    }

    private Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.exists(cwd.resolve("fortuneboot-dao"))) {
            return cwd;
        }
        if (cwd.getParent() != null && Files.exists(cwd.getParent().resolve("fortuneboot-dao"))) {
            return cwd.getParent();
        }
        throw new IllegalStateException("无法定位 FortuneBoot-Server 仓库根目录: " + cwd);
    }

    private FortuneGroupVo createGroup(String name, String currency) {
        FortuneGroupAddCommand cmd = new FortuneGroupAddCommand();
        cmd.setGroupName(name);
        cmd.setDefaultCurrency(currency);
        cmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(cmd, 1L);
        return fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> name.equals(g.getGroupName()))
                .findFirst()
                .orElseThrow();
    }

    private Long createAccount(Long groupId, String name, String currency, BigDecimal initialBalance) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode(currency);
        cmd.setInitialBalance(initialBalance);
        cmd.setBalance(initialBalance);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setSort(1);
        fortuneAccountService.add(cmd);
        return fortuneAccountRepo.lambdaQuery()
                .eq(com.fortuneboot.domain.entity.fortune.FortuneAccountEntity::getGroupId, groupId)
                .eq(com.fortuneboot.domain.entity.fortune.FortuneAccountEntity::getAccountName, name)
                .one()
                .getAccountId();
    }

    private FortuneCategoryModel createCategory(Long bookId, String name, Integer type) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type);
        cmd.setParentId(-1L);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        return fortuneCategoryService.add(cmd);
    }

    private FortuneTagModel createTag(Long bookId, String name) {
        FortuneTagAddCommand cmd = new FortuneTagAddCommand();
        cmd.setBookId(bookId);
        cmd.setTagName(name);
        cmd.setParentId(-1L);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransfer(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        return fortuneTagService.add(cmd);
    }

    private FortunePayeeEntity createPayee(Long bookId, String name) {
        FortunePayeeAddCommand cmd = new FortunePayeeAddCommand();
        cmd.setBookId(bookId);
        cmd.setPayeeName(name);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        fortunePayeeService.add(cmd);
        return fortunePayeeRepo.lambdaQuery()
                .eq(FortunePayeeEntity::getBookId, bookId)
                .eq(FortunePayeeEntity::getPayeeName, name)
                .one();
    }

    private FortuneMemberEntity createMember(Long bookId, String name) {
        FortuneMemberAddCommand cmd = new FortuneMemberAddCommand();
        cmd.setBookId(bookId);
        cmd.setMemberName(name);
        cmd.setEnable(Boolean.TRUE);
        cmd.setSort(1);
        fortuneMemberService.add(cmd);
        return fortuneMemberRepo.lambdaQuery()
                .eq(FortuneMemberEntity::getBookId, bookId)
                .eq(FortuneMemberEntity::getMemberName, name)
                .one();
    }

    private Long insertRawAccount(Long groupId, String name, String currencyCode, BigDecimal balance) throws SQLException {
        String sql = """
                INSERT INTO fortune_account
                    (account_name, balance, initial_balance, currency_code, account_type, group_id,
                     can_expense, can_income, can_transfer_out, can_transfer_in, enable, include, recycle_bin, remark, create_time, deleted)
                VALUES (?, ?, ?, ?, 1, ?, 1, 1, 1, 1, 1, 1, 0, '', '2026-01-01 00:00:00', 0)
                """;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setBigDecimal(2, balance);
            ps.setBigDecimal(3, balance);
            ps.setString(4, currencyCode);
            ps.setLong(5, groupId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                assertThat(keys.next()).isTrue();
                return keys.getLong(1);
            }
        }
    }

    private long insertRawBill(Long bookId,
                               Long accountId,
                               Long toAccountId,
                               int billType,
                               String title,
                               String tradeTime,
                               BigDecimal amount,
                               BigDecimal convertedAmount,
                               BigDecimal bookConvertedAmount) throws SQLException {
        return insertRawBill(bookId, accountId, toAccountId, billType, title, tradeTime,
                amount, convertedAmount, bookConvertedAmount, null);
    }

    private long insertRawBill(Long bookId,
                               Long accountId,
                               Long toAccountId,
                               int billType,
                               String title,
                               String tradeTime,
                               BigDecimal amount,
                               BigDecimal convertedAmount,
                               BigDecimal bookConvertedAmount,
                               Long payeeId) throws SQLException {
        String sql = """
                INSERT INTO fortune_bill
                    (book_id, account_id, to_account_id, payee_id, bill_type, title, trade_time,
                     amount, converted_amount, book_converted_amount, confirm, include, recycle_bin, remark, create_time, deleted)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 1, 0, '', '2026-01-01 00:00:00', 0)
                """;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, bookId);
            if (accountId != null) {
                ps.setLong(2, accountId);
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            if (toAccountId != null) {
                ps.setLong(3, toAccountId);
            } else {
                ps.setNull(3, Types.BIGINT);
            }
            if (payeeId != null) {
                ps.setLong(4, payeeId);
            } else {
                ps.setNull(4, Types.BIGINT);
            }
            ps.setInt(5, billType);
            ps.setString(6, title);
            ps.setString(7, tradeTime);
            ps.setBigDecimal(8, amount);
            if (convertedAmount != null) {
                ps.setBigDecimal(9, convertedAmount);
            } else {
                ps.setNull(9, Types.DECIMAL);
            }
            if (bookConvertedAmount != null) {
                ps.setBigDecimal(10, bookConvertedAmount);
            } else {
                ps.setNull(10, Types.DECIMAL);
            }
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                assertThat(keys.next()).isTrue();
                return keys.getLong(1);
            }
        }
    }

    private void attachRelations(long billId, Long categoryId, BigDecimal amount, Long tagId, Long memberId)
            throws SQLException {
        insertCategoryRelation(billId, categoryId, amount);
        insertTagRelation(billId, tagId);
        insertMemberRelation(billId, memberId);
    }

    private void insertCategoryRelation(long billId, Long categoryId, BigDecimal amount) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO fortune_category_relation (category_id, bill_id, amount, create_time, deleted) VALUES (?, ?, ?, '2026-01-01 00:00:00', 0)")) {
            ps.setLong(1, categoryId);
            ps.setLong(2, billId);
            ps.setBigDecimal(3, amount);
            ps.executeUpdate();
        }
    }

    private void insertTagRelation(long billId, Long tagId) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO fortune_tag_relation (tag_id, bill_id, create_time, deleted) VALUES (?, ?, '2026-01-01 00:00:00', 0)")) {
            ps.setLong(1, tagId);
            ps.setLong(2, billId);
            ps.executeUpdate();
        }
    }

    private void insertMemberRelation(long billId, Long memberId) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO fortune_member_relation (member_id, bill_id, create_time, deleted) VALUES (?, ?, '2026-01-01 00:00:00', 0)")) {
            ps.setLong(1, memberId);
            ps.setLong(2, billId);
            ps.executeUpdate();
        }
    }

    private Long insertRawCurrencyRate(String currencyName, BigDecimal rate) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO fortune_currency (currency_name, rate, create_time, deleted) VALUES (?, ?, '2026-01-01 00:00:00', 0)",
                     Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, currencyName);
            ps.setBigDecimal(2, rate);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                assertThat(keys.next()).isTrue();
                return keys.getLong(1);
            }
        }
    }

    private void deleteRawCurrencyRate(Long currencyId) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM fortune_currency WHERE currency_id = ?")) {
            ps.setLong(1, currencyId);
            ps.executeUpdate();
        }
    }

    private void assertBillAmounts(long billId, String expectedConverted, String expectedBookConverted)
            throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT converted_amount, book_converted_amount FROM fortune_bill WHERE bill_id = ?")) {
            ps.setLong(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                String convRaw = rs.getString(1);
                String bookConvRaw = rs.getString(2);
                if (expectedConverted == null) {
                    assertThat(convRaw).isNull();
                } else {
                    assertThat(new BigDecimal(convRaw)).isEqualByComparingTo(expectedConverted);
                }
                if (expectedBookConverted == null) {
                    assertThat(bookConvRaw).isNull();
                } else {
                    assertThat(new BigDecimal(bookConvRaw)).isEqualByComparingTo(expectedBookConverted);
                }
            }
        }
    }

    private String readRawBillTradeTime(long billId) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT trade_time FROM fortune_bill WHERE bill_id = ?")) {
            ps.setLong(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getString(1);
            }
        }
    }

    private void assertQuarantineState(String sourceTable,
                                       long recordPk,
                                       String columnName,
                                       String reasonCode,
                                       int expectedResolved) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT resolved, raw_value
                     FROM fortune_migration_quarantine
                     WHERE source_table = ? AND record_pk = ? AND column_name = ? AND reason_code = ?
                     """)) {
            ps.setString(1, sourceTable);
            ps.setLong(2, recordPk);
            ps.setString(3, columnName);
            ps.setString(4, reasonCode);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next())
                        .as("期望存在隔离记录: table=%s, pk=%d, col=%s, reason=%s",
                                sourceTable, recordPk, columnName, reasonCode)
                        .isTrue();
                assertThat(rs.getInt(1)).isEqualTo(expectedResolved);
            }
        }
    }

    private int countQuarantineRows(String sourceTable, long recordPk, String columnName, String reasonCode)
            throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT COUNT(*)
                     FROM fortune_migration_quarantine
                     WHERE source_table = ? AND record_pk = ? AND column_name = ? AND reason_code = ?
                     """)) {
            ps.setString(1, sourceTable);
            ps.setLong(2, recordPk);
            ps.setString(3, columnName);
            ps.setString(4, reasonCode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }
}
