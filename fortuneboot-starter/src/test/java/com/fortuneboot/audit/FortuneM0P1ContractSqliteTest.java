package com.fortuneboot.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.config.LocalSecretBootstrap;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.infrastructure.config.SpringDocConfig;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.rest.common.LoginRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.login.dto.ConfigDTO;
import io.swagger.v3.oas.models.OpenAPI;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("G-M0-02 自动化验收门禁：好记 v3.0 M0-P1（M0-S1 / M0-S2 / M0-S3 / M0-S6）契约集成测试")
class FortuneM0P1ContractSqliteTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private LoginRest loginRest;

    @Autowired
    private OpenAPI openAPI;

    @Autowired
    private FortuneBootConfig fortuneBootConfig;

    @Autowired
    private Validator validator;

    @Autowired
    private FortuneGroupService fortuneGroupService;

    @Autowired
    private FortuneAccountService fortuneAccountService;

    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;

    @Autowired
    private FortuneCategoryService fortuneCategoryService;

    @Autowired
    private FortuneBillService fortuneBillService;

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
    @DisplayName("M0-S1：GET /getApiVersion 与 OpenAPI Info.version 均精确返回 1.9.3（无 v 前缀，空白配置兜底 1.9.3）")
    void m0s1_apiVersionAndOpenApiInfoVersionUnifiedTo182() throws Exception {
        assertThat(loginRest.getApiVersion().getData()).isEqualTo("1.9.3");
        assertThat(openAPI.getInfo()).isNotNull();
        assertThat(openAPI.getInfo().getVersion()).isEqualTo("1.9.3");

        SpringDocConfig springDocConfig = new SpringDocConfig();
        FortuneBootConfig blankVersionConfig = new FortuneBootConfig();
        blankVersionConfig.setVersion("   ");
        assertThat(springDocConfig.fortuneBootApi(blankVersionConfig).getInfo().getVersion()).isEqualTo("1.9.3");
        assertThat(springDocConfig.fortuneBootApi(null).getInfo().getVersion()).isEqualTo("1.9.3");

        Path repoRoot = Path.of("").toAbsolutePath();
        if (!repoRoot.resolve("pom.xml").toFile().exists() || !repoRoot.resolve("sql").toFile().exists()) {
            repoRoot = repoRoot.getParent();
        }
        Path mysqlDir = repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/mysql");
        Path sqliteDir = repoRoot.resolve("fortuneboot-infrastructure/src/main/resources/db/migration/sqlite");
        List<String> mysqlScripts = java.nio.file.Files.list(mysqlDir)
                .map(path -> path.getFileName().toString())
                .sorted()
                .toList();
        List<String> sqliteScripts = java.nio.file.Files.list(sqliteDir)
                .map(path -> path.getFileName().toString())
                .sorted()
                .toList();
        assertThat(mysqlScripts).endsWith(
                "V1.8.0__finance_order_ledger.sql", "V1.9.0__upgrade_v1_9_0.sql", "V1.9.1__upgrade_v1_9_1.sql", "V1.9.2__upgrade_v1_9_2.sql", "V1.9.3__upgrade_v1_9_3.sql");
        assertThat(sqliteScripts).endsWith(
                "V1.8.0__finance_order_ledger.sql", "V1.9.0__upgrade_v1_9_0.sql", "V1.9.1__upgrade_v1_9_1.sql", "V1.9.2__upgrade_v1_9_2.sql", "V1.9.3__upgrade_v1_9_3.sql");
        assertThat(repoRoot.resolve("sql/fortune-update-v1.9.0.sql")).exists();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.9.1.sql")).exists();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.9.2.sql")).exists();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.9.3.sql")).exists();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.8.1.sql")).doesNotExist();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.8.2.sql")).doesNotExist();
        assertThat(repoRoot.resolve("sql/fortune-update-v1.8.3.sql")).doesNotExist();
    }

    @Test
    @DisplayName("M0-S2：匿名 /getConfig 返回 passwordRsaTransportSupported=true、默认时区 Asia/Shanghai、合法自定义时区原样返回、非法时区安全回退")
    void m0s2_getConfigExposesRsaTransportAndSafeTimezoneResolution() {
        String originalTimezone = fortuneBootConfig.getTimezone();
        Logger configLogger = (Logger) LoggerFactory.getLogger(FortuneBootConfig.class);
        Level originalLevel = configLogger.getLevel();
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        configLogger.addAppender(listAppender);
        try {
            ConfigDTO defaultConfig = loginRest.getConfig().getData();
            assertThat(defaultConfig).isNotNull();
            assertThat(defaultConfig.getPasswordRsaTransportSupported()).isTrue();
            assertThat(defaultConfig.getServerTimezone()).isEqualTo("Asia/Shanghai");

            fortuneBootConfig.setTimezone("America/New_York");
            ConfigDTO customZoneConfig = loginRest.getConfig().getData();
            assertThat(customZoneConfig.getPasswordRsaTransportSupported()).isTrue();
            assertThat(customZoneConfig.getServerTimezone()).isEqualTo("America/New_York");

            listAppender.list.clear();
            fortuneBootConfig.setTimezone("Invalid/Zone");
            ConfigDTO fallbackConfig = loginRest.getConfig().getData();
            assertThat(fallbackConfig.getPasswordRsaTransportSupported()).isTrue();
            assertThat(fallbackConfig.getServerTimezone()).isEqualTo("Asia/Shanghai");
            assertThat(listAppender.list)
                    .anyMatch(event -> event.getLevel() == Level.WARN
                            && event.getFormattedMessage().contains("Invalid/Zone")
                            && event.getFormattedMessage().contains("Asia/Shanghai"));

            fortuneBootConfig.setTimezone("   ");
            assertThat(loginRest.getConfig().getData().getServerTimezone()).isEqualTo("Asia/Shanghai");
        } finally {
            fortuneBootConfig.setTimezone(originalTimezone);
            configLogger.detachAppender(listAppender);
            listAppender.stop();
            configLogger.setLevel(originalLevel);
        }
    }

    @Test
    @DisplayName("M0-S3：ENV_OR_CONFIG / PERSISTED_SECRET_FILE / EPHEMERAL_MEMORY 三路径均输出 [RSA-KEY-AUDIT] 64 位小写 hex 公钥摘要且绝不泄露私钥")
    void m0s3_allThreeStartupKeyPathsLogPublicKeySha256WithoutLeakingPrivateKey(@TempDir Path tempDir) throws Exception {
        String originalPrivateKey = FortuneBootConfig.getRsaPrivateKey();
        String originalPublicKey = FortuneBootConfig.getRsaPublicKey();

        Logger configLogger = (Logger) LoggerFactory.getLogger(FortuneBootConfig.class);
        Level originalLevel = configLogger.getLevel();
        configLogger.setLevel(Level.INFO);
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        configLogger.addAppender(listAppender);

        FortuneBootConfig probeConfig = new FortuneBootConfig();
        try {
            // 1. ENV_OR_CONFIG 路径（同时验证 PEM 头尾与换行清理后摘要一致）
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair envPair = kpg.generateKeyPair();
            String envPriv = Base64.getEncoder().encodeToString(envPair.getPrivate().getEncoded());
            String envPub = Base64.getEncoder().encodeToString(envPair.getPublic().getEncoded());
            String pemWrappedPub = "-----BEGIN PUBLIC KEY-----\n"
                    + envPub.substring(0, 64) + "\r\n"
                    + envPub.substring(64)
                    + "\n-----END PUBLIC KEY-----\n";
            String expectedEnvHex = LocalSecretBootstrap.computeRsaPublicKeySha256Hex(envPub);
            assertThat(expectedEnvHex).matches("^[0-9a-f]{64}$");
            assertThat(LocalSecretBootstrap.computeRsaPublicKeySha256Hex(pemWrappedPub)).isEqualTo(expectedEnvHex);

            probeConfig.setRsaPrivateKey(envPriv);
            probeConfig.setRsaPublicKey(envPub);
            listAppender.list.clear();
            probeConfig.initEphemeralRsaKeysIfAbsent();
            assertAuditLogPresentAndPrivateKeyAbsent(listAppender.list, "ENV_OR_CONFIG", expectedEnvHex, envPriv);

            // 2. PERSISTED_SECRET_FILE 路径
            Path persistedSecretFile = tempDir.resolve("persisted/.fortuneboot-secrets.properties");
            probeConfig.setRsaPrivateKey("");
            probeConfig.setRsaPublicKey("");
            probeConfig.setSecretFile(persistedSecretFile.toString());
            probeConfig.setSecretPersistEnabled(true);
            listAppender.list.clear();
            probeConfig.initEphemeralRsaKeysIfAbsent();

            String persistedPriv = FortuneBootConfig.getRsaPrivateKey();
            String persistedPub = FortuneBootConfig.getRsaPublicKey();
            String expectedPersistedHex = LocalSecretBootstrap.computeRsaPublicKeySha256Hex(persistedPub);
            assertThat(expectedPersistedHex).matches("^[0-9a-f]{64}$");
            assertAuditLogPresentAndPrivateKeyAbsent(
                    listAppender.list, "PERSISTED_SECRET_FILE", expectedPersistedHex, persistedPriv);

            // 3. EPHEMERAL_MEMORY 路径
            probeConfig.setRsaPrivateKey(null);
            probeConfig.setRsaPublicKey(null);
            probeConfig.setSecretFile(tempDir.resolve("ephemeral/.fortuneboot-secrets.properties").toString());
            probeConfig.setSecretPersistEnabled(false);
            listAppender.list.clear();
            probeConfig.initEphemeralRsaKeysIfAbsent();

            String ephemeralPriv = FortuneBootConfig.getRsaPrivateKey();
            String ephemeralPub = FortuneBootConfig.getRsaPublicKey();
            String expectedEphemeralHex = LocalSecretBootstrap.computeRsaPublicKeySha256Hex(ephemeralPub);
            assertThat(expectedEphemeralHex).matches("^[0-9a-f]{64}$");
            assertAuditLogPresentAndPrivateKeyAbsent(
                    listAppender.list, "EPHEMERAL_MEMORY", expectedEphemeralHex, ephemeralPriv);
        } finally {
            probeConfig.setRsaPrivateKey(originalPrivateKey);
            probeConfig.setRsaPublicKey(originalPublicKey);
            configLogger.detachAppender(listAppender);
            listAppender.stop();
            configLogger.setLevel(originalLevel);
        }
    }

    @Test
    @DisplayName("M0-S6：FortuneBillQuery.billIds 批量主键过滤（200通过/501违规/非法元素抛103/SQLite真实3选2）与 FortuneAccountAdjustCommand title(50/51) & remark(512/513) 校验")
    void m0s6_billIdsBatchFilterAndAccountAdjustCommandValidation() {
        // 1. Validator 校验 FortuneBillQuery.billIds 上限 500 及既有集合 @Size 无回归
        FortuneBillQuery valid200Query = new FortuneBillQuery();
        valid200Query.setBookId(1L);
        valid200Query.setBillIds(LongStream.rangeClosed(1, 200).boxed().toList());
        assertThat(validator.validate(valid200Query)).isEmpty();

        FortuneBillQuery invalid501Query = new FortuneBillQuery();
        invalid501Query.setBookId(1L);
        invalid501Query.setBillIds(LongStream.rangeClosed(1, 501).boxed().toList());
        Set<ConstraintViolation<FortuneBillQuery>> billIdsViolations = validator.validate(invalid501Query);
        assertThat(billIdsViolations)
                .isNotEmpty()
                .anyMatch(v -> "billIds".equals(v.getPropertyPath().toString()));

        FortuneBillQuery existingSizeRegressionQuery = new FortuneBillQuery();
        existingSizeRegressionQuery.setBookId(1L);
        existingSizeRegressionQuery.setMemberIds(LongStream.rangeClosed(1, 501).boxed().toList());
        assertThat(validator.validate(existingSizeRegressionQuery))
                .isNotEmpty()
                .anyMatch(v -> "memberIds".equals(v.getPropertyPath().toString()));

        // 2. addQueryCondition() 非法元素（null / 0 / 负数）抛出 COMMON_REQUEST_PARAMETERS_INVALID(103)
        for (List<Long> badIds : List.of(Arrays.asList(1L, null), List.of(1L, 0L), List.of(-10L))) {
            FortuneBillQuery badQuery = new FortuneBillQuery();
            badQuery.setBookId(1L);
            badQuery.setBillIds(badIds);
            assertThatThrownBy(badQuery::addQueryCondition)
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        ApiException apiEx = (ApiException) ex;
                        assertThat(apiEx.getErrorCode()).isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);
                        assertThat(apiEx.getErrorCode().code()).isEqualTo(103);
                    });
        }

        // 3. SQLite 真实写入 3 笔账单，按其中 2 个 billId 分页检索精确返回 2 笔且 total == 2
        FortuneGroupVo group = createTestGroup("M0-S6批量账单组");
        Long groupId = group.getGroupId();
        Long bookId = group.getDefaultBookId();

        FortuneAccountAddCommand accCmd = new FortuneAccountAddCommand();
        accCmd.setGroupId(groupId);
        accCmd.setAccountName("M0测试主账户");
        accCmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        accCmd.setCurrencyCode("CNY");
        accCmd.setBalance(new BigDecimal("1000.00"));
        accCmd.setInitialBalance(new BigDecimal("1000.00"));
        accCmd.setCanExpense(Boolean.TRUE);
        accCmd.setCanIncome(Boolean.TRUE);
        accCmd.setCanTransferOut(Boolean.TRUE);
        accCmd.setCanTransferIn(Boolean.TRUE);
        accCmd.setInclude(Boolean.TRUE);
        accCmd.setEnable(Boolean.TRUE);
        accCmd.setSort(1);
        fortuneAccountService.add(accCmd);
        FortuneAccountEntity account = fortuneAccountRepo.list(new LambdaQueryWrapper<FortuneAccountEntity>()
                        .eq(FortuneAccountEntity::getGroupId, groupId)
                        .eq(FortuneAccountEntity::getAccountName, "M0测试主账户"))
                .getFirst();

        FortuneCategoryAddCommand catCmd = new FortuneCategoryAddCommand();
        catCmd.setBookId(bookId);
        catCmd.setCategoryName("M0日常餐饮");
        catCmd.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        catCmd.setParentId(-1L);
        catCmd.setEnable(Boolean.TRUE);
        FortuneCategoryModel category = fortuneCategoryService.add(catCmd);

        Long billId1 = addExpenseBill(bookId, account.getAccountId(), category.getCategoryId(), "早餐流水-1", "15.00");
        Long billId2 = addExpenseBill(bookId, account.getAccountId(), category.getCategoryId(), "午餐流水-2", "35.00");
        Long billId3 = addExpenseBill(bookId, account.getAccountId(), category.getCategoryId(), "晚餐流水-3", "50.00");

        FortuneBillQuery pickTwoQuery = new FortuneBillQuery();
        pickTwoQuery.setBookId(bookId);
        pickTwoQuery.setBillIds(List.of(billId1, billId3));
        PageDTO<FortuneBillBo> page = fortuneBillService.getPage(pickTwoQuery);
        assertThat(page.getTotal()).isEqualTo(2L);
        assertThat(page.getRows())
                .hasSize(2)
                .extracting(FortuneBillBo::getBillId)
                .containsExactlyInAnyOrder(billId1, billId3)
                .doesNotContain(billId2);

        // 4. FortuneAccountAdjustCommand title(50/51) 与既有 remark(512/513) 校验
        FortuneAccountAdjustCommand adjustValid = buildValidAdjustCommand();
        adjustValid.setTitle("调".repeat(50));
        adjustValid.setRemark("备".repeat(512));
        assertThat(validator.validate(adjustValid)).isEmpty();

        FortuneAccountAdjustCommand adjustTitle51 = buildValidAdjustCommand();
        adjustTitle51.setTitle("调".repeat(51));
        assertThat(validator.validate(adjustTitle51))
                .isNotEmpty()
                .anyMatch(v -> "title".equals(v.getPropertyPath().toString()));

        FortuneAccountAdjustCommand adjustRemark513 = buildValidAdjustCommand();
        adjustRemark513.setTitle("调".repeat(50));
        adjustRemark513.setRemark("备".repeat(513));
        assertThat(validator.validate(adjustRemark513))
                .isNotEmpty()
                .anyMatch(v -> "remark".equals(v.getPropertyPath().toString()));
    }

    private void assertAuditLogPresentAndPrivateKeyAbsent(List<ILoggingEvent> events,
                                                          String expectedSource,
                                                          String expectedPublicKeySha256,
                                                          String privateKeyMustNotAppear) {
        assertThat(privateKeyMustNotAppear).isNotBlank();
        assertThat(events)
                .anyMatch(event -> event.getLevel() == Level.INFO
                        && event.getFormattedMessage().contains("[RSA-KEY-AUDIT]")
                        && event.getFormattedMessage().contains("source=" + expectedSource)
                        && event.getFormattedMessage().contains(expectedPublicKeySha256));
        assertThat(events)
                .noneMatch(event -> event.getFormattedMessage().contains(privateKeyMustNotAppear)
                        || (event.getMessage() != null && event.getMessage().contains(privateKeyMustNotAppear)));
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

    private Long addExpenseBill(Long bookId, Long accountId, Long categoryId, String title, String amount) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setTitle(title);
        cmd.setTradeTime(LocalDateTime.now());
        cmd.setAmount(new BigDecimal(amount));
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setCategoryAmountPair(List.of(new CategoryAmountDTO(categoryId, new BigDecimal(amount))));
        return fortuneBillService.add(cmd);
    }

    private FortuneAccountAdjustCommand buildValidAdjustCommand() {
        FortuneAccountAdjustCommand cmd = new FortuneAccountAdjustCommand();
        cmd.setBookId(1L);
        cmd.setAccountId(1L);
        cmd.setBalance(new BigDecimal("500.00"));
        cmd.setTradeTime(LocalDateTime.now());
        return cmd;
    }
}
