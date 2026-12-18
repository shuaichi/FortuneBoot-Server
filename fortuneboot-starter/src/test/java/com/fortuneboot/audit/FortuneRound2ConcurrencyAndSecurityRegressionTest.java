package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.enums.common.UserStatusEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.dao.fortune.FortuneBalanceSnapshotMapper;
import com.fortuneboot.dao.fortune.FortuneBillExtraMapper;
import com.fortuneboot.dao.fortune.FortuneBillMapper;
import com.fortuneboot.dao.fortune.FortuneCategoryRelationMapper;
import com.fortuneboot.dao.fortune.FortuneFileMapper;
import com.fortuneboot.dao.fortune.FortuneFinanceOrderMapper;
import com.fortuneboot.dao.fortune.FortuneMemberRelationMapper;
import com.fortuneboot.dao.fortune.FortuneTagRelationMapper;
import com.fortuneboot.dao.system.SysUserMapper;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand;
import com.fortuneboot.domain.command.fortune.order.FinanceOrderCreateCommand;
import com.fortuneboot.domain.command.user.UpdateUserAvatarCommand;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.FortuneGroupQuery;
import com.fortuneboot.domain.query.system.SearchUserQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGroupVo;
import com.fortuneboot.domain.vo.fortune.order.FinanceOrderMutationVo;
import com.fortuneboot.factory.fortune.model.FortuneCategoryModel;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.fortuneboot.infrastructure.config.captcha.SvgCaptchaUtil;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.rest.fortune.FortuneGroupRest;
import com.fortuneboot.rest.system.SysProfileRest;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneFileService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortuneUserGroupRelationService;
import com.fortuneboot.service.fortune.importer.FortuneBillImportResponse;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.fortune.order.FinanceOrderMutationService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.login.command.LoginCommand;
import com.fortuneboot.service.system.UserApplicationService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("第二轮 P0/P1 深度并发账务、防爆破、资源配额与 DAO 边界回归测试套件")
class FortuneRound2ConcurrencyAndSecurityRegressionTest extends AbstractSqliteIntegrationTest {

    private static final DateTimeFormatter IMPORT_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortuneBillImportService fortuneBillImportService;
    @Autowired
    private FinanceOrderMutationService financeOrderMutationService;
    @Autowired
    private FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;
    @Autowired
    private FortuneFileService fortuneFileService;
    @Autowired
    private FortuneUserGroupRelationService fortuneUserGroupRelationService;
    @Autowired
    private UserApplicationService userApplicationService;
    @Autowired
    private LoginService loginService;
    @Autowired
    private CacheService cacheService;
    @Autowired
    private SysUserRepo sysUserRepo;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private FortuneBalanceSnapshotMapper fortuneBalanceSnapshotMapper;
    @Autowired
    private FortuneBillMapper fortuneBillMapper;
    @Autowired
    private FortuneFinanceOrderMapper fortuneFinanceOrderMapper;
    @Autowired
    private FortuneBillExtraMapper fortuneBillExtraMapper;
    @Autowired
    private FortuneCategoryRelationMapper fortuneCategoryRelationMapper;
    @Autowired
    private FortuneFileMapper fortuneFileMapper;
    @Autowired
    private FortuneMemberRelationMapper fortuneMemberRelationMapper;
    @Autowired
    private FortuneTagRelationMapper fortuneTagRelationMapper;
    @Autowired
    private Clock clock;

    private Long groupId;
    private Long bookId;
    private Long cnyAccountId;
    private Long cnySecondAccountId;
    private FortuneCategoryModel expenseCategory;

    @BeforeEach
    void setUp() {
        authenticateAs(1L, "admin", true);

        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName("R2回归组-" + System.nanoTime());
        gCmd.setDefaultCurrency("CNY");
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);

