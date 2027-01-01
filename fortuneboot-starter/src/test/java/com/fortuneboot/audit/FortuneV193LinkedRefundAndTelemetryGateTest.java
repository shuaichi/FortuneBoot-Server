package com.fortuneboot.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.command.fortune.*;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillVo;
import com.fortuneboot.domain.vo.fortune.include.*;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.factory.fortune.model.FortuneTagModel;
import com.fortuneboot.infrastructure.config.FlywayConfiguration;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortunePayeeRepo;
import com.fortuneboot.rest.fortune.FortuneBillRest;
import com.fortuneboot.service.fortune.*;
import com.fortuneboot.telemetry.AnonymousServerInstanceIdProvider;
import com.fortuneboot.telemetry.ServerEcosystemHeartbeatRunner;
import com.fortuneboot.telemetry.ServerEcosystemTelemetryCounters;
import com.sun.net.httpserver.HttpServer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.sql.DataSource;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v1.9.3 红队终验门禁测试：
 * 1. V1.9.0~V1.9.2 共 9 个历史 SQL 字节级 0 漂移、V1.9.3 双库 SQL 与全仓 Mapper 0 注释、手工库 V1.9.2 -> V1.9.3 自动基线迁移；
 * 2. 关联原支出退款红字冲销引擎全链路（异户部分退款、超额拦截、余额回冲、回收站对称回滚、悬空拦截、红字抵扣支出零虚增收入、跨期负净支出零崩溃）；
 * 3. ServerEcosystemHeartbeatRunner v1.1 心跳载荷（batchId、16 项 traits 分桶、6 项无锁 LongAdder counters 扣减与失败留存重试、0 隐私泄露、断网 3s 内静默）。
 */
@DisplayName("v1.9.3 关联退款红字冲销引擎、历史 SQL 0 漂移与生态心跳 v1.1 红队门禁")
class FortuneV193LinkedRefundAndTelemetryGateTest extends AbstractSqliteIntegrationTest {

    private static final String V190_MYSQL_SHA256 =
            "881f69e149737137a4f370cbfacbeae68acebbc2278e69374d3b46ec4bbf5558";
    private static final long V190_MYSQL_BYTES = 15333L;

    private static final String V190_SQLITE_SHA256 =
            "9ed538cd6f75b09111c46368f0648aa32fa2e064d87854a773b19adafd391464";
    private static final long V190_SQLITE_BYTES = 11332L;

    private static final String V191_MYSQL_SHA256 =
            "82ecbe486e8b501696523e6a156f764d95badb6271db9e305c86172079569b21";
    private static final long V191_MYSQL_BYTES = 1568L;

    private static final String V191_SQLITE_SHA256 =
            "64900a9c618312bd8939d316dc0cdcb9275bb3cd34305eb73e42a11f0c418f1a";
    private static final long V191_SQLITE_BYTES = 1410L;

    private static final String V192_MYSQL_SHA256 =
            "616faf0d2b642cfbcb9d642d15a1ab524128a0c9260213166129faef97442ef6";
    private static final long V192_MYSQL_BYTES = 13340L;

    private static final String V192_SQLITE_SHA256 =
            "81cbfe70fe19c8bad6474408c688309d5d0f8b9c8ce9b4e76e13017860f3eb7d";
    private static final long V192_SQLITE_BYTES = 13343L;

    private static final Pattern XML_COMMENT_PATTERN = Pattern.compile("<!--[\\s\\S]*?-->");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private DataSource dataSource;
    @Autowired
    private FortuneBootConfig fortuneBootConfig;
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
    private FortunePayeeRepo fortunePayeeRepo;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneBillRest fortuneBillRest;
    @Autowired
    private FortuneIncludeService fortuneIncludeService;
    @Autowired
    private ServerEcosystemTelemetryCounters springTelemetryCounters;

