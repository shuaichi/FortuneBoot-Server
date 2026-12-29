package com.fortuneboot.audit;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.common.AvatarStorageModeEnum;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.enums.fortune.DepositDayCountEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.dao.system.SysUserAvatarMapper;
import com.fortuneboot.domain.command.fortune.deposit.DepositScheduleCommand;
import com.fortuneboot.domain.command.system.AvatarStorageConfigUpdateCommand;
import com.fortuneboot.domain.dto.system.AvatarStorageConfigDTO;
import com.fortuneboot.domain.dto.system.AvatarStorageMigrateResultDTO;
import com.fortuneboot.domain.dto.user.AppPairingInfoDTO;
import com.fortuneboot.domain.entity.system.SysUserAvatarEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.system.ConfigQuery;
import com.fortuneboot.domain.vo.fortune.deposit.DepositScheduleInstallment;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePlan;
import com.fortuneboot.infrastructure.config.FortuneTlsPinningAuditor;
import com.fortuneboot.infrastructure.config.natives.JacksonNativeConfig;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.infrastructure.user.web.RoleInfo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.rest.system.AvatarAccessRest;
import com.fortuneboot.rest.system.SysConfigRest;
import com.fortuneboot.rest.system.SysProfileRest;
import com.fortuneboot.service.fortune.deposit.DepositScheduleCalculator;
import com.fortuneboot.service.system.AppPairingInfoService;
import com.fortuneboot.service.system.AvatarStorageService;
import com.fortuneboot.service.system.ConfigApplicationService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("v1.9.1 存单异日次月起付与总额守恒、头像双模沙箱存储与 App 安全配对综合门禁测试")
class FortuneDepositPayDayAndAvatarPairingSqliteTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private DepositScheduleCalculator depositScheduleCalculator;

    @Autowired
    private AvatarStorageService avatarStorageService;

    @Autowired
    private AvatarAccessRest avatarAccessRest;

    @Autowired
    private SysConfigRest sysConfigRest;

    @Autowired
    private SysProfileRest sysProfileRest;

    @Autowired
    private ConfigApplicationService configApplicationService;

    @Autowired
    private SysUserAvatarMapper sysUserAvatarMapper;

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @AfterEach
    void resetContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("存单异日固定付息：6月15日/25日存+20日付、1月15日存+31日付（跨平/闰年2月）均次月起付，且 30/360 累计总息精确守恒 2400.00")
    void depositCustomPayDay_nextMonthStart_andThirty360TotalConservation() {
        // 1) 群友核心反馈场景：2026-06-15 起存 12 个月，按月付息，固定 20 日付息
        DepositSchedulePlan p0615 = depositScheduleCalculator.calculate(buildScheduleCmd(
                LocalDate.of(2026, 6, 15), 12, 20, DepositDayCountEnum.THIRTY_360));
        assertThat(p0615.getInstallmentCount()).isEqualTo(12);
        assertThat(p0615.getTotalInterest()).isEqualByComparingTo("2400.00");

        DepositScheduleInstallment first0615 = p0615.getInstallments().get(0);
        assertThat(first0615.getPeriodStart()).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(first0615.getDueDate()).isEqualTo(LocalDate.of(2026, 7, 20));
        assertThat(first0615.getDays()).isEqualTo(35);

        DepositScheduleInstallment last0615 = p0615.getInstallments().get(11);
        assertThat(last0615.getPeriodStart()).isEqualTo(LocalDate.of(2027, 5, 20));
        assertThat(last0615.getDueDate()).isEqualTo(LocalDate.of(2027, 6, 15));
        assertThat(last0615.getDays()).isEqualTo(26);
        assertThat(sumInstallmentInterests(p0615)).isEqualByComparingTo("2400.00");

        // Actual/360 下全年累计实际天数恰为 365 天
        DepositSchedulePlan p0615Act360 = depositScheduleCalculator.calculate(buildScheduleCmd(
                LocalDate.of(2026, 6, 15), 12, 20, DepositDayCountEnum.ACTUAL_360));
        assertThat(p0615Act360.getInstallmentCount()).isEqualTo(12);
        int totalDays0615 = p0615Act360.getInstallments().stream().mapToInt(DepositScheduleInstallment::getDays).sum();
        assertThat(totalDays0615).isEqualTo(365);
        assertThat(p0615Act360.getTotalInterest()).isEqualByComparingTo(sumInstallmentInterests(p0615Act360));

        // 2) 2026-06-25 起存（晚于当月 20 日），按月付息，固定 20 日付息 -> 首期仍为 2026-07-20 (25 天)
        DepositSchedulePlan p0625 = depositScheduleCalculator.calculate(buildScheduleCmd(
                LocalDate.of(2026, 6, 25), 12, 20, DepositDayCountEnum.THIRTY_360));
        assertThat(p0625.getInstallmentCount()).isEqualTo(13);
        assertThat(p0625.getInstallments().get(0).getDueDate()).isEqualTo(LocalDate.of(2026, 7, 20));
        assertThat(p0625.getInstallments().get(0).getDays()).isEqualTo(25);
        assertThat(p0625.getInstallments().get(12).getDueDate()).isEqualTo(LocalDate.of(2027, 6, 25));
        assertThat(p0625.getInstallments().get(12).getDays()).isEqualTo(5);
        assertThat(p0625.getTotalInterest()).isEqualByComparingTo("2400.00");
        assertThat(sumInstallmentInterests(p0625)).isEqualByComparingTo("2400.00");

        // 3) 2026-01-15（平年 2 月 28 天）+ 31 日付息：首期 2026-02-28，中间整月恒为 200.00，总额严格守恒 2400.00
        DepositSchedulePlan p0115NonLeap = depositScheduleCalculator.calculate(buildScheduleCmd(
                LocalDate.of(2026, 1, 15), 12, 31, DepositDayCountEnum.THIRTY_360));
        assertThat(p0115NonLeap.getInstallmentCount()).isEqualTo(12);
        assertThat(p0115NonLeap.getInstallments().get(0).getDueDate()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(p0115NonLeap.getInstallments().get(1).getDueDate()).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(p0115NonLeap.getInstallments().get(1).getInterestAmount()).isEqualByComparingTo("200.00");
        assertThat(p0115NonLeap.getTotalInterest()).isEqualByComparingTo("2400.00");
        assertThat(sumInstallmentInterests(p0115NonLeap)).isEqualByComparingTo("2400.00");

        // 4) 2028-01-15（闰年 2 月 29 天）+ 31 日付息：首期 2028-02-29，总额同样严格守恒 2400.00
        DepositSchedulePlan p0115Leap = depositScheduleCalculator.calculate(buildScheduleCmd(
                LocalDate.of(2028, 1, 15), 12, 31, DepositDayCountEnum.THIRTY_360));
        assertThat(p0115Leap.getInstallmentCount()).isEqualTo(12);
        assertThat(p0115Leap.getInstallments().get(0).getDueDate()).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(p0115Leap.getTotalInterest()).isEqualByComparingTo("2400.00");
        assertThat(sumInstallmentInterests(p0115Leap)).isEqualByComparingTo("2400.00");
    }

    @Test
    @DisplayName("头像双模存储：DATABASE 默认与沙箱磁盘热切换、三级零 404 回退、ETag 304、目录穿越与 tls 保留目录硬拦截及超管一键迁移")
    void avatarDualModeStorage_threeTierFallback_sandboxSecurity_andSuperAdminMigration(@TempDir Path tempDir) throws Exception {
        String previousBaseDir = FortuneBootConfig.getFileBaseDir();
        FortuneBootConfig fortuneConfig = new FortuneBootConfig();
        Path isolatedRoot = tempDir.resolve("fortuneboot-root");
        Files.createDirectories(isolatedRoot);
        fortuneConfig.setFileBaseDir(isolatedRoot.toString());

        SysUserEntity adminBefore = sysUserRepo.getById(1L);
        String originalAdminAvatar = adminBefore != null ? adminBefore.getAvatar() : "";

        try {
            // 1a. 第一重防线（@PreAuthorize 权限门禁）：无 system:config:* 权限的普通用户直接被 Spring Security AccessDeniedException 拦截
            bindLoginUser(2L, "normal_user", false, Set.of());
            assertThatThrownBy(() -> sysConfigRest.getAvatarStorageConfig())
                    .isInstanceOf(AccessDeniedException.class);

            // 1b. 第二重防线（loginUser.isAdmin() 超管门禁）：即便普通管理员被授予了 system:config:list/edit 权限，仍被业务层超管校验硬阻断！
            bindLoginUser(3L, "delegated_config_operator", false, Set.of("system:config:list", "system:config:edit"));
            assertThatThrownBy(() -> sysConfigRest.getAvatarStorageConfig())
                    .isInstanceOf(ApiException.class);
            AvatarStorageConfigUpdateCommand illegalByNormal = new AvatarStorageConfigUpdateCommand();
            illegalByNormal.setStorageMode("LOCAL_DISK");
            illegalByNormal.setDiskSubDir("attachment/avatar");
            assertThatThrownBy(() -> sysConfigRest.updateAvatarStorageConfig(illegalByNormal))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> sysConfigRest.migrateAvatarStorage())
                    .isInstanceOf(ApiException.class);

            var normalVisibleConfigs = configApplicationService.getConfigList(new ConfigQuery()).getRows();
            assertThat(normalVisibleConfigs)
                    .noneMatch(c -> ConfigKeyEnum.isSuperAdminAvatarStorageKey(c.getConfigKey()));

            // 2. 切换为超管：校验目录穿越、非法字符与 tls 保留子目录硬拦截
            bindLoginUser(1L, "admin", true, RoleInfo.ADMIN_PERMISSIONS);
            for (String badSubDir : List.of("../outside", "../../etc", "tls", "tls/certs", "attachment/../tls", ".hidden", "a\\b")) {
                AvatarStorageConfigUpdateCommand badCmd = new AvatarStorageConfigUpdateCommand();
                badCmd.setStorageMode("LOCAL_DISK");
                badCmd.setDiskSubDir(badSubDir);
                assertThatThrownBy(() -> sysConfigRest.updateAvatarStorageConfig(badCmd))
                        .as("非法子路径必须被硬阻断: %s", badSubDir)
                        .isInstanceOf(ApiException.class);
            }

            // 校验读取端文件名正则与扩展名白名单拦截
            for (String badFile : List.of("../secret.png", "a..b.png", "xss.svg", "xss.html", ".env.png", "bad$name.png")) {
                ResponseEntity<byte[]> resp = avatarAccessRest.getAvatar(badFile, new MockHttpServletRequest());
                assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(resp.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
            }

            // 3. 默认 DATABASE 模式上传头像（含中文原始文件名自动清洗为安全 ASCII 文件名）
            AvatarStorageConfigUpdateCommand setDbCmd = new AvatarStorageConfigUpdateCommand();
            setDbCmd.setStorageMode(AvatarStorageModeEnum.DATABASE.getValue());
            setDbCmd.setDiskSubDir("attachment/avatar");
            AvatarStorageConfigDTO cfgDb = sysConfigRest.updateAvatarStorageConfig(setDbCmd).getData();
            assertThat(cfgDb.getStorageMode()).isEqualTo("DATABASE");
            assertThat(cfgDb.getBaseRootDir()).isEqualTo(isolatedRoot.toAbsolutePath().normalize().toString());

            byte[] dbPngBytes = new byte[]{(byte) 0x89, 'P', 'G', 'N', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
            dbPngBytes[2] = 'N';
            dbPngBytes[3] = 'G';
            MockMultipartFile chineseNamedAvatar = new MockMultipartFile(
                    "avatarfile", "我的新头像 (2026).png", "image/png", dbPngBytes);
            String dbAvatarUrl = sysProfileRest.avatar(chineseNamedAvatar).getData().getImgUrl();
            assertThat(dbAvatarUrl).startsWith("/profile/avatar/");
            String dbFileName = dbAvatarUrl.substring("/profile/avatar/".length());
            assertThat(AvatarStorageService.isValidSafeAvatarFileName(dbFileName)).isTrue();

            // sys_user.avatar 仅存短路径，二进制存于 sys_user_avatar 表
            assertThat(sysUserRepo.getById(1L).getAvatar()).isEqualTo(dbAvatarUrl);
            SysUserAvatarEntity savedInDb = sysUserAvatarMapper.selectById(dbFileName);
            assertThat(savedInDb).isNotNull();
            assertThat(savedInDb.getFileData()).isEqualTo(dbPngBytes);

            // 动态读取验证强缓存响应头与 ETag 304
            ResponseEntity<byte[]> read200 = avatarAccessRest.getAvatar(dbFileName, new MockHttpServletRequest());
            assertThat(read200.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(read200.getBody()).isEqualTo(dbPngBytes);
            assertThat(read200.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(read200.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL))
                    .contains("public", "max-age=2592000", "immutable");
            String etag = read200.getHeaders().getETag();
            assertThat(etag).isNotBlank();

            MockHttpServletRequest req304 = new MockHttpServletRequest();
            req304.addHeader(HttpHeaders.IF_NONE_MATCH, etag);
            ResponseEntity<byte[]> read304 = avatarAccessRest.getAvatar(dbFileName, req304);
            assertThat(read304.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
            assertThat(read304.getBody()).isNull();

            // 4. 在历史旧目录 /profile/avatar 放置存量老头像，并切换主存储为 LOCAL_DISK (attachment/avatar)
            Path legacyAvatarDir = isolatedRoot.resolve("profile/avatar");
            Files.createDirectories(legacyAvatarDir);
            String legacyFileName = "20250101120000_legacy_aabbccddeeff00112233445566778899.jpg";
            byte[] legacyJpgBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 9, 8, 7};
            Files.write(legacyAvatarDir.resolve(legacyFileName), legacyJpgBytes);

            AvatarStorageConfigUpdateCommand setDiskCmd = new AvatarStorageConfigUpdateCommand();
            setDiskCmd.setStorageMode(AvatarStorageModeEnum.LOCAL_DISK.getValue());
            setDiskCmd.setDiskSubDir("attachment/avatar");
            AvatarStorageConfigDTO cfgDisk = sysConfigRest.updateAvatarStorageConfig(setDiskCmd).getData();
            assertThat(cfgDisk.getStorageMode()).isEqualTo("LOCAL_DISK");
            assertThat(cfgDisk.getEffectiveDiskDir())
                    .isEqualTo(isolatedRoot.resolve("attachment/avatar").toAbsolutePath().normalize().toString());

            // 切换后未迁移前：DB 里的头像（二级回退）与历史 /profile/avatar 老头像（三级回退）均零 404 正常读取！
            assertThat(avatarAccessRest.getAvatar(dbFileName, new MockHttpServletRequest()).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            ResponseEntity<byte[]> legacyRead = avatarAccessRest.getAvatar(legacyFileName, new MockHttpServletRequest());
            assertThat(legacyRead.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(legacyRead.getBody()).isEqualTo(legacyJpgBytes);

            // 5. 超管执行「一键将存量头像迁移至当前存储介质（LOCAL_DISK）」
            AvatarStorageMigrateResultDTO migrateToDisk = sysConfigRest.migrateAvatarStorage().getData();
            assertThat(migrateToDisk.getTargetMode()).isEqualTo("LOCAL_DISK");
            assertThat(migrateToDisk.getFailedCount()).isZero();
            assertThat(Files.readAllBytes(isolatedRoot.resolve("attachment/avatar").resolve(dbFileName)))
                    .isEqualTo(dbPngBytes);
            assertThat(Files.readAllBytes(isolatedRoot.resolve("attachment/avatar").resolve(legacyFileName)))
                    .isEqualTo(legacyJpgBytes);

            // 6. 切回 DATABASE 并一键迁移，验证历史磁盘老头像也被完整收入 sys_user_avatar BLOB 表
            sysConfigRest.updateAvatarStorageConfig(setDbCmd);
            AvatarStorageMigrateResultDTO migrateToDb = sysConfigRest.migrateAvatarStorage().getData();
            assertThat(migrateToDb.getTargetMode()).isEqualTo("DATABASE");
            assertThat(migrateToDb.getFailedCount()).isZero();
            SysUserAvatarEntity migratedLegacyInDb = sysUserAvatarMapper.selectById(legacyFileName);
            assertThat(migratedLegacyInDb).isNotNull();
            assertThat(migratedLegacyInDb.getFileData()).isEqualTo(legacyJpgBytes);
        } finally {
            if (adminBefore != null) {
                adminBefore.setAvatar(originalAdminAvatar);
                sysUserRepo.updateById(adminBefore);
            }
            FortuneBootConfig.restoreRawFileBaseDir(previousBaseDir);
        }
    }

    @Test
    @DisplayName("App 配对安全端点：匿名访问硬阻断，已登录用户可从 JVM KeyStore / PEM 证书 / 环境变量精确提取 64 位 SHA-256 指纹，且新类型全量覆盖 GraalVM 反射")
    void appPairingEndpoint_authenticatedOnly_liveCertExtraction_andGraalVmHints(@TempDir Path tempDir) throws Exception {
        // 1. 通过真实 Spring Security FilterChain 验证匿名请求 /system/user/profile/appPairingInfo 被硬拦截（严禁匿名暴露）
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
        mockMvc.perform(get("/system/user/profile/appPairingInfo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(200)));

        // 2. 生成自签证书测试 PEM 模式、PKCS12 KeyStore 模式与环境变量模式提取 64 位指纹一致性
        Path repoRoot = resolveRepoRoot();
        Path dataDir = tempDir.resolve("pairing-tls-data");
        Path fileBaseDir = dataDir.resolve("fortuneboot");
        Files.createDirectories(fileBaseDir);

        ProcessBuilder pb = new ProcessBuilder(
                "/bin/sh",
                repoRoot.resolve("docker-entrypoint.sh").toAbsolutePath().toString(),
                "/bin/sh", "-c", "true");
        pb.environment().put("DATA_DIR", dataDir.toAbsolutePath().toString());
        pb.environment().put("FILE_BASE_DIR", fileBaseDir.toAbsolutePath().toString());
        Process proc = pb.start();
        assertThat(proc.waitFor()).isZero();

        Path certPemPath = dataDir.resolve("tls/server.crt").toRealPath();
        Path keyPemPath = dataDir.resolve("tls/server.key").toRealPath();
        String expectedFp64 = FortuneTlsPinningAuditor.computeCertificateDerSha256Hex(certPemPath);
        assertThat(expectedFp64).matches("^[0-9a-f]{64}$");

        // 2a. JVM PEM 证书实时提取
        MockEnvironment pemEnv = new MockEnvironment()
                .withProperty("server.ssl.enabled", "true")
                .withProperty("server.port", "8443")
                .withProperty("server.ssl.certificate", "file:" + certPemPath);
        AppPairingInfoDTO pemInfo = new AppPairingInfoService(pemEnv).getAppPairingInfo();
        assertThat(pemInfo.isTlsActive()).isTrue();
        assertThat(pemInfo.getFingerprintSource()).isEqualTo("JVM_PEM_CERT");
        assertThat(pemInfo.getCertSha256Fingerprint()).isEqualTo(expectedFp64);
        assertThat(pemInfo.getOob8()).isEqualTo(expectedFp64.substring(56).toUpperCase());

        // 2b. JVM PKCS12 KeyStore 实时提取（优先级高于 PEM）
        Path p12Path = tempDir.resolve("server.p12");
        buildPkcs12FromPem(certPemPath, keyPemPath, p12Path, "changeit");
        MockEnvironment ksEnv = new MockEnvironment()
                .withProperty("server.ssl.enabled", "true")
                .withProperty("server.port", "8443")
                .withProperty("server.ssl.key-store", "file:" + p12Path)
                .withProperty("server.ssl.key-store-type", "PKCS12")
                .withProperty("server.ssl.key-store-password", "changeit");
        AppPairingInfoDTO ksInfo = new AppPairingInfoService(ksEnv).getAppPairingInfo();
        assertThat(ksInfo.isTlsActive()).isTrue();
        assertThat(ksInfo.getFingerprintSource()).isEqualTo("JVM_KEYSTORE");
        assertThat(ksInfo.getCertSha256Fingerprint()).isEqualTo(expectedFp64);

        // 2c. FORTUNEBOOT_TLS_CERT_SHA256 环境变量提取
        MockEnvironment envInjected = new MockEnvironment()
                .withProperty("server.ssl.enabled", "false")
                .withProperty("FORTUNEBOOT_TLS_CERT_SHA256", expectedFp64.toUpperCase());
        AppPairingInfoDTO envInfo = new AppPairingInfoService(envInjected).getAppPairingInfo();
        assertThat(envInfo.isTlsActive()).isTrue();
        assertThat(envInfo.getFingerprintSource()).isEqualTo("ENV_SHA256");
        assertThat(envInfo.getCertSha256Fingerprint()).isEqualTo(expectedFp64);

        // 2d. 已登录用户通过 SysProfileRest 正常调用
        bindLoginUser(1L, "admin", true, RoleInfo.ADMIN_PERMISSIONS);
        assertThat(sysProfileRest.appPairingInfo().getData()).isNotNull();

        // 3. 验证 GraalVM 25 JacksonReflectionRegistrar 已自动覆盖全部新增实体、DTO、Command 及其一维数组 T[]
        RuntimeHints hints = new RuntimeHints();
        new JacksonNativeConfig.JacksonReflectionRegistrar()
                .registerHints(hints, Thread.currentThread().getContextClassLoader());
        for (Class<?> clazz : List.of(
                SysUserAvatarEntity.class,
                AvatarStorageConfigDTO.class,
                AvatarStorageConfigUpdateCommand.class,
                AvatarStorageMigrateResultDTO.class,
                AppPairingInfoDTO.class,
                SysUserAvatarEntity[].class,
                AvatarStorageConfigDTO[].class,
                AppPairingInfoDTO[].class
        )) {
            assertThat(RuntimeHintsPredicates.reflection().onType(clazz)).accepts(hints);
        }
    }

    private static DepositScheduleCommand buildScheduleCmd(LocalDate startDate,
                                                           int termMonths,
                                                           int payDay,
                                                           DepositDayCountEnum dayCountEnum) {
        return DepositScheduleCommand.builder()
                .principal(new BigDecimal("100000.00"))
                .annualRate(new BigDecimal("2.4000"))
                .startDate(startDate)
                .termMonths(termMonths)
                .interestType(DepositInterestTypeEnum.PERIODIC.getValue())
                .payFrequency(DepositPayFrequencyEnum.MONTHLY.getValue())
                .payDay(payDay)
                .dayCountType(dayCountEnum.getValue())
                .currencyCode("CNY")
                .build();
    }

    private static BigDecimal sumInstallmentInterests(DepositSchedulePlan plan) {
        return plan.getInstallments().stream()
                .map(DepositScheduleInstallment::getInterestAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void bindLoginUser(Long userId, String username, boolean isAdmin, Set<String> permissions) {
        RoleInfo roleInfo = isAdmin
                ? new RoleInfo(RoleInfo.ADMIN_ROLE_ID, RoleInfo.ADMIN_ROLE_KEY, DataScopeEnum.ALL, RoleInfo.ADMIN_PERMISSIONS, Set.of())
                : new RoleInfo(2L, "common", DataScopeEnum.ALL, permissions, Set.of());
        SystemLoginUser user = new SystemLoginUser(userId, isAdmin, username, "", roleInfo);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, new ArrayList<>()));
    }

    private static void buildPkcs12FromPem(Path certPemPath, Path keyPemPath, Path p12Out, String password) throws Exception {
        X509Certificate cert;
        try (var in = Files.newInputStream(certPemPath)) {
            cert = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
        String keyPem = Files.readString(keyPemPath, StandardCharsets.UTF_8)
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s+", "");
        byte[] keyDer = Base64.getDecoder().decode(keyPem);
        PrivateKey privateKey = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(keyDer));

        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, password.toCharArray());
        ks.setKeyEntry("fortuneboot-tls", privateKey, password.toCharArray(), new Certificate[]{cert});
        try (OutputStream out = Files.newOutputStream(p12Out)) {
            ks.store(out, password.toCharArray());
        }
    }

    private static Path resolveRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.exists(cwd.resolve("docker-entrypoint.sh"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.exists(parent.resolve("docker-entrypoint.sh"))) {
            return parent;
        }
        throw new IllegalStateException("Cannot locate FortuneBoot-Server root from " + cwd);
    }
}
