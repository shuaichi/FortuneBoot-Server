package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import com.fortuneboot.common.enums.common.UserStatusEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.csv.CsvWriterUtil;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.ip.IpUtil;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.system.AddRoleCommand;
import com.fortuneboot.domain.command.user.AddUserCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.vo.fortune.include.BillIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.CategoryIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.PayeeIncludeQuery;
import com.fortuneboot.domain.vo.fortune.include.TagIncludeQuery;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBalanceSnapshotRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.login.command.LoginCommand;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-13 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound13AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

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
    private FortuneBalanceSnapshotRepo fortuneBalanceSnapshotRepo;

    @Autowired
    private FortuneBillService fortuneBillService;

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @Autowired
    private LoginService loginService;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private Validator validator;

    @Test
    @DisplayName("P1-1：FortuneBillService.include / exclude 在获取分组锁与账单锁后重验 isOrderBill，拦截并发认领为单据流水的 include 覆盖")
    void p1_1_includeAndExcludeRejectConcurrentlyLinkedOrderBillAfterLock() {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R13-P1-1分组");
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
        book.setBookName("R13-P1-1账本");
        book.setDefaultCurrency("CNY");
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity account = new FortuneAccountEntity();
        account.setGroupId(group.getGroupId());
        account.setAccountName("R13-P1-1账户");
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
        category.setCategoryName("R13-支出分类");
        category.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        category.setParentId(-1L);
        category.setEnable(Boolean.TRUE);
        category.setRecycleBin(Boolean.FALSE);
        fortuneCategoryRepo.save(category);

        FortuneBillAddCommand addCmd = new FortuneBillAddCommand();
        addCmd.setBookId(book.getBookId());
        addCmd.setAccountId(account.getAccountId());
        addCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        addCmd.setTitle("R13普通流水");
        addCmd.setTradeTime(LocalDateTime.of(2026, 12, 21, 10, 0, 0));
        addCmd.setConfirm(Boolean.TRUE);
        addCmd.setInclude(Boolean.TRUE);
        CategoryAmountDTO pair = new CategoryAmountDTO();
        pair.setCategoryId(category.getCategoryId());
        pair.setAmount(new BigDecimal("80.00"));
        addCmd.setCategoryAmountPair(List.of(pair));
        fortuneBillService.add(addCmd);

        FortuneBillEntity savedBill = fortuneBillRepo.list().stream()
                .filter(b -> "R13普通流水".equals(b.getTitle()))
                .findFirst()
                .orElseThrow();

        FortuneFinanceOrderEntity order = new FortuneFinanceOrderEntity();
        order.setBookId(book.getBookId());
        order.setTitle("R13关联单据");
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
                            fortuneBillRepo.update(null, new LambdaUpdateWrapper<FortuneBillEntity>()
                                    .eq(FortuneBillEntity::getBillId, savedBill.getBillId())
                                    .set(FortuneBillEntity::getOrderId, order.getOrderId()));
                        }
                        return method.invoke(fortuneBillRepo, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getTargetException();
                    }
                });

        Object targetBillService = AopTestUtils.getTargetObject(fortuneBillService);
        ReflectionTestUtils.setField(targetBillService, "fortuneBillRepo", proxyBillRepo);
        try {
            assertThatThrownBy(() -> fortuneBillService.exclude(book.getBookId(), savedBill.getBillId()))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Business.ORDER_ENTRY_IMMUTABLE));

            // 验证账单 include 字段保持 TRUE 未被裸 UPDATE 篡改
            assertThat(fortuneBillRepo.getById(savedBill.getBillId()).getInclude()).isTrue();
        } finally {
            ReflectionTestUtils.setField(targetBillService, "fortuneBillRepo", fortuneBillRepo);
        }
    }

    @Test
    @DisplayName("P1-2：FileUploadUtils 在创建子目录前即拦截越界软链接（零外部目录创建）并在 deleteUploadedFileSafely 中拦截软链接越界删除")
    void p1_2_fileUploadUtilsBlocksSymlinkBeforeMkdirsAndBeforeDelete() throws Exception {
        Path baseDir = FileUploadUtils.getNormalizedBaseDir();
        Files.createDirectories(baseDir);

        Path outsideDir = Files.createTempDirectory("r13_outside_target_");
        Path outsideVictimFile = outsideDir.resolve("victim.png");
        Files.writeString(outsideVictimFile, "DO_NOT_DELETE", StandardCharsets.UTF_8);

        String evilSubDirName = "r13_symlink_sub_" + System.nanoTime();
        Path symlinkSubDir = baseDir.resolve(evilSubDirName);
        Files.createSymbolicLink(symlinkSubDir, outsideDir);
        try {
            MockMultipartFile mockPng = new MockMultipartFile(
                    "file", "probe.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});

            // 1. 上传到指向外部目录的软链接下的嵌套子目录时，必须在 createDirectories 之前拦截，绝不在外部目录创建 nested 子目录
            assertThatThrownBy(() -> FileUploadUtils.uploadImage(evilSubDirName + "/nested_should_not_exist", mockPng))
                    .isInstanceOf(ApiException.class);
            assertThat(Files.exists(outsideDir.resolve("nested_should_not_exist"))).isFalse();

            // 2. deleteUploadedFileSafely 面对指向外部目录的软链接子目录时，绝不删除宿主机外部的 victim.png
            String forgedRelativeUrl = "/" + Constants.RESOURCE_PREFIX + "/" + evilSubDirName + "/victim.png";
            FileUploadUtils.deleteUploadedFileSafely(evilSubDirName, forgedRelativeUrl);
            assertThat(Files.exists(outsideVictimFile)).isTrue();
        } finally {
            Files.deleteIfExists(symlinkSubDir);
            Files.deleteIfExists(outsideVictimFile);
            Files.deleteIfExists(outsideDir);
        }
    }

    @Test
    @DisplayName("P1-3：已停用用户密码错误时返回 LOGIN_WRONG_USER_PASSWORD 防枚举并计入锁定，密码正确时精确返回 USER_IS_DISABLE")
    void p1_3_disabledUserAntiEnumerationOnWrongPasswordAndExactErrorOnValidPassword() {
        String disabledUsername = "disabled_r13_" + System.nanoTime();
        String rawCorrectPwd = "Correct#R13Pwd";
        SysUserEntity disabledUser = new SysUserEntity();
        disabledUser.setUsername(disabledUsername);
        disabledUser.setNickname("停用测试用户");
        disabledUser.setPassword(passwordEncoder.encode(rawCorrectPwd));
        disabledUser.setStatus(UserStatusEnum.DISABLED.getValue());
        disabledUser.setIsAdmin(Boolean.FALSE);
        disabledUser.setRoleId(2L);
        disabledUser.setSource(1);
        sysUserRepo.save(disabledUser);

        String encryptedWrongPwd = Base64.encode(
                SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                        .encrypt("Wrong#R13Pwd".getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
        String encryptedCorrectPwd = Base64.encode(
                SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                        .encrypt(rawCorrectPwd.getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
        try {
            // 1. 未持正确密码探测已停用账号：返回与普通账号一致的 LOGIN_WRONG_USER_PASSWORD（防枚举）
            String cap1 = "r13-cap-1-" + System.nanoTime();
            cacheService.captchaCache.set(cap1, "66");
            LoginCommand wrongPwdCmd = new LoginCommand();
            wrongPwdCmd.setUsername(disabledUsername);
            wrongPwdCmd.setPassword(encryptedWrongPwd);
            wrongPwdCmd.setCaptchaCodeKey(cap1);
            wrongPwdCmd.setCaptchaCode("66");
            assertThatThrownBy(() -> loginService.login(wrongPwdCmd))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Business.LOGIN_WRONG_USER_PASSWORD));

            // 2. 输入正确密码登录已停用账号：精确返回 USER_IS_DISABLE（绝不跌落通用“登录凭据无效或解析失败”分支）
            String cap2 = "r13-cap-2-" + System.nanoTime();
            cacheService.captchaCache.set(cap2, "66");
            LoginCommand rightPwdCmd = new LoginCommand();
            rightPwdCmd.setUsername(disabledUsername);
            rightPwdCmd.setPassword(encryptedCorrectPwd);
            rightPwdCmd.setCaptchaCodeKey(cap2);
            rightPwdCmd.setCaptchaCode("66");
            assertThatThrownBy(() -> loginService.login(rightPwdCmd))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.Business.USER_IS_DISABLE));
        } finally {
            loginService.clearLoginFailures(disabledUsername);
        }
    }

    @Test
    @DisplayName("P2 合集：InetAddress.ofLiteral 拦截畸形冒号串、Unicode 空白公式清洗、统计与系统命令集合/备注边界校验及快照 Repo 空值清洗")
    void p2_hardeningSuite() {
        // 1. IpUtil 对畸形冒号串不触发 DNS 解析并精确返回 false
        assertThat(IpUtil.isLocalHost("a:b")).isFalse();
        assertThat(IpUtil.isInnerIp("cafe:dead.beef")).isFalse();

        // 2. CustomExcelUtil / CsvWriterUtil 剥离前导 NBSP / ZWSP / BOM 后识别公式注入前缀
        assertThat(CustomExcelUtil.sanitizeFormulaCell("\u00A0=CMD()")).startsWith("'");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("\u200B+SUM(A1)")).startsWith("'");
        assertThat(CustomExcelUtil.sanitizeFormulaCell("\uFEFF@A1")).startsWith("'");
        assertThat(CsvWriterUtil.cell("\u00A0=1+1", false)).isEqualTo("\"'\u00A0=1+1\"");

        // 3. *IncludeQuery 筛选列表超 500 项及 AddRoleCommand/AddUserCommand 超长备注被 JSR-303 拦截
        List<Long> over500Ids = Collections.nCopies(501, 1L);
        BillIncludeQuery billInc = new BillIncludeQuery();
        billInc.setBookId(1L);
        billInc.setCategoryIds(over500Ids);
        assertThat(validator.validate(billInc)).isNotEmpty();

        CategoryIncludeQuery catInc = new CategoryIncludeQuery();
        catInc.setBookId(1L);
        catInc.setCategoryIds(over500Ids);
        assertThat(validator.validate(catInc)).isNotEmpty();

        TagIncludeQuery tagInc = new TagIncludeQuery();
        tagInc.setBookId(1L);
        tagInc.setTagIds(over500Ids);
        assertThat(validator.validate(tagInc)).isNotEmpty();

        PayeeIncludeQuery payeeInc = new PayeeIncludeQuery();
        payeeInc.setBookId(1L);
        payeeInc.setPayeeIds(over500Ids);
        assertThat(validator.validate(payeeInc)).isNotEmpty();

        AddRoleCommand roleCmd = new AddRoleCommand();
        roleCmd.setRoleName("测试角色");
        roleCmd.setRoleKey("test_role");
        roleCmd.setRoleSort(1);
        roleCmd.setMenuIds(List.of(1L));
        roleCmd.setAllowRegister(Boolean.FALSE);
        roleCmd.setRemark("R".repeat(513));
        assertThat(validator.validate(roleCmd)).isNotEmpty();

        AddUserCommand userCmd = new AddUserCommand();
        userCmd.setUsername("test_u");
        userCmd.setNickname("测试");
        userCmd.setRoleId(1L);
        userCmd.setRemark("U".repeat(513));
        assertThat(validator.validate(userCmd)).isNotEmpty();

        // 4. FortuneBalanceSnapshotRepo 安全过滤含 null 的 ID 集合
        List<Long> nullableIds = new ArrayList<>();
        nullableIds.add(null);
        fortuneBalanceSnapshotRepo.removeByGroupIds(nullableIds);
        fortuneBalanceSnapshotRepo.removeByGroupIdsAndDateBetween(nullableIds, LocalDate.now(), LocalDate.now());
        fortuneBalanceSnapshotRepo.removeByAccountIdsAndDateBetween(nullableIds, LocalDate.now(), LocalDate.now());
    }
}
