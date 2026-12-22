package com.fortuneboot.audit;

import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants.UploadSubDir;
import com.fortuneboot.common.enums.common.UserStatusEnum;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderReconciliationStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderStatusEnum;
import com.fortuneboot.common.enums.fortune.FinanceOrderTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.file.FileUploadUtils;
import com.fortuneboot.common.utils.ip.IpRegionUtil;
import com.fortuneboot.common.utils.poi.CustomExcelUtil;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneRecurringBillRuleAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillExtraEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneFinanceOrderEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneFinanceOrderRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.fortuneboot.rest.common.FileRest;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneTagService;
import com.fortuneboot.service.fortune.exporter.FortuneBillImportExcelExporter;
import com.fortuneboot.service.fortune.importer.FortuneBillImportPersistService;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.fortune.order.FinanceOrderAccessGuard;
import com.fortuneboot.service.fortune.order.FinanceOrderRequestHasher;
import com.fortuneboot.service.fortune.order.FinanceOrderScopeLock;
import com.fortuneboot.service.fortune.recurringBill.FortuneRecurringBillService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.service.login.TokenService;
import com.fortuneboot.service.login.command.LoginCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-14 零锚定全量审计 P1 / P2 回归测试套件
 */
class FortuneRound14AuditP1RegressionTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private SysUserRepo sysUserRepo;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @Autowired
    private UserDetailsService userDetailsService;

    @Autowired
    private LoginService loginService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private FileRest fileRest;

    @Autowired
    private FortuneGroupRepo fortuneGroupRepo;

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
    private FortuneTagRepo fortuneTagRepo;

    @Autowired
    private FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    @Autowired
    private FortuneTagService fortuneTagService;

    @Autowired
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;

    @Autowired
    private FortuneBillImportService fortuneBillImportService;

    @Autowired
    private FortuneBillImportPersistService fortuneBillImportPersistService;

    @Autowired
    private FortuneBillImportExcelExporter fortuneBillImportExcelExporter;

    @Autowired
    private FortuneRecurringBillService fortuneRecurringBillService;

    @Autowired
    private FinanceOrderRequestHasher financeOrderRequestHasher;

    @Autowired
    private FinanceOrderAccessGuard financeOrderAccessGuard;

    @Test
    @DisplayName("P1-1：loadUserByUsername 零登录信息解析且 addressEnabled=true 下登录线程严格离线无外部 HTTP 阻塞")
    void p1_1_loginSkipsPreAuthGeolocationAndUsesOfflineLookupPostAuth() {
        String username = "active_r14_" + System.nanoTime();
        String rawPwd = "Valid#R14Pwd!";
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname("R14登录用户");
        user.setPassword(passwordEncoder.encode(rawPwd));
        user.setStatus(UserStatusEnum.NORMAL.getValue());
        user.setIsAdmin(Boolean.FALSE);
        user.setRoleId(2L);
        user.setSource(1);
        sysUserRepo.save(user);

        FortuneBootConfig fortuneBootConfig = new FortuneBootConfig();
        boolean previousAddressEnabled = FortuneBootConfig.isAddressEnabled();
        var previousAttrs = RequestContextHolder.getRequestAttributes();
        Authentication previousAuth = SecurityContextHolder.getContext().getAuthentication();

        MockHttpServletRequest mockReq = new MockHttpServletRequest();
        // 使用未收录于离线 IPv4 库的 IPv6 公网地址：若误调 OnlineIpRegionUtil 或在认证前做重解析可被立即检出
        mockReq.setRemoteAddr("2406:da18:880::1");
        mockReq.addHeader("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Chrome/131.0.0.0 Safari/537.36");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(mockReq));
        fortuneBootConfig.setAddressEnabled(true);
        try {
            // 1. 认证前 loadUserByUsername 不得提前填充 loginInfo（消除错误密码/停用账号与不存在账号间的旁路差异）
            UserDetails loaded = userDetailsService.loadUserByUsername(username);
            assertThat(loaded).isInstanceOf(SystemLoginUser.class);
            SystemLoginUser preAuthUser = (SystemLoginUser) loaded;
            assertThat(preAuthUser.getLoginInfo().getIpAddress()).isNull();
            assertThat(preAuthUser.getAutoRefreshCacheTime()).isNotNull();

            // 2. 纯本地离线解析接口对公网 IPv6 与本地回环地址均不发起任何外部 HTTP 请求
            assertThat(IpRegionUtil.getBriefLocationByIpOffline("2406:da18:880::1")).isNotNull();
            assertThat(IpRegionUtil.getBriefLocationByIpOffline("127.0.0.1")).contains("内网IP");

            // 3. 完整登录成功后，LoginService 才以纯本地离线模式填充 loginInfo 并写入会话缓存
            String capKey = "r14-cap-" + System.nanoTime();
            cacheService.captchaCache.set(capKey, "88");
            String encryptedPwd = Base64.encode(
                    SecureUtil.rsa(null, FortuneBootConfig.getRsaPublicKey())
                            .encrypt(rawPwd.getBytes(StandardCharsets.UTF_8), KeyType.PublicKey));
            LoginCommand cmd = new LoginCommand();
            cmd.setUsername(username);
            cmd.setPassword(encryptedPwd);
            cmd.setCaptchaCodeKey(capKey);
            cmd.setCaptchaCode("88");

            String jwt = loginService.login(cmd);
            assertThat(jwt).isNotBlank();

            MockHttpServletRequest tokenReq = new MockHttpServletRequest();
            tokenReq.addHeader("Authorization", "Bearer " + jwt);
            SystemLoginUser cachedUser = tokenService.getLoginUser(tokenReq, new MockHttpServletResponse(), false);
            assertThat(cachedUser).isNotNull();
            assertThat(cachedUser.getLoginInfo().getIpAddress()).isEqualTo("2406:da18:880::1");
            assertThat(cachedUser.getLoginInfo().getLoginTime()).isNotNull().isPositive();
            assertThat(cachedUser.getAutoRefreshCacheTime()).isGreaterThan(cachedUser.getLoginInfo().getLoginTime());
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previousAuth);
            fortuneBootConfig.setAddressEnabled(previousAddressEnabled);
            RequestContextHolder.setRequestAttributes(previousAttrs);
            loginService.clearLoginFailures(username);
            if (user.getUserId() != null) {
                sysUserRepo.removeById(user.getUserId());
            }
        }
    }

    @Test
    @DisplayName("P2-1：FileRest.fileDownload 对 download/ 与 upload/ 子目录下的软链接文件严格拦截")
    void p2_1_fileDownloadRejectsSymlinkInSubdirectories() throws Exception {
        Path baseDir = FileUploadUtils.getNormalizedBaseDir();
        Path downloadDir = baseDir.resolve(UploadSubDir.DOWNLOAD_PATH);
        Files.createDirectories(downloadDir);

        Path outsideFile = Files.createTempFile("r14_outside_secret_", ".txt");
        Files.writeString(outsideFile, "TOP_SECRET_OUTSIDE_CONTENT", StandardCharsets.UTF_8);

        String linkName = "r14_evil_link_" + System.nanoTime() + ".txt";
        Path symlinkInDownload = downloadDir.resolve(linkName);
        Files.createSymbolicLink(symlinkInDownload, outsideFile);
        try {
            FileRest rawFileRest = AopTestUtils.getTargetObject(fileRest);
            ResponseEntity<byte[]> resp = rawFileRest.fileDownload(linkName, new MockHttpServletResponse());
            assertThat(resp.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND);
            String body = new String(resp.getBody(), StandardCharsets.UTF_8);
            assertThat(body).doesNotContain("TOP_SECRET_OUTSIDE_CONTENT");
        } finally {
            Files.deleteIfExists(symlinkInDownload);
            Files.deleteIfExists(outsideFile);
        }
    }

    @Test
    @DisplayName("P2-2：账单 Excel 导入在获取分组锁后刷新并拦截并发停用的分类，杜绝写入已停用关联 ID")
    void p2_2_billImportRejectsConcurrentlyDisabledCategoryUnderGroupLock() throws Exception {
        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R14导入分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R14导入账本");
        book.setDefaultCurrency("CNY");
        book.setSort(1);
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity account = new FortuneAccountEntity();
        account.setGroupId(group.getGroupId());
        account.setAccountName("R14现金账户");
        account.setAccountType(AccountTypeEnum.CURRENT.getValue());
        account.setCurrencyCode("CNY");
        account.setBalance(new BigDecimal("1000.00"));
        account.setCanExpense(Boolean.TRUE);
        account.setCanIncome(Boolean.TRUE);
        account.setCanTransferOut(Boolean.TRUE);
        account.setCanTransferIn(Boolean.TRUE);
        account.setInclude(Boolean.TRUE);
        account.setEnable(Boolean.TRUE);
        account.setRecycleBin(Boolean.FALSE);
        account.setSort(1);
        fortuneAccountRepo.save(account);

        FortuneCategoryEntity category = new FortuneCategoryEntity();
        category.setBookId(book.getBookId());
        category.setCategoryName("R14餐饮分类");
        category.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
        category.setParentId(-1L);
        category.setSort(1);
        category.setEnable(Boolean.TRUE);
        category.setRecycleBin(Boolean.FALSE);
        fortuneCategoryRepo.save(category);

        FortuneBillImportExcelVo rowVo = new FortuneBillImportExcelVo();
        rowVo.setTitle("午餐消费");
        rowVo.setTradeTime(LocalDateTime.of(2026, 12, 20, 12, 30));
        rowVo.setBillType(BillTypeEnum.EXPENSE.getDescription());
        rowVo.setAccount("R14现金账户");
        rowVo.setCategoryAmounts("R14餐饮分类:50.00");
        rowVo.setAmount(new BigDecimal("50.00"));
        rowVo.setConfirm("是");
        rowVo.setInclude("是");

        ByteArrayOutputStream excelBaos = new ByteArrayOutputStream();
        CustomExcelUtil.writeToOutputStream(List.of(rowVo), FortuneBillImportExcelVo.class, excelBaos);
        MockMultipartFile excelFile = new MockMultipartFile(
                "file", "bills.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                excelBaos.toByteArray());

        Object persistTarget = AopTestUtils.getTargetObject(fortuneBillImportPersistService);
        FinanceOrderScopeLock originalLock =
                (FinanceOrderScopeLock) ReflectionTestUtils.getField(persistTarget, "scopeLock");
        AtomicBoolean injected = new AtomicBoolean(false);
        FinanceOrderScopeLock racingLock = new FinanceOrderScopeLock(fortuneGroupRepo) {
            @Override
            public void lockGroup(Long groupId) {
                if (injected.compareAndSet(false, true)) {
                    // 模拟解析通过后、获锁前分类被并发停用
                    fortuneCategoryRepo.update(null, new LambdaUpdateWrapper<FortuneCategoryEntity>()
                            .eq(FortuneCategoryEntity::getCategoryId, category.getCategoryId())
                            .set(FortuneCategoryEntity::getEnable, Boolean.FALSE));
                }
                originalLock.lockGroup(groupId);
            }
        };
        ReflectionTestUtils.setField(persistTarget, "scopeLock", racingLock);
        try {
            assertThatThrownBy(() -> fortuneBillImportService.importByExcel(book.getBookId(), excelFile))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        assertThat(((ApiException) ex).getErrorCode())
                                .isEqualTo(ErrorCode.Business.UPLOAD_IMPORT_EXCEL_FAILED);
                        assertThat(ex.getMessage()).contains("分类已被停用或删除");
                    });
            assertThat(fortuneBillRepo.getByBookId(book.getBookId())).isEmpty();
            assertThat(fortuneAccountRepo.getById(account.getAccountId()).getBalance())
                    .isEqualByComparingTo("1000.00");
        } finally {
            ReflectionTestUtils.setField(persistTarget, "scopeLock", originalLock);
            fortuneCategoryRepo.removeById(category.getCategoryId());
            fortuneAccountRepo.removeById(account.getAccountId());
            fortuneBookRepo.removeById(book.getBookId());
            fortuneGroupRepo.removeById(group.getGroupId());
        }
    }

    @Test
    @DisplayName("P2 合集：批量 ID 空值清洗、转账周期规则缺账户拦截、导出分类空名称保护、流转幂等版本哈希、单据大小写币种兼容与标签/归物分组锁串行化")
    void p2_batchSanitizeRecurringTransferExportHasherCurrencyAndTagGoodsLockSuite() {
        // 1. FortuneAccountRepo / FortuneBillRepo 批量查询容忍 null 与重复 ID
        List<Long> dirtyIds = new ArrayList<>();
        dirtyIds.add(null);
        dirtyIds.add(9999991L);
        dirtyIds.add(9999991L);
        assertThat(fortuneAccountRepo.getByIds(dirtyIds)).isEmpty();
        assertThat(fortuneAccountRepo.listByIds(dirtyIds)).isEmpty();
        assertThat(fortuneBillRepo.getByBookIds(dirtyIds)).isEmpty();
        assertThat(fortuneBillRepo.listOrderIdsWithAnyBillIncludeDeleted(dirtyIds)).isEmpty();
        assertThat(fortuneBillRepo.listByOrderIds(dirtyIds)).isEmpty();

        List<Long> onlyNulls = new ArrayList<>();
        onlyNulls.add(null);
        assertThat(fortuneAccountRepo.getByIds(onlyNulls)).isEmpty();
        assertThat(fortuneBillRepo.getByBookIds(onlyNulls)).isEmpty();

        FortuneGroupEntity group = new FortuneGroupEntity();
        group.setGroupName("R14辅助分组");
        group.setDefaultCurrency("CNY");
        group.setEnable(Boolean.TRUE);
        fortuneGroupRepo.save(group);

        FortuneBookEntity book = new FortuneBookEntity();
        book.setGroupId(group.getGroupId());
        book.setBookName("R14辅助账本");
        book.setDefaultCurrency("CNY");
        book.setSort(1);
        book.setEnable(Boolean.TRUE);
        book.setRecycleBin(Boolean.FALSE);
        fortuneBookRepo.save(book);

        FortuneAccountEntity acc = null;
        FortuneFinanceOrderEntity order = null;
        FortuneTagEntity createdTag = null;
        FortuneGoodsKeeperEntity createdGoods = null;
        try {
            // 2. FortuneBillImportExcelExporter 遇到分类名为 null 或缺失的历史脏数据时不抛 NPE
            FortuneBillExtraEntity extra = new FortuneBillExtraEntity();
            extra.setExtraType(1);
            extra.setAccountSide(1);
            extra.setAmount(new BigDecimal("2.00"));
            extra.setCategoryId(9999992L);
            FortuneBillBo bo = new FortuneBillBo();
            bo.setTitle("测试导出");
            bo.setTradeTime(LocalDateTime.now());
            bo.setBillType(BillTypeEnum.TRANSFER.getValue());
            bo.setAmount(new BigDecimal("100.00"));
            bo.setExtras(List.of(extra));
            assertThat(fortuneBillImportExcelExporter.toImportExcelRows(List.of(bo))).hasSize(1);

            // 3. 转账周期规则缺少转入账户时优雅拦截而非 NPE
            acc = new FortuneAccountEntity();
            acc.setGroupId(group.getGroupId());
            acc.setAccountName("R14单边账户");
            acc.setAccountType(AccountTypeEnum.CURRENT.getValue());
            acc.setCurrencyCode("CNY");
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

            FortuneBillAddCommand badTransfer = new FortuneBillAddCommand();
            badTransfer.setBookId(book.getBookId());
            badTransfer.setTitle("缺转入账户转账");
            badTransfer.setBillType(BillTypeEnum.TRANSFER.getValue());
            badTransfer.setAccountId(acc.getAccountId());
            badTransfer.setToAccountId(null);
            badTransfer.setAmount(new BigDecimal("10.00"));
            badTransfer.setConfirm(Boolean.TRUE);
            badTransfer.setInclude(Boolean.TRUE);

            FortuneRecurringBillRuleAddCommand ruleCmd = new FortuneRecurringBillRuleAddCommand();
            ruleCmd.setBookId(book.getBookId());
            ruleCmd.setRuleName("畸形转账规则");
            ruleCmd.setCronExpression("0 0 8 * * ?");
            ruleCmd.setEnable(Boolean.TRUE);
            ruleCmd.setBillRequest(badTransfer);

            assertThatThrownBy(() -> fortuneRecurringBillService.addNewRule(ruleCmd))
                    .isInstanceOf(ApiException.class);

            // 4. FinanceOrderRequestHasher.hashTransition 区分不同 expectedVersion
            String h0 = financeOrderRequestHasher.hashTransition("CLOSE", 1L, 10L, 0L);
            String h1 = financeOrderRequestHasher.hashTransition("CLOSE", 1L, 10L, 1L);
            assertThat(h0).isNotEqualTo(h1);

            // 5. FinanceOrderAccessGuard.validateTargetAccount 币种大小写与空白容忍
            order = new FortuneFinanceOrderEntity();
            order.setBookId(book.getBookId());
            order.setTitle("R14报销单");
            order.setType(FinanceOrderTypeEnum.EXPENSE_CLAIM.getValue());
            order.setStatus(FinanceOrderStatusEnum.USING.getValue());
            order.setReconciliationStatus(FinanceOrderReconciliationStatusEnum.READY.getValue());
            order.setCurrencyCode("cny");
            order.setCounterpartyName("测试方");
            order.setOutAmount(BigDecimal.ZERO);
            order.setInAmount(BigDecimal.ZERO);
            order.setVersion(0L);
            fortuneFinanceOrderRepo.save(order);

            FortuneAccountEntity matched = financeOrderAccessGuard.validateTargetAccount(
                    book, order, acc.getAccountId(), new BigDecimal("-10.00"), true);
            assertThat(matched.getAccountId()).isEqualTo(acc.getAccountId());

            // 6. FortuneTagService 与 FortuneGoodsKeeperService 写操作在分组锁下安全闭环
            FortuneTagAddCommand tagAdd = new FortuneTagAddCommand();
            tagAdd.setBookId(book.getBookId());
            tagAdd.setTagName("R14根标签");
            tagAdd.setParentId(-1L);
            tagAdd.setCanExpense(Boolean.TRUE);
            tagAdd.setCanIncome(Boolean.TRUE);
            tagAdd.setCanTransfer(Boolean.TRUE);
            tagAdd.setEnable(Boolean.TRUE);
            tagAdd.setSort(1);
            fortuneTagService.add(tagAdd);
            createdTag = fortuneTagRepo.getByBookIdAndName(book.getBookId(), "R14根标签");
            assertThat(createdTag).isNotNull();
            fortuneTagService.disable(book.getBookId(), createdTag.getTagId());
            fortuneTagService.enable(book.getBookId(), createdTag.getTagId());
            fortuneTagService.moveToRecycleBin(book.getBookId(), createdTag.getTagId());
            fortuneTagService.remove(book.getBookId(), createdTag.getTagId());

            FortuneCategoryEntity goodsCat = new FortuneCategoryEntity();
            goodsCat.setBookId(book.getBookId());
            goodsCat.setCategoryName("R14数码归物");
            goodsCat.setCategoryType(CategoryTypeEnum.EXPENSE.getValue());
            goodsCat.setParentId(-1L);
            goodsCat.setEnable(Boolean.TRUE);
            goodsCat.setRecycleBin(Boolean.FALSE);
            fortuneCategoryRepo.save(goodsCat);
            try {
                FortuneGoodsKeeperAddCommand gkAdd = new FortuneGoodsKeeperAddCommand();
                gkAdd.setBookId(book.getBookId());
                gkAdd.setGoodsName("R14测试键盘");
                gkAdd.setCategoryId(goodsCat.getCategoryId());
                gkAdd.setPrice(new BigDecimal("299.00"));
                gkAdd.setPurchaseDate(LocalDate.of(2026, 12, 1));
                gkAdd.setStatus(1);
                gkAdd.setUseByTimes(Boolean.TRUE);
                gkAdd.setUsageNum(1L);
                fortuneGoodsKeeperService.add(gkAdd);
                createdGoods = fortuneGoodsKeeperRepo.list().stream()
                        .filter(g -> "R14测试键盘".equals(g.getGoodsName()))
                        .findFirst()
                        .orElseThrow();
                assertThat(fortuneGoodsKeeperService.incrementUsage(book.getBookId(), createdGoods.getGoodsKeeperId())
                        .getUsageNum()).isEqualTo(2L);
                fortuneGoodsKeeperService.remove(book.getBookId(), createdGoods.getGoodsKeeperId());
            } finally {
                fortuneCategoryRepo.removeById(goodsCat.getCategoryId());
            }
        } finally {
            if (createdGoods != null) {
                fortuneGoodsKeeperRepo.removeById(createdGoods.getGoodsKeeperId());
            }
            if (createdTag != null) {
                fortuneTagRepo.removeById(createdTag.getTagId());
            }
            if (order != null) {
                fortuneFinanceOrderRepo.removeById(order.getOrderId());
            }
            if (acc != null) {
                fortuneAccountRepo.removeById(acc.getAccountId());
            }
            fortuneBookRepo.removeById(book.getBookId());
            fortuneGroupRepo.removeById(group.getGroupId());
        }
    }
}