    @BeforeEach
    void setUpAdminPrincipal() {
        RoleInfo roleInfo = new RoleInfo(1L, "admin", DataScopeEnum.ALL, RoleInfo.ADMIN_PERMISSIONS, Collections.emptySet());
        SystemLoginUser admin = new SystemLoginUser(1L, Boolean.TRUE, "admin", "pwd", roleInfo);
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("1. 已发版 V1.9.0~V1.9.2 共 9 个历史 SQL 严格 0 字节漂移，V1.9.3 双库 SQL 与全仓 Mapper 0 注释，手工库自动识别 1.9.2 并执行 V1.9.3")
    void nineReleasedSqlZeroByteDriftZeroSqlCommentsAndManualV192UpgradesToV193(@TempDir Path tempDir) throws Exception {
        Path repoRoot = resolveRepoRoot();

        // 1. 字节级 + SHA-256 断言全部 9 个历史 SQL 文件 0 漂移
        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.0__upgrade_v1_9_0.sql"),
                V190_MYSQL_BYTES, V190_MYSQL_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.0__upgrade_v1_9_0.sql"),
                V190_SQLITE_BYTES, V190_SQLITE_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("sql/fortune-update-v1.9.0.sql"),
                V190_MYSQL_BYTES, V190_MYSQL_SHA256);

        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.1__upgrade_v1_9_1.sql"),
                V191_MYSQL_BYTES, V191_MYSQL_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.1__upgrade_v1_9_1.sql"),
                V191_SQLITE_BYTES, V191_SQLITE_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("sql/fortune-update-v1.9.1.sql"),
                V191_MYSQL_BYTES, V191_MYSQL_SHA256);

        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.2__upgrade_v1_9_2.sql"),
                V192_MYSQL_BYTES, V192_MYSQL_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.2__upgrade_v1_9_2.sql"),
                V192_SQLITE_BYTES, V192_SQLITE_SHA256);
        assertExactBytesAndSha256(
                repoRoot.resolve("sql/fortune-update-v1.9.2.sql"),
                V192_MYSQL_BYTES, V192_MYSQL_SHA256);

        // 2. 断言 V1.9.3 双库脚本、手工更新脚本与 fortune-all.sql 严格 0 注释且 MySQL 脚本 1:1 一致
        Path mysqlV193 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/mysql/V1.9.3__upgrade_v1_9_3.sql");
        Path sqliteV193 = repoRoot.resolve(
                "fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/V1.9.3__upgrade_v1_9_3.sql");
        Path manualV193 = repoRoot.resolve("sql/fortune-update-v1.9.3.sql");
        Path fortuneAllSql = repoRoot.resolve("sql/fortune-all.sql");

        for (Path sqlFile : List.of(mysqlV193, sqliteV193, manualV193, fortuneAllSql)) {
            assertThat(sqlFile).exists();
            String content = Files.readString(sqlFile, StandardCharsets.UTF_8);
            assertThat(content)
                    .as("%s 严禁包含任何 -- 或 /* */ SQL 注释", sqlFile)
                    .doesNotContain("--")
                    .doesNotContain("/*")
                    .doesNotContain("*/")
                    .contains("refund_of_bill_id")
                    .contains("refunded_amount")
                    .contains("idx_fortune_bill_refund_of");
        }
        assertThat(Files.readString(manualV193, StandardCharsets.UTF_8))
                .isEqualTo(Files.readString(mysqlV193, StandardCharsets.UTF_8));

        // 3. 扫描全仓 MyBatis XML Mapper 剥离 XML 解析期注释后 SQL 正文 0 处 -- 与 /* */
        Path mapperDir = repoRoot.resolve("fortuneboot-dao/src/main/resources/mapper");
        try (Stream<Path> walk = Files.walk(mapperDir)) {
            List<Path> xmlFiles = walk.filter(p -> p.toString().endsWith(".xml")).toList();
            assertThat(xmlFiles).isNotEmpty();
            for (Path xmlFile : xmlFiles) {
                String rawXml = Files.readString(xmlFile, StandardCharsets.UTF_8);
                String strippedXml = XML_COMMENT_PATTERN.matcher(rawXml).replaceAll("");
                assertThat(strippedXml)
                        .as("MyBatis XML Mapper 严禁包含任何 SQL 单行或块注释: %s", xmlFile)
                        .doesNotContain("--")
                        .doesNotContain("/*")
                        .doesNotContain("*/");
            }
        }

        // 4. 验证无 flyway_schema_history 的手工 V1.9.2 库（含存单菜单但无 refund_of_bill_id 列）自动识别为 "1.9.2" 并执行 V1.9.3
        Path manualDb = tempDir.resolve("manual-v192-db.sqlite");
        String jdbcUrl = "jdbc:sqlite:" + manualDb.toAbsolutePath();
        Flyway.configure()
                .dataSource(jdbcUrl, "", "")
                .locations("classpath:db/migration/sqlite")
                .target("1.9.2")
                .table("flyway_schema_history")
                .load()
                .migrate();
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE flyway_schema_history");
        }

        FlywayConfiguration flywayConfiguration = new FlywayConfiguration();
        Method detectMethod = FlywayConfiguration.class.getDeclaredMethod(
                "detectBaselineVersion", DataSource.class, String.class);
        detectMethod.setAccessible(true);

        try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
            SingleConnectionDataSource ds = new SingleConnectionDataSource(conn, true);
            String detectedBefore = (String) detectMethod.invoke(flywayConfiguration, ds, "sqlite");
            assertThat(detectedBefore).isEqualTo("1.9.2");

            flywayConfiguration.flyway(ds, "sqlite", true);

            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(
                         "SELECT COUNT(1) FROM pragma_table_info('fortune_bill') WHERE name IN ('refund_of_bill_id', 'refunded_amount')")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(2);
            }
            stmt.DropHistoryAndVerify193(conn, flywayConfiguration, detectMethod, ds);
        }
    }

    private void stmt_dropAndVerify193(Connection conn,
                                       FlywayConfiguration cfg,
                                       Method detectMethod,
                                       DataSource ds) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.execute("DROP TABLE flyway_schema_history");
        }
        String detectedAfter = (String) detectMethod.invoke(cfg, ds, "sqlite");
        assertThat(detectedAfter).isEqualTo("1.9.3");
    }

    private static final class stmt {
        private static void DropHistoryAndVerify193(Connection conn,
                                                    FlywayConfiguration cfg,
                                                    Method detectMethod,
                                                    DataSource ds) throws Exception {
            try (Statement st = conn.createStatement()) {
                st.execute("DROP TABLE flyway_schema_history");
            }
            String detectedAfter = (String) detectMethod.invoke(cfg, ds, "sqlite");
            assertThat(detectedAfter).isEqualTo("1.9.3");
        }
    }

    @Test
    @DisplayName("2. 关联退款红字冲销全生命周期：1 笔支出 -> 2 次异户部分退款 -> 超额拦截 -> 余额回冲与回收站回滚 -> 红字抵扣支出且总收入零虚增 -> 跨期负净支出报表零崩溃")
    void linkedRefundLifecycleHeterogeneousAccountsOverRefundGuardRedInkOffsetAndNegativeNetPeriod() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        FortuneGroupVo group = createGroup("V193退款测试组-" + suffix, "CNY");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        // 创建 3 个不同账户：信用卡支付账户 A（初始 0）、微信零钱 B（初始 100）、支付宝余额 C（初始 200）
        Long creditCardAccId = createAccount(groupId, "招行信用卡-" + suffix, "CNY",
                BigDecimal.ZERO, AccountTypeEnum.CREDIT, true, false);
        Long wechatAccId = createAccount(groupId, "微信零钱-" + suffix, "CNY",
                new BigDecimal("100.00"), AccountTypeEnum.CURRENT, true, true);
        Long alipayAccId = createAccount(groupId, "支付宝余额-" + suffix, "CNY",
                new BigDecimal("200.00"), AccountTypeEnum.CURRENT, true, true);

        FortuneCategoryModel digitalCat = createCategory(bookId, "数码电器-" + suffix, CategoryTypeEnum.EXPENSE.getValue());
        FortuneCategoryModel diningCat = createCategory(bookId, "日常餐饮-" + suffix, CategoryTypeEnum.EXPENSE.getValue());
        FortuneCategoryModel salaryCat = createCategory(bookId, "工资薪金-" + suffix, CategoryTypeEnum.INCOME.getValue());
        FortuneTagModel shoppingTag = createTag(bookId, "网购退换-" + suffix);
        FortunePayeeEntity jdPayee = createPayee(bookId, "京东自营-" + suffix);

        long baselineBillsDelta = springTelemetryCounters.currentDelta(ServerEcosystemTelemetryCounters.KEY_BILLS_CREATED);
        long baselineRefundsDelta = springTelemetryCounters.currentDelta(ServerEcosystemTelemetryCounters.KEY_REFUNDS_CREATED);

        // 1) 1 月创建 1 笔工资收入 5000.00 + 1 笔数码支出 1000.00（信用卡支付）
        FortuneBillAddCommand incomeCmd = new FortuneBillAddCommand();
        incomeCmd.setBookId(bookId);
        incomeCmd.setTitle("1月工资-" + suffix);
        incomeCmd.setBillType(BillTypeEnum.INCOME.getValue());
        incomeCmd.setAccountId(wechatAccId);
        incomeCmd.setTradeTime(LocalDateTime.of(2026, 1, 5, 10, 0, 0));
        incomeCmd.setConfirm(Boolean.TRUE);
        incomeCmd.setInclude(Boolean.TRUE);
        incomeCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(salaryCat.getCategoryId(), new BigDecimal("5000.00"))));
        Long incomeBillId = fortuneBillRest.add(incomeCmd, null).getData();
        assertThat(incomeBillId).isPositive();
        assertThat(getAccountBalance(wechatAccId)).isEqualByComparingTo("5100.00");

        FortuneBillAddCommand expenseCmd = new FortuneBillAddCommand();
        expenseCmd.setBookId(bookId);
        expenseCmd.setTitle("购买降噪耳机-" + suffix);
        expenseCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        expenseCmd.setAccountId(creditCardAccId);
        expenseCmd.setPayeeId(jdPayee.getPayeeId());
        expenseCmd.setTagIdList(List.of(shoppingTag.getTagId()));
        expenseCmd.setTradeTime(LocalDateTime.of(2026, 1, 10, 14, 30, 0));
        expenseCmd.setConfirm(Boolean.TRUE);
        expenseCmd.setInclude(Boolean.TRUE);
        expenseCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(digitalCat.getCategoryId(), new BigDecimal("1000.00"))));
        Long originExpenseBillId = fortuneBillRest.add(expenseCmd, null).getData();
        assertThat(originExpenseBillId).isPositive();
        assertThat(getAccountBalance(creditCardAccId)).isEqualByComparingTo("-1000.00");

        assertThat(springTelemetryCounters.currentDelta(ServerEcosystemTelemetryCounters.KEY_BILLS_CREATED))
                .isEqualTo(baselineBillsDelta + 2L);

        FortuneBillVo originBefore = querySingleBillVo(bookId, originExpenseBillId);
        assertThat(originBefore.getRefundStatus()).isEqualTo("NONE");
        assertThat(originBefore.getRefundedAmount()).isEqualByComparingTo("0");
        assertThat(originBefore.getRefundableRemainingAmount()).isEqualByComparingTo("1000.00");

        // 2) 第 1 次异户部分退款：300.00 退回微信零钱（不传 categoryId 与 title，验证自动继承）
        FortuneBillRefundCommand refund1Cmd = new FortuneBillRefundCommand();
        refund1Cmd.setBookId(bookId);
        refund1Cmd.setRefundOfBillId(originExpenseBillId);
        refund1Cmd.setAccountId(wechatAccId);
        refund1Cmd.setAmount(new BigDecimal("300.00"));
        refund1Cmd.setTradeTime(LocalDateTime.of(2026, 1, 12, 9, 15, 0));
        refund1Cmd.setConfirm(Boolean.TRUE);
        refund1Cmd.setInclude(Boolean.TRUE);
        refund1Cmd.setRequestId("req-v193-r1-" + suffix);
        Long refund1BillId = fortuneBillRest.refund(refund1Cmd).getData();
        assertThat(refund1BillId).isPositive();

        // 幂等重放同一 requestId 不重复入账或重复计数
        Long replayedRefund1Id = fortuneBillRest.refund(refund1Cmd).getData();
        assertThat(replayedRefund1Id).isEqualTo(refund1BillId);
        assertThat(getAccountBalance(wechatAccId)).isEqualByComparingTo("5400.00");
        assertThat(getAccountBalance(creditCardAccId)).isEqualByComparingTo("-1000.00");

        FortuneBillVo refund1Vo = querySingleBillVo(bookId, refund1BillId);
        assertThat(refund1Vo.getBillType()).isEqualTo(BillTypeEnum.REFUND.getValue());
        assertThat(refund1Vo.getTitle()).isEqualTo("退款 · 购买降噪耳机-" + suffix);
        assertThat(refund1Vo.getRefundOfBillId()).isEqualTo(originExpenseBillId);
        assertThat(refund1Vo.getRefundOfBillTitle()).isEqualTo("购买降噪耳机-" + suffix);
        assertThat(refund1Vo.getCategoryAmountPair()).hasSize(1);
        assertThat(refund1Vo.getCategoryAmountPair().get(0).getCategoryId()).isEqualTo(digitalCat.getCategoryId());

        // 3) 第 2 次异户部分退款：450.00 退回支付宝余额
        FortuneBillRefundCommand refund2Cmd = new FortuneBillRefundCommand();
        refund2Cmd.setBookId(bookId);
        refund2Cmd.setRefundOfBillId(originExpenseBillId);
        refund2Cmd.setAccountId(alipayAccId);
        refund2Cmd.setAmount(new BigDecimal("450.00"));
        refund2Cmd.setTradeTime(LocalDateTime.of(2026, 1, 15, 16, 45, 0));
        refund2Cmd.setConfirm(Boolean.TRUE);
        refund2Cmd.setInclude(Boolean.TRUE);
        Long refund2BillId = fortuneBillRest.refund(refund2Cmd).getData();
        assertThat(refund2BillId).isPositive();
        assertThat(getAccountBalance(alipayAccId)).isEqualByComparingTo("650.00");

        assertThat(springTelemetryCounters.currentDelta(ServerEcosystemTelemetryCounters.KEY_REFUNDS_CREATED))
                .isEqualTo(baselineRefundsDelta + 2L);

        FortuneBillVo originPartial = querySingleBillVo(bookId, originExpenseBillId);
        assertThat(originPartial.getRefundedAmount()).isEqualByComparingTo("750.00");
        assertThat(originPartial.getRefundableRemainingAmount()).isEqualByComparingTo("250.00");
        assertThat(originPartial.getRefundStatus()).isEqualTo("PARTIAL");

        // 查询关联退款单列表与按 billType=13 分页筛选
        List<FortuneBillVo> linkedRefunds = fortuneBillRest.getRefunds(bookId, originExpenseBillId).getData();
        assertThat(linkedRefunds).hasSize(2)
                .extracting(FortuneBillVo::getBillId)
                .containsExactly(refund2BillId, refund1BillId);

        FortuneBillQuery type13Query = new FortuneBillQuery();
        type13Query.setBookId(bookId);
        type13Query.setBillType(BillTypeEnum.REFUND.getValue());
        type13Query.setPageNum(1);
        type13Query.setPageSize(20);
        List<FortuneBillVo> pageType13 = fortuneBillRest.getPage(type13Query).getData().getRows();
        assertThat(pageType13).hasSize(2);

        // 4) 超额退款拦截 + 套娃退款拦截 + 编辑超限拦截
        FortuneBillRefundCommand overRefundCmd = new FortuneBillRefundCommand();
        overRefundCmd.setBookId(bookId);
        overRefundCmd.setRefundOfBillId(originExpenseBillId);
        overRefundCmd.setAccountId(alipayAccId);
        overRefundCmd.setAmount(new BigDecimal("250.01"));
        assertThatThrownBy(() -> fortuneBillRest.refund(overRefundCmd))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("累计退款金额不能超过原支出账单可退余额");
        assertThat(getAccountBalance(alipayAccId)).isEqualByComparingTo("650.00");

        FortuneBillRefundCommand nestedRefundCmd = new FortuneBillRefundCommand();
        nestedRefundCmd.setBookId(bookId);
        nestedRefundCmd.setRefundOfBillId(refund1BillId);
        nestedRefundCmd.setAmount(new BigDecimal("10.00"));
        assertThatThrownBy(() -> fortuneBillRest.refund(nestedRefundCmd))
                .isInstanceOf(ApiException.class);

        FortuneBillModifyCommand overModifyCmd = new FortuneBillModifyCommand();
        overModifyCmd.setBillId(refund2BillId);
        overModifyCmd.setBookId(bookId);
        overModifyCmd.setBillType(BillTypeEnum.REFUND.getValue());
        overModifyCmd.setTitle("超限修改退款");
        overModifyCmd.setAccountId(alipayAccId);
        overModifyCmd.setConfirm(Boolean.TRUE);
        overModifyCmd.setInclude(Boolean.TRUE);
        overModifyCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(digitalCat.getCategoryId(), new BigDecimal("700.05"))));
        assertThatThrownBy(() -> fortuneBillRest.modify(overModifyCmd, null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("累计退款金额不能超过原支出账单可退余额");
        assertThat(getAccountBalance(alipayAccId)).isEqualByComparingTo("650.00");

        // 5) 回收站悬空拦截 + 子退款单移入/恢复回收站对称回滚账户余额并重算原单 refunded_amount
        assertThatThrownBy(() -> fortuneBillService.moveToRecycleBin(bookId, originExpenseBillId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("关联退款");
        assertThatThrownBy(() -> fortuneBillRest.remove(bookId, originExpenseBillId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("关联退款");

        fortuneBillService.moveToRecycleBin(bookId, refund2BillId);
        assertThat(getAccountBalance(alipayAccId)).isEqualByComparingTo("200.00");
        assertThat(querySingleBillVo(bookId, originExpenseBillId).getRefundedAmount()).isEqualByComparingTo("300.00");
        assertThat(querySingleBillVo(bookId, originExpenseBillId).getRefundableRemainingAmount()).isEqualByComparingTo("700.00");

        fortuneBillService.putBackFromRecycleBin(bookId, refund2BillId);
        assertThat(getAccountBalance(alipayAccId)).isEqualByComparingTo("650.00");
        assertThat(querySingleBillVo(bookId, originExpenseBillId).getRefundedAmount()).isEqualByComparingTo("750.00");

        // 取消确认与重新确认对称回滚余额且未确认时不冲减统计
        fortuneBillRest.unConfirm(bookId, refund1BillId);
        assertThat(getAccountBalance(wechatAccId)).isEqualByComparingTo("5100.00");
        fortuneBillRest.confirm(bookId, refund1BillId);
        assertThat(getAccountBalance(wechatAccId)).isEqualByComparingTo("5400.00");

        // 6) 1 月统计红字冲销断言：总收入绝不虚增（严格 5000.00），净支出 = 1000 - 300 - 450 = 250.00，结余 = 4750.00
        FortuneBillQuery janStatQuery = new FortuneBillQuery();
        janStatQuery.setBookId(bookId);
        janStatQuery.setTradeTimeStartTime("2026-01-01");
        janStatQuery.setTradeTimeEndTime("2026-01-31");
        BillStatisticsVo janStats = fortuneBillService.getBillStatistics(janStatQuery);
        assertThat(janStats.getIncome()).isEqualByComparingTo("5000.00");
        assertThat(janStats.getExpense()).isEqualByComparingTo("250.00");
        assertThat(janStats.getSurplus()).isEqualByComparingTo("4750.00");

        CategoryIncludeQuery janCatQuery = new CategoryIncludeQuery();
        janCatQuery.setBookId(bookId);
        janCatQuery.setStartDate(LocalDate.of(2026, 1, 1));
        janCatQuery.setEndDate(LocalDate.of(2026, 1, 31));
        List<FortunePieVo> janCatExpense = fortuneBillService.getCategoryExpense(janCatQuery);
        assertThat(janCatExpense).hasSize(1);
        assertThat(janCatExpense.get(0).getId()).isEqualTo(digitalCat.getCategoryId());
        assertThat(janCatExpense.get(0).getValue()).isEqualByComparingTo("250.00");
        assertThat(janCatExpense.get(0).getPercent()).isEqualByComparingTo("100.00");
        assertThat(fortuneBillService.getCategoryIncome(janCatQuery))
                .extracting(FortunePieVo::getValue)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("5000.00"));

        TagIncludeQuery janTagQuery = new TagIncludeQuery();
        janTagQuery.setBookId(bookId);
        janTagQuery.setStartDate(LocalDate.of(2026, 1, 1));
        janTagQuery.setEndDate(LocalDate.of(2026, 1, 31));
        List<FortuneBarVo> janTagExpense = fortuneBillService.getTagExpense(janTagQuery);
        assertThat(janTagExpense).hasSize(1);
        assertThat(janTagExpense.get(0).getId()).isEqualTo(shoppingTag.getTagId());
        assertThat(janTagExpense.get(0).getValue()).isEqualByComparingTo("250.00");

        PayeeIncludeQuery janPayeeQuery = new PayeeIncludeQuery();
        janPayeeQuery.setBookId(bookId);
        janPayeeQuery.setStartDate(LocalDate.of(2026, 1, 1));
        janPayeeQuery.setEndDate(LocalDate.of(2026, 1, 31));
        List<FortunePieVo> janPayeeExpense = fortuneBillService.getPayeeExpense(janPayeeQuery);
        assertThat(janPayeeExpense).hasSize(1);
        assertThat(janPayeeExpense.get(0).getValue()).isEqualByComparingTo("250.00");

        // 7) 跨期（2 月）退回剩余全部 250.00，同时 2 月仅有一笔 100.00 餐饮支出 -> 数码分类净支出 -250.00、当期总净支出 -150.00
        FortuneBillAddCommand febDiningCmd = new FortuneBillAddCommand();
        febDiningCmd.setBookId(bookId);
        febDiningCmd.setTitle("2月聚餐-" + suffix);
        febDiningCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        febDiningCmd.setAccountId(wechatAccId);
        febDiningCmd.setTradeTime(LocalDateTime.of(2026, 2, 3, 19, 0, 0));
        febDiningCmd.setConfirm(Boolean.TRUE);
        febDiningCmd.setInclude(Boolean.TRUE);
        febDiningCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(diningCat.getCategoryId(), new BigDecimal("100.00"))));
        fortuneBillRest.add(febDiningCmd, null);

        FortuneBillRefundCommand febFinalRefundCmd = new FortuneBillRefundCommand();
        febFinalRefundCmd.setBookId(bookId);
        febFinalRefundCmd.setRefundOfBillId(originExpenseBillId);
        febFinalRefundCmd.setAccountId(creditCardAccId);
        febFinalRefundCmd.setAmount(new BigDecimal("250.00"));
        febFinalRefundCmd.setTradeTime(LocalDateTime.of(2026, 2, 8, 11, 0, 0));
        febFinalRefundCmd.setConfirm(Boolean.TRUE);
        febFinalRefundCmd.setInclude(Boolean.TRUE);
        Long refund3BillId = fortuneBillRest.refund(febFinalRefundCmd).getData();
        assertThat(refund3BillId).isPositive();
        assertThat(getAccountBalance(creditCardAccId)).isEqualByComparingTo("-750.00");

        FortuneBillVo originFull = querySingleBillVo(bookId, originExpenseBillId);
        assertThat(originFull.getRefundStatus()).isEqualTo("FULL");
        assertThat(originFull.getRefundedAmount()).isEqualByComparingTo("1000.00");
        assertThat(originFull.getRefundableRemainingAmount()).isEqualByComparingTo("0");

        FortuneBillQuery febStatQuery = new FortuneBillQuery();
        febStatQuery.setBookId(bookId);
        febStatQuery.setTradeTimeStartTime("2026-02-01");
        febStatQuery.setTradeTimeEndTime("2026-02-28");
        BillStatisticsVo febStats = fortuneBillService.getBillStatistics(febStatQuery);
        assertThat(febStats.getIncome()).isEqualByComparingTo("0");
        assertThat(febStats.getExpense()).isEqualByComparingTo("-150.00");
        assertThat(febStats.getSurplus()).isEqualByComparingTo("150.00");

        CategoryIncludeQuery febCatQuery = new CategoryIncludeQuery();
        febCatQuery.setBookId(bookId);
        febCatQuery.setStartDate(LocalDate.of(2026, 2, 1));
        febCatQuery.setEndDate(LocalDate.of(2026, 2, 28));
        List<FortunePieVo> febCatExpense = fortuneBillService.getCategoryExpense(febCatQuery);
        Map<Long, FortunePieVo> febPieById = new HashMap<>();
        febCatExpense.forEach(p -> febPieById.put(p.getId(), p));
        assertThat(febPieById.get(digitalCat.getCategoryId()).getValue()).isEqualByComparingTo("-250.00");
        assertThat(febPieById.get(digitalCat.getCategoryId()).getPercent()).isEqualByComparingTo("0");
        assertThat(febPieById.get(diningCat.getCategoryId()).getValue()).isEqualByComparingTo("100.00");
        assertThat(febPieById.get(diningCat.getCategoryId()).getPercent()).isEqualByComparingTo("100.00");

        DashboardQuery febDashQuery = new DashboardQuery();
        febDashQuery.setBookId(bookId);
        febDashQuery.setPeriodType(3);
        febDashQuery.setStartDate(LocalDate.of(2026, 2, 1));
        febDashQuery.setEndDate(LocalDate.of(2026, 2, 28));
        DashboardVo febDashboard = fortuneIncludeService.getDashboard(febDashQuery);
        assertThat(febDashboard.getPeriod().getIncome()).isEqualByComparingTo("0");
        assertThat(febDashboard.getPeriod().getExpense()).isEqualByComparingTo("-150.00");

        // 删除第 3 笔退款后：信用卡余额对称回扣至 -1000.00，原单状态从 FULL 回退为 PARTIAL (750.00)
        fortuneBillRest.remove(bookId, refund3BillId);
        assertThat(getAccountBalance(creditCardAccId)).isEqualByComparingTo("-1000.00");
        FortuneBillVo originReverted = querySingleBillVo(bookId, originExpenseBillId);
        assertThat(originReverted.getRefundStatus()).isEqualTo("PARTIAL");
        assertThat(originReverted.getRefundedAmount()).isEqualByComparingTo("750.00");
        assertThat(originReverted.getRefundableRemainingAmount()).isEqualByComparingTo("250.00");
    }

    @Test
    @DisplayName("3. ServerEcosystemHeartbeatRunner v1.1 协议：16 项 traits 分桶、6 项 counters 无锁扣减与失败留存重试、0 隐私泄露与断网 3s 内静默")
    void heartbeatV11TraitsBucketsCountersRetryDeductionZeroPrivacyAndOfflineSilence(@TempDir Path tempDir) throws Exception {
        // 1) 校验全部分桶边界函数精确匹配规范枚举
        assertThat(ServerEcosystemHeartbeatRunner.bucketUserCount(1)).isEqualTo("1");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUserCount(4)).isEqualTo("2-5");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUserCount(12)).isEqualTo("6-20");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUserCount(25)).isEqualTo("21+");

        assertThat(ServerEcosystemHeartbeatRunner.bucketGroupCount(1)).isEqualTo("1");
        assertThat(ServerEcosystemHeartbeatRunner.bucketGroupCount(3)).isEqualTo("2-3");
        assertThat(ServerEcosystemHeartbeatRunner.bucketGroupCount(4)).isEqualTo("4+");

        assertThat(ServerEcosystemHeartbeatRunner.bucketBookCount(1)).isEqualTo("1");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBookCount(5)).isEqualTo("2-5");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBookCount(6)).isEqualTo("6+");

        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(0)).isEqualTo("0");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(88)).isEqualTo("1-100");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(600)).isEqualTo("101-1k");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(5000)).isEqualTo("1k-10k");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(25000)).isEqualTo("10k-50k");
        assertThat(ServerEcosystemHeartbeatRunner.bucketBillVolume(60000)).isEqualTo("50k+");

        assertThat(ServerEcosystemHeartbeatRunner.bucketAccountCount(0)).isEqualTo("0");
        assertThat(ServerEcosystemHeartbeatRunner.bucketAccountCount(3)).isEqualTo("1-5");
        assertThat(ServerEcosystemHeartbeatRunner.bucketAccountCount(10)).isEqualTo("6-15");
        assertThat(ServerEcosystemHeartbeatRunner.bucketAccountCount(16)).isEqualTo("16+");

        assertThat(ServerEcosystemHeartbeatRunner.bucketCpuCores(1)).isEqualTo("1C");
        assertThat(ServerEcosystemHeartbeatRunner.bucketCpuCores(2)).isEqualTo("2C");
        assertThat(ServerEcosystemHeartbeatRunner.bucketCpuCores(4)).isEqualTo("4C");
        assertThat(ServerEcosystemHeartbeatRunner.bucketCpuCores(8)).isEqualTo("8C+");

        long mb = 1024L * 1024L;
        assertThat(ServerEcosystemHeartbeatRunner.bucketMaxMemory(512L * mb)).isEqualTo("<=512M");
        assertThat(ServerEcosystemHeartbeatRunner.bucketMaxMemory(1024L * mb)).isEqualTo("512M-1G");
        assertThat(ServerEcosystemHeartbeatRunner.bucketMaxMemory(2048L * mb)).isEqualTo("1G-2G");
        assertThat(ServerEcosystemHeartbeatRunner.bucketMaxMemory(4096L * mb)).isEqualTo("2G-4G");
        assertThat(ServerEcosystemHeartbeatRunner.bucketMaxMemory(8192L * mb)).isEqualTo("4G+");

        long dayMs = 24L * 60L * 60L * 1000L;
        assertThat(ServerEcosystemHeartbeatRunner.bucketUptimeMillis(2L * 3600_000L)).isEqualTo("<1d");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUptimeMillis(3L * dayMs)).isEqualTo("1-7d");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUptimeMillis(15L * dayMs)).isEqualTo("7-30d");
        assertThat(ServerEcosystemHeartbeatRunner.bucketUptimeMillis(45L * dayMs)).isEqualTo("30d+");

        // 2) 确保当前共享库已有至少 1 笔关联退款单以验证 has_linked_refunds = "true"
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        FortuneGroupVo group = createGroup("私密家族账本-" + suffix, "CNY");
        Long accId = createAccount(group.getGroupId(), "私密工资卡-" + suffix, "CNY",
                new BigDecimal("8888.88"), AccountTypeEnum.CURRENT, true, true);
        FortuneCategoryModel expCat = createCategory(group.getDefaultBookId(), "私密消费-" + suffix, CategoryTypeEnum.EXPENSE.getValue());
        FortuneBillAddCommand expCmd = new FortuneBillAddCommand();
        expCmd.setBookId(group.getDefaultBookId());
        expCmd.setTitle("绝密订单9527-" + suffix);
        expCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        expCmd.setAccountId(accId);
        expCmd.setConfirm(Boolean.TRUE);
        expCmd.setInclude(Boolean.TRUE);
        expCmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(expCat.getCategoryId(), new BigDecimal("777.66"))));
        Long expId = fortuneBillRest.add(expCmd, null).getData();

        FortuneBillRefundCommand rfCmd = new FortuneBillRefundCommand();
        rfCmd.setBookId(group.getDefaultBookId());
        rfCmd.setRefundOfBillId(expId);
        rfCmd.setAmount(new BigDecimal("111.22"));
        fortuneBillRest.refund(rfCmd);

        // 3) 启动本地 Hub 桩：第 1 次返回 503（模拟网络/中枢故障），第 2 次与第 3 次返回 200
        BlockingQueue<String> capturedBodies = new LinkedBlockingQueue<>();
        AtomicInteger callSeq = new AtomicInteger(0);
        HttpServer stubHub = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        stubHub.setExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "v193-hub-stub");
            t.setDaemon(true);
            return t;
        }));
        stubHub.createContext("/hub-api/v1/telemetry/heartbeat", exchange -> {
            byte[] reqBytes;
            try (InputStream in = exchange.getRequestBody()) {
                reqBytes = in.readAllBytes();
            }
            capturedBodies.offer(new String(reqBytes, StandardCharsets.UTF_8));
            int current = callSeq.incrementAndGet();
            int status = (current == 1) ? 503 : 200;
            byte[] resp = "{\"code\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        stubHub.start();

        Logger hbLogger = (Logger) LoggerFactory.getLogger(ServerEcosystemHeartbeatRunner.class);
        Level savedLevel = hbLogger.getLevel();
        hbLogger.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        hbLogger.addAppender(logAppender);

        try {
            URI stubUri = URI.create("http://127.0.0.1:" + stubHub.getAddress().getPort() + "/hub-api/v1/telemetry/heartbeat");
            AnonymousServerInstanceIdProvider idProvider =
                    new AnonymousServerInstanceIdProvider(tempDir.resolve("instance-id"), dataSource);
            MockEnvironment env = new MockEnvironment()
                    .withProperty("fortuneboot.version", "1.9.3")
                    .withProperty("server.ssl.enabled", "true")
                    .withProperty("spring.datasource.druid.url", "jdbc:mysql://secret.domain.lan:3306/private_db")
                    .withProperty("spring.datasource.druid.username", "secret_user_alpha");

            ServerEcosystemTelemetryCounters counters = new ServerEcosystemTelemetryCounters();
            counters.recordBillCreated();
            counters.recordBillCreated();
            counters.recordRefundCreated();
            counters.recordRecurringTriggered();
            counters.recordBillImportSucceeded();
            counters.recordLoginSucceeded("Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) Chrome/131.0", null);
            counters.recordLoginSucceeded("Dart/3.6 (dart:io) FortuneBoot-App/2.0.3", null);

            ServerEcosystemHeartbeatRunner runner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    fortuneBootConfig,
                    env,
                    dataSource,
                    counters,
                    stubUri,
                    Duration.ofMillis(2500),
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );

            try {
                // 第 1 次发送：服务端返回 503，断言 16 项 traits 与 6 项 counters 完整上报，且失败后计数器不扣减！
                runner.sendHeartbeatOnce();
                String body1 = capturedBodies.poll(3, TimeUnit.SECONDS);
                assertThat(body1).isNotNull();
                JsonNode json1 = objectMapper.readTree(body1);
                assertThat(json1.get("appVersion").asText()).isEqualTo("1.9.3");
                String batchId1 = json1.get("batchId").asText();
                assertThat(UUID.fromString(batchId1)).isNotNull();

                JsonNode traits1 = json1.get("traits");
                assertThat(traits1).isNotNull();
                Set<String> traitKeys = new HashSet<>();
                traits1.fieldNames().forEachRemaining(traitKeys::add);
                assertThat(traitKeys).containsExactlyInAnyOrder(
                        "user_count_bucket",
                        "group_count_bucket",
                        "book_count_bucket",
                        "bill_volume_bucket",
                        "account_count_bucket",
                        "has_multi_currency",
                        "has_deposits",
                        "has_finance_orders",
                        "has_goods_keeper",
                        "has_recurring_bills",
                        "has_linked_refunds",
                        "avatar_storage_mode",
                        "tls_mode",
                        "cpu_cores_bucket",
                        "max_memory_bucket",
                        "uptime_days_bucket"
                );
                assertThat(traits1.get("has_linked_refunds").asText()).isEqualTo("true");
                assertThat(traits1.get("tls_mode").asText()).isEqualTo("BUILTIN_TLS");
                assertThat(traits1.get("avatar_storage_mode").asText()).isIn("DB", "DISK");

                JsonNode counters1 = json1.get("counters");
                assertThat(counters1.get("server_bills_created_delta").asLong()).isEqualTo(2L);
                assertThat(counters1.get("server_refunds_created_delta").asLong()).isEqualTo(1L);
                assertThat(counters1.get("server_recurring_triggered_delta").asLong()).isEqualTo(1L);
                assertThat(counters1.get("server_bill_imports_delta").asLong()).isEqualTo(1L);
                assertThat(counters1.get("server_web_logins_delta").asLong()).isEqualTo(1L);
                assertThat(counters1.get("server_app_logins_delta").asLong()).isEqualTo(1L);

                // 503 失败后增量必须完整留存，再叠加 1 次新退款 -> 下次心跳合并上报 server_refunds_created_delta = 2
                assertThat(counters.currentDelta(ServerEcosystemTelemetryCounters.KEY_BILLS_CREATED)).isEqualTo(2L);
                counters.recordRefundCreated();

                // 第 2 次发送：返回 HTTP 200 -> 生成全新 batchId，合并上报后原子扣减归零
                runner.sendHeartbeatOnce();
                String body2 = capturedBodies.poll(3, TimeUnit.SECONDS);
                assertThat(body2).isNotNull();
                JsonNode json2 = objectMapper.readTree(body2);
                String batchId2 = json2.get("batchId").asText();
                assertThat(batchId2).isNotEqualTo(batchId1);
                assertThat(json2.get("counters").get("server_refunds_created_delta").asLong()).isEqualTo(2L);
                assertThat(counters.snapshotPositiveDeltas()).isEmpty();

                // 第 3 次发送：无新增事件时 counters 为空对象 {}（严禁塞入 <= 0 的键值）
                runner.sendHeartbeatOnce();
                String body3 = capturedBodies.poll(3, TimeUnit.SECONDS);
                assertThat(body3).isNotNull();
                JsonNode json3 = objectMapper.readTree(body3);
                assertThat(json3.get("counters").size()).isZero();

                // 0 隐私数据泄露断言
                for (String raw : List.of(body1, body2, body3)) {
                    assertThat(raw)
                            .doesNotContain("私密家族账本")
                            .doesNotContain("私密工资卡")
                            .doesNotContain("绝密订单9527")
                            .doesNotContain("8888.88")
                            .doesNotContain("777.66")
                            .doesNotContain("111.22")
                            .doesNotContain("secret.domain.lan")
                            .doesNotContain("secret_user_alpha")
                            .doesNotContain("admin");
                }
            } finally {
                runner.destroy();
            }

            // 4) 断网不可达端口测试：严格在 3 秒内静默返回且 0 条 DEBUG/INFO/WARN/ERROR 日志
            int closedPort;
            try (ServerSocket ss = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                closedPort = ss.getLocalPort();
            }
            ServerEcosystemHeartbeatRunner offlineRunner = new ServerEcosystemHeartbeatRunner(
                    idProvider,
                    fortuneBootConfig,
                    env,
                    dataSource,
                    counters,
                    URI.create("http://127.0.0.1:" + closedPort + "/hub-api/v1/telemetry/heartbeat"),
                    Duration.ofMillis(2500),
                    15_000L,
                    ServerEcosystemHeartbeatRunner.HEARTBEAT_PERIOD_MILLIS
            );
            long startNanos = System.nanoTime();
            try {
                offlineRunner.sendHeartbeatOnce();
            } finally {
                offlineRunner.destroy();
            }
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            assertThat(elapsedMillis).isLessThan(3000L);
            assertThat(logAppender.list).isEmpty();
        } finally {
            hbLogger.detachAppender(logAppender);
            hbLogger.setLevel(savedLevel);
            stubHub.stop(0);
        }
    }

    private FortuneBillVo querySingleBillVo(Long bookId, Long billId) {
        FortuneBillQuery q = new FortuneBillQuery();
        q.setBookId(bookId);
        q.setBillIds(List.of(billId));
        q.setPageNum(1);
        q.setPageSize(10);
        List<FortuneBillVo> rows = fortuneBillRest.getPage(q).getData().getRows();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private BigDecimal getAccountBalance(Long accountId) {
        FortuneAccountEntity acc = fortuneAccountRepo.getById(accountId);
        assertThat(acc).isNotNull();
        return acc.getBalance();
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

    private Long createAccount(Long groupId,
                               String name,
                               String currency,
                               BigDecimal initialBalance,
                               AccountTypeEnum type,
                               boolean canExpense,
                               boolean canIncome) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(type.getValue());
        cmd.setCurrencyCode(currency);
        cmd.setInitialBalance(initialBalance);
        cmd.setBalance(initialBalance);
        cmd.setCanExpense(canExpense);
        cmd.setCanIncome(canIncome);
        cmd.setCanTransferOut(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setSort(1);
        fortuneAccountService.add(cmd);
        return fortuneAccountRepo.lambdaQuery()
                .eq(FortuneAccountEntity::getGroupId, groupId)
                .eq(FortuneAccountEntity::getAccountName, name)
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

    private static void assertExactBytesAndSha256(Path path, long expectedBytes, String expectedSha256) throws Exception {
        assertThat(path).exists();
        byte[] bytes = Files.readAllBytes(path);
        assertThat((long) bytes.length)
                .as("已发版 SQL 字节数严禁发生 1 字节漂移: %s", path)
                .isEqualTo(expectedBytes);
        String actualSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertThat(actualSha)
                .as("已发版 SQL SHA-256 严禁发生漂移: %s", path)
                .isEqualTo(expectedSha256);
    }

    private static Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        if (Files.exists(cwd.resolve("pom.xml")) && Files.exists(cwd.resolve("sql"))) {
            return cwd;
        }
        if (cwd.getParent() != null && Files.exists(cwd.getParent().resolve("sql"))) {
            return cwd.getParent();
        }
        throw new IllegalStateException("无法定位 FortuneBoot-Server 仓库根目录: " + cwd);
    }
}