        FortuneGroupQuery gQuery = new FortuneGroupQuery();
        gQuery.setPageSize(100);
        FortuneGroupVo createdGroup = fortuneGroupService.getFortuneGroupPage(gQuery).getRows().stream()
                .filter(g -> g.getGroupName().equals(gCmd.getGroupName()))
                .findFirst()
                .orElseThrow();
        groupId = createdGroup.getGroupId();
        bookId = createdGroup.getDefaultBookId();

        cnyAccountId = createAccount(groupId, "R2主卡", "CNY", new BigDecimal("1000.00"));
        cnySecondAccountId = createAccount(groupId, "R2副卡", "CNY", new BigDecimal("500.00"));
        expenseCategory = createCategory(bookId, "差旅餐饮", CategoryTypeEnum.EXPENSE.getValue(), -1L);
    }

    @AfterEach
    void tearDown() {
        if (groupId != null) {
            authenticateAs(1L, "admin", true);
            if (fortuneGroupService.getByGroupId(groupId) != null) {
                fortuneGroupService.removeForAccountDeletion(groupId);
            }
            groupId = null;
        }
    }

    @Test
    @DisplayName("[P0-1] Excel 批量混合导入「含手续费普通账单 + OrderV2 垫付单 + 尾部普通账单」后每日余额快照零偏差")
    void mixedExcelImportWithExtrasAndOrderV2_rebuildsExactDailySnapshotsAfterRelationsSaved() throws Exception {
        FinanceOrderCreateCommand orderCmd = new FinanceOrderCreateCommand();
        orderCmd.setBookId(bookId);
        orderCmd.setRequestId(UUID.randomUUID().toString());
        orderCmd.setTitle("R2出差报销单");
        orderCmd.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
        orderCmd.setCounterpartyName("公司财务");
        FinanceOrderMutationVo createdOrder = financeOrderMutationService.executeCreate(orderCmd, orderCmd.getRequestId());

        LocalDate today = LocalDate.now(clock);
        LocalDate dMinus3 = today.minusDays(3);
        LocalDate dMinus2 = today.minusDays(2);
        LocalDate dMinus1 = today.minusDays(1);

        // 将测试账户创建时间回拨至历史导入起始日前，满足快照引擎 accountExistsOn(snapshotDate) 的生命周期约束
        fortuneAccountRepo.lambdaUpdate()
                .eq(FortuneAccountEntity::getAccountId, cnyAccountId)
                .set(FortuneAccountEntity::getCreateTime, dMinus3.minusDays(5).atStartOfDay())
                .update();

        byte[] templateBytes = fortuneBillImportService.template();
        byte[] importBytes;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(templateBytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            for (int idx = sheet.getLastRowNum(); idx > 0; idx--) {
                Row existing = sheet.getRow(idx);
                if (existing != null) {
                    sheet.removeRow(existing);
                }
            }
            // 第1行(T-3): 普通支出 100.00 + 手续费 5.00 -> 净扣减 105.00，当日收盘应为 895.00
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("机票预订含手续费");
            r1.createCell(1).setCellValue(dMinus3.atTime(10, 0).format(IMPORT_TIME_FMT));
            r1.createCell(2).setCellValue("支出");
            r1.createCell(3).setCellValue("R2主卡");
            r1.createCell(7).setCellValue("差旅餐饮:100.00");
            r1.createCell(11).setCellValue("是");
            r1.createCell(12).setCellValue("是");
            r1.createCell(14).setCellValue("手续费:5.00:转出账户:差旅餐饮:出票服务费");

            // 第2行(T-2): OrderV2 垫付 200.00 -> 净扣减 200.00，当日收盘应为 695.00
            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue("酒店垫付");
            r2.createCell(1).setCellValue(dMinus2.atTime(14, 0).format(IMPORT_TIME_FMT));
            r2.createCell(2).setCellValue("垫付");
            r2.createCell(3).setCellValue("R2主卡");
            r2.createCell(5).setCellValue(String.valueOf(createdOrder.getOrderId()));
            r2.createCell(7).setCellValue("差旅餐饮:200.00");
            r2.createCell(11).setCellValue("是");
            r2.createCell(12).setCellValue("是");

            // 第3行(T-1): 单据行之后的普通支出 50.00 -> 净扣减 50.00，当日收盘应为 645.00
            Row r3 = sheet.createRow(3);
            r3.createCell(0).setCellValue("返程打车");
            r3.createCell(1).setCellValue(dMinus1.atTime(18, 30).format(IMPORT_TIME_FMT));
            r3.createCell(2).setCellValue("支出");
            r3.createCell(3).setCellValue("R2主卡");
            r3.createCell(7).setCellValue("差旅餐饮:50.00");
            r3.createCell(11).setCellValue("是");
            r3.createCell(12).setCellValue("是");

            wb.write(out);
            importBytes = out.toByteArray();
        }

        MockMultipartFile excelFile = new MockMultipartFile(
                "file", "mixed_import.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                importBytes);
        FortuneBillImportResponse resp = fortuneBillImportService.importByExcel(bookId, excelFile);
        assertThat(resp.isSuccess()).isTrue();
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("645.00");

        Map<LocalDate, BigDecimal> snapshots = fortuneBalanceSnapshotRepo.list(
                        new LambdaQueryWrapper<FortuneBalanceSnapshotEntity>()
                                .eq(FortuneBalanceSnapshotEntity::getAccountId, cnyAccountId))
                .stream()
                .collect(Collectors.toMap(
                        FortuneBalanceSnapshotEntity::getSnapshotDate,
                        FortuneBalanceSnapshotEntity::getBalance));

        assertThat(snapshots.get(dMinus3)).isEqualByComparingTo("895.00");
        assertThat(snapshots.get(dMinus2)).isEqualByComparingTo("695.00");
        assertThat(snapshots.get(dMinus1)).isEqualByComparingTo("645.00");
        assertThat(snapshots.get(today)).isEqualByComparingTo("645.00");
    }

    @Test
    @DisplayName("[P1-3] 正向与反向账户转账按 accountId 升序加锁更新且冲销后余额严格守恒")
    void bidirectionalTransferAndRemove_preservesExactBalancesUnderOrderedLocking() {
        // 先执行大 ID -> 小 ID 的反向转账（cnySecondAccountId -> cnyAccountId）
        FortuneBillAddCommand reverseTransfer = new FortuneBillAddCommand();
        reverseTransfer.setBookId(bookId);
        reverseTransfer.setTitle("反向转账防死锁验证");
        reverseTransfer.setTradeTime(LocalDateTime.now());
        reverseTransfer.setBillType(BillTypeEnum.TRANSFER.getValue());
        reverseTransfer.setAccountId(cnySecondAccountId);
        reverseTransfer.setToAccountId(cnyAccountId);
        reverseTransfer.setAmount(new BigDecimal("120.00"));
        reverseTransfer.setConfirm(Boolean.TRUE);
        reverseTransfer.setInclude(Boolean.TRUE);
        fortuneBillService.add(reverseTransfer);

        assertThat(fortuneAccountRepo.getById(cnySecondAccountId).getBalance()).isEqualByComparingTo("380.00");
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("1120.00");

        Long transferBillId = fortuneBillService.getPage(buildBillQuery()).getRows().stream()
                .filter(b -> "反向转账防死锁验证".equals(b.getTitle()))
                .findFirst()
                .orElseThrow()
                .getBillId();
        fortuneBillService.remove(bookId, transferBillId);

        assertThat(fortuneAccountRepo.getById(cnySecondAccountId).getBalance()).isEqualByComparingTo("500.00");
        assertThat(fortuneAccountRepo.getById(cnyAccountId).getBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("[P1-4] 分组邀请接口具备 @RateLimit 限流且禁用账号与不存在账号返回一致错误码")
    void groupInvite_hasRateLimitAndBlocksDisabledUserWithoutSideChannel() throws Exception {
        Method inviteMethod = FortuneGroupRest.class.getMethod("inviteUser", FortuneUserGroupRelationInviteCommand.class);
        assertThat(inviteMethod.isAnnotationPresent(RateLimit.class)).isTrue();

        SysUserEntity disabledUser = new SysUserEntity();
        disabledUser.setUsername("disabled_invitee_" + System.nanoTime());
        disabledUser.setNickname("禁用用户");
        disabledUser.setPassword(AuthenticationUtils.encryptPassword("Test@123456"));
        disabledUser.setStatus(UserStatusEnum.DISABLED.getValue());
        disabledUser.setRoleId(2L);
        disabledUser.setIsAdmin(false);
        disabledUser.setSource(2);
        sysUserRepo.save(disabledUser);

        FortuneUserGroupRelationInviteCommand cmd = new FortuneUserGroupRelationInviteCommand();
        cmd.setGroupId(groupId);
        cmd.setRoleType(RoleTypeEnum.ACTOR.getValue());
        cmd.setUsername(disabledUser.getUsername());

        assertThatThrownBy(() -> fortuneUserGroupRelationService.inviteUser(cmd))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.GROUP_USER_NON_EXIST);
    }

    @Test
    @DisplayName("[P1-5] 头像上传限流/2MB上限/旧文件自动清理，且单账单附件超过 10 个硬配额被拒绝")
    void avatarCleanupAndBillAttachmentQuota_enforcedStrictly() throws Exception {
        Method avatarMethod = SysProfileRest.class.getMethod("avatar", MultipartFile.class);
        assertThat(avatarMethod.isAnnotationPresent(RateLimit.class)).isTrue();

        // 1. 超过 2MB 头像被拒绝
        byte[] oversizedAvatar = new byte[(int) (2 * Constants.MB + 1024)];
        MockMultipartFile bigAvatarFile = new MockMultipartFile("avatarfile", "big.png", "image/png", oversizedAvatar);
        assertThatThrownBy(() -> FileUploadUtils.uploadAvatar(Constants.UploadSubDir.AVATAR_PATH, bigAvatarFile))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE);

        // 2. 替换头像后旧受管头像文件自动从磁盘清理
        Path tempUploadRoot = Files.createTempDirectory("fortune-avatar-test");
        String prevRawDir = FortuneBootConfig.getFileBaseDir();
        try {
            FortuneBootConfig.restoreRawFileBaseDir(tempUploadRoot.toString());
            MockMultipartFile avatar1 = new MockMultipartFile("avatarfile", "a1.png", "image/png", new byte[]{1, 2, 3, 4});
            MockMultipartFile avatar2 = new MockMultipartFile("avatarfile", "a2.png", "image/png", new byte[]{5, 6, 7, 8});
            String url1 = FileUploadUtils.uploadAvatar(Constants.UploadSubDir.AVATAR_PATH, avatar1);
            String url2 = FileUploadUtils.uploadAvatar(Constants.UploadSubDir.AVATAR_PATH, avatar2);

            String fileName1 = url1.substring(("/" + Constants.RESOURCE_PREFIX + "/" + Constants.UploadSubDir.AVATAR_PATH + "/").length());
            String fileName2 = url2.substring(("/" + Constants.RESOURCE_PREFIX + "/" + Constants.UploadSubDir.AVATAR_PATH + "/").length());
            Path path1 = Path.of(FileUploadUtils.getFileAbsolutePath(Constants.UploadSubDir.AVATAR_PATH, fileName1));
            Path path2 = Path.of(FileUploadUtils.getFileAbsolutePath(Constants.UploadSubDir.AVATAR_PATH, fileName2));
            assertThat(Files.exists(path1)).isTrue();
            assertThat(Files.exists(path2)).isTrue();

            userApplicationService.updateUserAvatar(new UpdateUserAvatarCommand(1L, url1));
            userApplicationService.updateUserAvatar(new UpdateUserAvatarCommand(1L, url2));

            assertThat(Files.exists(path1)).isFalse();
            assertThat(Files.exists(path2)).isTrue();
            // 恢复 admin 头像为空
            userApplicationService.updateUserAvatar(new UpdateUserAvatarCommand(1L, ""));
            assertThat(Files.exists(path2)).isFalse();
        } finally {
            FortuneBootConfig.restoreRawFileBaseDir(prevRawDir);
        }

        // 3. 单账单上传 11 个附件被硬配额拦截
        List<MultipartFile> elevenFiles = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            elevenFiles.add(new MockMultipartFile("files", "receipt_" + i + ".png", "image/png", new byte[]{1, 2, 3}));
        }
        assertThatThrownBy(() -> fortuneFileService.batchAdd(999999L, elevenFiles))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID);
    }

    @Test
    @DisplayName("[P1-6] SVG 验证码纯矢量 <path> 渲染不含任何 <text> 标签，且连续 5 次密码错误触发账号级临时锁定")
    void vectorSvgCaptchaAndUsernameBruteForceLockout_preventsOcrBypassAndCredentialStuffing() {
        SvgCaptchaUtil.CaptchaResult mathCaptcha = SvgCaptchaUtil.createMathCaptcha();
        SvgCaptchaUtil.CaptchaResult charCaptcha = SvgCaptchaUtil.createCharCaptcha(4);

        for (SvgCaptchaUtil.CaptchaResult res : List.of(mathCaptcha, charCaptcha)) {
            assertThat(res.getImageBase64()).startsWith("data:image/svg+xml;base64,");
            String svgXml = new String(
                    Base64.decode(res.getImageBase64().substring("data:image/svg+xml;base64,".length())),
                    StandardCharsets.UTF_8);
            assertThat(svgXml).contains("<svg").contains("<path");
            assertThat(svgXml.toLowerCase()).doesNotContain("<text");
        }

        String lockTestUsername = "lockout_target_" + System.nanoTime();
        SysUserEntity targetUser = new SysUserEntity();
        targetUser.setUsername(lockTestUsername);
        targetUser.setNickname("防爆破测试用户");
        targetUser.setPassword(AuthenticationUtils.encryptPassword("CorrectPwd#2026"));
        targetUser.setStatus(UserStatusEnum.NORMAL.getValue());
        targetUser.setRoleId(2L);
        targetUser.setIsAdmin(false);
        targetUser.setSource(2);
        sysUserRepo.save(targetUser);

        String wrongEncrypted = Base64.encode(
                SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                        .encrypt("WrongPwd#000".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));

        try {
            for (int i = 0; i < LoginService.MAX_LOGIN_FAILURES; i++) {
                String capKey = "lock-cap-" + i + "-" + System.nanoTime();
                cacheService.captchaCache.set(capKey, "42");
                LoginCommand wrongCmd = new LoginCommand();
                wrongCmd.setUsername(lockTestUsername);
                wrongCmd.setPassword(wrongEncrypted);
                wrongCmd.setCaptchaCodeKey(capKey);
                wrongCmd.setCaptchaCode("42");

                assertThatThrownBy(() -> loginService.login(wrongCmd))
                        .isInstanceOf(ApiException.class)
                        .extracting(ex -> ((ApiException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.Business.LOGIN_WRONG_USER_PASSWORD);
            }
            // 第 6 次尝试即便换成正确密码与有效验证码，在锁定期内也必须在最前置被直接拒绝
            String capKey6 = "lock-cap-final-" + System.nanoTime();
            cacheService.captchaCache.set(capKey6, "42");
            String correctEncrypted = Base64.encode(
                    SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                            .encrypt("CorrectPwd#2026".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
            LoginCommand rightCmd = new LoginCommand();
            rightCmd.setUsername(lockTestUsername);
            rightCmd.setPassword(correctEncrypted);
            rightCmd.setCaptchaCodeKey(capKey6);
            rightCmd.setCaptchaCode("42");

            assertThatThrownBy(() -> loginService.login(rightCmd))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("临时锁定");
        } finally {
            loginService.clearLoginFailures(lockTestUsername);
        }
    }

    @Test
    @DisplayName("[P1-7/P1-8/P1-9/P1-10] 软删除用户权限归零、空集合 <foreach> 安全降级、toPage() 双层钳制及 JacksonUtil.getAsBigInteger 修复")
    void daoSoftDeleteEmptyForeachPageClampAndJacksonBigInteger_allSafe() {
        // 1. P1-7: 软删除用户不再查出角色与菜单权限
        SysUserEntity tempUser = new SysUserEntity();
        tempUser.setUsername("deleted_perm_user_" + System.nanoTime());
        tempUser.setNickname("待删权限用户");
        tempUser.setPassword(AuthenticationUtils.encryptPassword("Pass#123456"));
        tempUser.setStatus(UserStatusEnum.NORMAL.getValue());
        tempUser.setRoleId(1L);
        tempUser.setIsAdmin(false);
        tempUser.setSource(2);
        sysUserRepo.save(tempUser);
        assertThat(sysUserMapper.getRolesByUserId(tempUser.getUserId())).isNotEmpty();

        sysUserRepo.removeById(tempUser.getUserId());
        assertThat(sysUserMapper.getRolesByUserId(tempUser.getUserId())).isEmpty();
        assertThat(sysUserMapper.getMenuPermsByUserId(tempUser.getUserId())).isEmpty();

        // 2. P1-8: 所有修复的 Mapper 传入空集合不再抛 SQL 语法异常
        fortuneBalanceSnapshotMapper.deleteByAccountIdsAndDateBetween(Collections.emptyList(), LocalDate.now(), LocalDate.now());
        assertThat(fortuneBillMapper.listOrderIdsWithAnyBillIncludeDeleted(Collections.emptyList())).isEmpty();
        assertThat(fortuneFinanceOrderMapper.countOrphanBills(bookId, Collections.emptyList())).isZero();
        assertThat(fortuneFinanceOrderMapper.countByBookIdsIncludeDeleted(Collections.emptyList())).isZero();
        fortuneBillExtraMapper.phyDeleteByIds(Collections.emptyList());
        fortuneCategoryRelationMapper.phyDeleteByIds(Collections.emptyList());
        fortuneFileMapper.phyDeleteByIds(Collections.emptyList());
        fortuneMemberRelationMapper.phyDeleteByIds(Collections.emptyList());
        fortuneTagRelationMapper.phyDeleteByIds(Collections.emptyList());

        // 3. P1-9: toPage() 默认钳制到 500，显式调用 enableExportPageSize(10000) 放行到 10000
        FortuneBillQuery normalQuery = new FortuneBillQuery();
        normalQuery.setPageSize(99999);
        assertThat(normalQuery.toPage().getSize()).isEqualTo(500L);

        FortuneBillQuery exportQuery = new FortuneBillQuery();
        exportQuery.enableExportPageSize(10000);
        assertThat(exportQuery.toPage().getSize()).isEqualTo(10000L);

        SearchUserQuery<?> sysQuery = new SearchUserQuery<>();
        sysQuery.setPageSize(50000);
        assertThat(sysQuery.toPage().getSize()).isEqualTo(500L);

        // 4. P1-10: JacksonUtil.getAsBigInteger 空串/缺失键/数值均不再抛 NumberFormatException("0.0")
        assertThat(JacksonUtil.getAsBigInteger("", "id")).isEqualTo(BigInteger.ZERO);
        assertThat(JacksonUtil.getAsBigInteger("{\"other\":1}", "id")).isEqualTo(BigInteger.ZERO);
        assertThat(JacksonUtil.getAsBigInteger("{\"id\":9007199254740993}", "id"))
                .isEqualTo(new BigInteger("9007199254740993"));
    }

    private FortuneBillQuery buildBillQuery() {
        FortuneBillQuery q = new FortuneBillQuery();
        q.setBookId(bookId);
        q.setRecycleBin(Boolean.FALSE);
        q.setPageNum(1);
        q.setPageSize(50);
        return q;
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
}
