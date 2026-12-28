package com.fortuneboot.fortune;

import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositBillRoleEnum;
import com.fortuneboot.common.enums.fortune.DepositDayCountEnum;
import com.fortuneboot.common.enums.fortune.DepositFundingModeEnum;
import com.fortuneboot.common.enums.fortune.DepositInstallmentStatusEnum;
import com.fortuneboot.common.enums.fortune.DepositInterestTypeEnum;
import com.fortuneboot.common.enums.fortune.DepositPayFrequencyEnum;
import com.fortuneboot.common.enums.fortune.DepositStatusEnum;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountAdjustCommand;
import com.fortuneboot.domain.command.fortune.FortuneAccountModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.command.fortune.FortunePayeeAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.DepositPreviewScheduleCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositAddCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositConfirmCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositEarlyWithdrawCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositExtraCommand;
import com.fortuneboot.domain.command.fortune.deposit.FortuneDepositModifyCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortunePayeeEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositQuery;
import com.fortuneboot.domain.query.fortune.deposit.FortuneDepositShareSnapshotQuery;
import com.fortuneboot.domain.vo.fortune.bill.FortuneBillImportExcelVo;
import com.fortuneboot.domain.vo.fortune.deposit.DepositSchedulePreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositConfirmVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositDetailVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawPreviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositEarlyWithdrawVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExportVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositExtraVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositOverviewVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositReminderVo;
import com.fortuneboot.domain.vo.fortune.deposit.FortuneDepositShareSnapshotVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.rest.fortune.FortuneDepositRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.fortune.FortunePayeeService;
import com.fortuneboot.service.fortune.deposit.FortuneDepositService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("模块 A 集成验收（PRD v2.1）：固定存款总账-子账本、三大计息基准、双入账模式、提前支取全分支、账单管线适配器与零 AWT 家庭分享快照")
class FortuneDepositV21LifecycleSqliteTest extends AbstractSqliteIntegrationTest {

    @Autowired
    private ApplicationScopeBo applicationScopeBo;
    @Autowired
    private FortuneGroupService fortuneGroupService;
    @Autowired
    private FortuneBookService fortuneBookService;
    @Autowired
    private FortuneAccountService fortuneAccountService;
    @Autowired
    private FortuneAccountRepo fortuneAccountRepo;
    @Autowired
    private FortuneCategoryService fortuneCategoryService;
    @Autowired
    private FortunePayeeService fortunePayeeService;
    @Autowired
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;
    @Autowired
    private FortuneBillService fortuneBillService;
    @Autowired
    private FortuneDepositService fortuneDepositService;
    @Autowired
    private FortuneDepositRest fortuneDepositRest;

    private List<CurrencyTemplateBo> savedRates;

    @BeforeEach
    void setUp() {
        savedRates = applicationScopeBo.getCurrencyTemplateBoList();
        List<CurrencyTemplateBo> rates = new ArrayList<>();
        rates.add(new CurrencyTemplateBo(1L, "USD", new BigDecimal("1.00")));
        rates.add(new CurrencyTemplateBo(2L, "CNY", new BigDecimal("7.20")));
        rates.add(new CurrencyTemplateBo(3L, "HKD", new BigDecimal("7.80")));
        applicationScopeBo.setCurrencyTemplateBoList(rates);

        SystemLoginUser admin = new SystemLoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setIsAdmin(Boolean.TRUE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, new ArrayList<>()));
    }

    @AfterEach
    void tearDown() {
        if (savedRates != null) {
            applicationScopeBo.setCurrencyTemplateBoList(savedRates);
        }
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("1. 总账-子账本恒等式、托管只读硬防护(33019)、三大计息基准(30/360精确200.00)与双入账模式(存量补录零扣卡+作废冲平)")
    void glSubLedgerInvariant_threeDayCountBenchmarks_andDualFundingModes() {
        Long groupId = createGroup("定存总账测试组-" + System.nanoTime(), "CNY");
        Long bookId = createBook(groupId, "家庭主账本", "CNY");
        Long cnyCardId = createBankCard(groupId, "招行一卡通", "CNY", new BigDecimal("300000.00"), "6225881012348899");
        Long usdCardId = createBankCard(groupId, "中行外币卡", "USD", new BigDecimal("20000.00"), "4563510000007766");

        // 1.1 预览三大计息基准：国内 10 万 2.40% 按月付息 (30/360) 即使 1月31日 起存跨越 2月 也每期精确产出 200.00 元
        DepositPreviewScheduleCommand p30360 = new DepositPreviewScheduleCommand();
        p30360.setBookId(bookId);
        p30360.setBankAccountId(cnyCardId);
        p30360.setPrincipal(new BigDecimal("100000.00"));
        p30360.setAnnualRate(new BigDecimal("2.4000"));
        p30360.setStartDate(LocalDate.of(2026, 1, 31));
        p30360.setTermMonths(12);
        p30360.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        p30360.setPayFrequency(DepositPayFrequencyEnum.MONTHLY.getValue());
        p30360.setDayCountType(DepositDayCountEnum.THIRTY_360.getValue());
        DepositSchedulePreviewVo preview30360 = fortuneDepositRest.previewSchedule(p30360).getData();
        assertThat(preview30360.getInstallmentCount()).isEqualTo(12);
        assertThat(preview30360.getTotalInterest()).isEqualByComparingTo("2400.00");
        assertThat(preview30360.getInstallments())
                .allMatch(inst -> inst.getInterestAmount().compareTo(new BigDecimal("200.00")) == 0);
        // 末期同时归还本金 100000.00
        assertThat(preview30360.getInstallments().get(11).getPrincipalAmount()).isEqualByComparingTo("100000.00");

        // Actual/360 vs Actual/365 对比（2026-03-01 至 2026-06-01 共 92 天，100000 * 3.60%）：
        // Actual/360: 100000 * 0.036 * 92 / 360 = 920.00
        // Actual/365: 100000 * 0.036 * 92 / 365 = 907.40
        DepositPreviewScheduleCommand pAct360 = new DepositPreviewScheduleCommand();
        pAct360.setBookId(bookId);
        pAct360.setBankAccountId(usdCardId);
        pAct360.setPrincipal(new BigDecimal("100000.00"));
        pAct360.setAnnualRate(new BigDecimal("3.6000"));
        pAct360.setStartDate(LocalDate.of(2026, 3, 1));
        pAct360.setTermMonths(3);
        pAct360.setInterestType(DepositInterestTypeEnum.MATURITY_ONCE.getValue());
        // USD 默认自动推导为 Actual/360
        DepositSchedulePreviewVo previewAct360 = fortuneDepositRest.previewSchedule(pAct360).getData();
        assertThat(previewAct360.getDayCountType()).isEqualTo(DepositDayCountEnum.ACTUAL_360.getValue());
        assertThat(previewAct360.getTotalInterest()).isEqualByComparingTo("920.00");

        pAct360.setDayCountType(DepositDayCountEnum.ACTUAL_365.getValue());
        DepositSchedulePreviewVo previewAct365 = fortuneDepositRest.previewSchedule(pAct360).getData();
        assertThat(previewAct365.getTotalInterest()).isEqualByComparingTo("907.40");

        // 1.2 新购划转模式 (fundingMode=1) 创建两张 CNY 存单 + 一张 USD 存单 -> 按币种复用唯一托管总账账户
        FortuneDepositAddCommand d1 = buildAddCmd(bookId, cnyCardId, "招行三年定存A",
                new BigDecimal("100000.00"), new BigDecimal("2.4000"),
                LocalDate.now(), 12, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "req-cny-1");
        FortuneDepositDetailVo dep1 = fortuneDepositService.add(d1);

        FortuneDepositAddCommand d2 = buildAddCmd(bookId, cnyCardId, "招行一年定存B",
                new BigDecimal("50000.00"), new BigDecimal("1.7525"),
                LocalDate.now(), 12, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "req-cny-2");
        FortuneDepositDetailVo dep2 = fortuneDepositService.add(d2);

        // 存量初始化补录模式 (fundingMode=2)：去年已买的老存单 80,000 CNY，按季付息，过去期次自动标为 HISTORICAL_SETTLED(4)
        FortuneDepositAddCommand d3Hist = buildAddCmd(bookId, cnyCardId, "去年存量三年定存C",
                new BigDecimal("80000.00"), new BigDecimal("2.6000"),
                LocalDate.now().minusMonths(7), 12, DepositInterestTypeEnum.PERIODIC.getValue(),
                DepositPayFrequencyEnum.QUARTERLY.getValue(), DepositFundingModeEnum.HISTORICAL_INIT.getValue(), "req-cny-hist");
        d3Hist.setMarkHistoricalInstallmentsSettled(Boolean.TRUE);
        FortuneDepositDetailVo dep3Hist = fortuneDepositService.add(d3Hist);

        // USD 存单 5,000 USD
        FortuneDepositAddCommand d4Usd = buildAddCmd(bookId, usdCardId, "美元半年定存",
                new BigDecimal("5000.00"), new BigDecimal("4.5000"),
                LocalDate.now(), 6, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "req-usd-1");
        FortuneDepositDetailVo dep4Usd = fortuneDepositService.add(d4Usd);

        // 验证：招行一卡通只被扣减了 d1(100,000) + d2(50,000) = 150,000，剩余 150,000.00（d3Hist 存量补录绝不扣减储蓄卡！）
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("150000.00");
        assertThat(fortuneAccountRepo.getById(usdCardId).getBalance()).isEqualByComparingTo("15000.00");

        // 验证：分组下仅懒加载出 2 个固定存款托管总账账户：固定存款（CNY）与 固定存款（USD）
        List<FortuneAccountEntity> depositGlAccounts = fortuneAccountRepo.getEnableAccountList(groupId).stream()
                .filter(a -> Objects.equals(AccountTypeEnum.DEPOSIT.getValue(), a.getAccountType()))
                .toList();
        assertThat(depositGlAccounts).hasSize(2);
        assertThat(dep1.getDepositAccountId()).isEqualTo(dep2.getDepositAccountId()).isEqualTo(dep3Hist.getDepositAccountId());
        assertThat(dep4Usd.getDepositAccountId()).isNotEqualTo(dep1.getDepositAccountId());

        FortuneAccountEntity cnyGl = fortuneAccountRepo.getById(dep1.getDepositAccountId());
        FortuneAccountEntity usdGl = fortuneAccountRepo.getById(dep4Usd.getDepositAccountId());
        assertThat(cnyGl.getAccountName()).isEqualTo("固定存款（CNY）");
        assertThat(cnyGl.getBalance()).isEqualByComparingTo("230000.00"); // 100,000 + 50,000 + 80,000 恒等！
        assertThat(usdGl.getAccountName()).isEqualTo("固定存款（USD）");
        assertThat(usdGl.getBalance()).isEqualByComparingTo("5000.00");

        // 验证存量存单 d3Hist 的前 2 期（起存 -7M -> 第1期 -4M、第2期 -1M）已自动标记为 HISTORICAL_SETTLED(4)，不触发逾期提醒！
        assertThat(dep3Hist.getInstallments()).hasSize(4);
        assertThat(dep3Hist.getInstallments().get(0).getStatus())
                .isEqualTo(DepositInstallmentStatusEnum.HISTORICAL_SETTLED.getValue());
        assertThat(dep3Hist.getInstallments().get(1).getStatus())
                .isEqualTo(DepositInstallmentStatusEnum.HISTORICAL_SETTLED.getValue());
        assertThat(dep3Hist.getInstallments().get(2).getStatus())
                .isEqualTo(DepositInstallmentStatusEnum.PENDING.getValue());
        assertThat(fortuneDepositService.reminders(bookId)).isEmpty();

        // 验证作废存量补录存单 d3Hist：自动冲回 PRINCIPAL_INIT (ADJUST) 余额，CNY 总账从 230,000 精确退回 150,000，储蓄卡仍为 150,000！
        fortuneDepositService.voidDeposit(bookId, dep3Hist.getDepositId());
        assertThat(fortuneAccountRepo.getById(cnyGl.getAccountId()).getBalance()).isEqualByComparingTo("150000.00");
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("150000.00");

        // 1.3 验证 FortuneAccountService 对 AccountType=5 的全入口服务端硬拦截 (33019 DEPOSIT_ACCOUNT_MANAGED_READONLY)
        FortuneAccountAddCommand manualAddGl = new FortuneAccountAddCommand();
        manualAddGl.setGroupId(groupId);
        manualAddGl.setAccountName("伪造定存户");
        manualAddGl.setAccountType(AccountTypeEnum.DEPOSIT.getValue());
        manualAddGl.setCurrencyCode("CNY");
        manualAddGl.setBalance(BigDecimal.ZERO);
        assertApiError(() -> fortuneAccountService.add(manualAddGl), ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);

        FortuneAccountModifyCommand manualModGl = new FortuneAccountModifyCommand();
        manualModGl.setAccountId(cnyGl.getAccountId());
        manualModGl.setGroupId(groupId);
        manualModGl.setAccountName("篡改名称");
        manualModGl.setAccountType(AccountTypeEnum.DEPOSIT.getValue());
        manualModGl.setCurrencyCode("CNY");
        assertApiError(() -> fortuneAccountService.modify(manualModGl), ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);

        FortuneAccountAdjustCommand manualAdjGl = new FortuneAccountAdjustCommand();
        manualAdjGl.setBookId(bookId);
        manualAdjGl.setAccountId(cnyGl.getAccountId());
        manualAdjGl.setBalance(new BigDecimal("999999.00"));
        manualAdjGl.setTradeTime(LocalDateTime.now());
        assertApiError(() -> fortuneAccountService.balanceAdjust(manualAdjGl), ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);

        assertApiError(() -> fortuneAccountService.moveToRecycleBin(groupId, cnyGl.getAccountId()),
                ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        assertApiError(() -> fortuneAccountService.remove(groupId, cnyGl.getAccountId()),
                ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        assertApiError(() -> fortuneAccountService.disable(groupId, cnyGl.getAccountId()),
                ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        assertApiError(() -> fortuneAccountService.canExpense(groupId, cnyGl.getAccountId()),
                ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
        assertApiError(() -> fortuneAccountService.cannotTransferOut(groupId, cnyGl.getAccountId()),
                ErrorCode.Business.DEPOSIT_ACCOUNT_MANAGED_READONLY);
    }

    @Test
    @DisplayName("2. 幂等重放与冲突(33020)、分级编辑(Tier-1全量重建 vs Tier-2锁定33015)、7天窗口(33013)、到期还本续存与账单侧兄弟单原子联删")
    void idempotency_tieredModify_maturityRollover_andBillPipelineSiblingCoDelete() {
        Long groupId = createGroup("存单生命周期测试组-" + System.nanoTime(), "CNY");
        Long bookId = createBook(groupId, "生命周期账本", "CNY");
        Long cnyCardId = createBankCard(groupId, "工行储蓄卡", "CNY", new BigDecimal("200000.00"), "6222021234561122");
        Long bankPayeeId = createPayee(bookId, "中国工商银行");
        Long expCatId = createCategory(bookId, "日常购物", CategoryTypeEnum.EXPENSE.getValue());

        // 创建一个归物用于验证存单派生流水禁止绑定归物
        FortuneGoodsKeeperAddCommand keeperCmd = new FortuneGoodsKeeperAddCommand();
        keeperCmd.setBookId(bookId);
        keeperCmd.setGoodsName("测试归物");
        keeperCmd.setCategoryId(expCatId);
        keeperCmd.setPrice(new BigDecimal("500.00"));
        keeperCmd.setPurchaseDate(LocalDate.now());
        keeperCmd.setUseByTimes(Boolean.FALSE);
        keeperCmd.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        Long keeperId = fortuneGoodsKeeperService.add(keeperCmd);

        // 2.1 幂等校验：相同 (bookId, requestId) + 相同载荷 -> 安全幂等重放；不同载荷 -> 33020
        // 设定 2 个月期按月付息：起存日为 today - 1 个月 + 20 天 => 第1期 dueDate = today + 20 天 (> 7天窗口)
        FortuneDepositAddCommand cmd = buildAddCmd(bookId, cnyCardId, "工行双月定存",
                new BigDecimal("60000.00"), new BigDecimal("2.4000"),
                LocalDate.now().minusMonths(1).plusDays(20), 2,
                DepositInterestTypeEnum.PERIODIC.getValue(), DepositPayFrequencyEnum.MONTHLY.getValue(),
                DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "idem-key-001");
        cmd.setPayeeId(bankPayeeId);

        FortuneDepositDetailVo created = fortuneDepositService.add(cmd);
        FortuneDepositDetailVo replayed = fortuneDepositService.add(cmd);
        assertThat(replayed.getDepositId()).isEqualTo(created.getDepositId());
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("140000.00");

        FortuneDepositAddCommand conflictCmd = buildAddCmd(bookId, cnyCardId, "工行双月定存",
                new BigDecimal("80000.00"), new BigDecimal("2.4000"),
                cmd.getStartDate(), 2, DepositInterestTypeEnum.PERIODIC.getValue(),
                DepositPayFrequencyEnum.MONTHLY.getValue(), DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(),
                "idem-key-001");
        assertApiError(() -> fortuneDepositService.add(conflictCmd), ErrorCode.Business.DEPOSIT_REQUEST_CONFLICT);

        // 2.2 校验超过 7 天窗口禁止提前确认入账 (33013)
        Long firstInstTooEarlyId = created.getInstallments().get(0).getInstallmentId();
        FortuneDepositConfirmCommand earlyConfirm = new FortuneDepositConfirmCommand();
        earlyConfirm.setBookId(bookId);
        earlyConfirm.setDepositId(created.getDepositId());
        earlyConfirm.setInstallmentId(firstInstTooEarlyId);
        assertApiError(() -> fortuneDepositService.confirmInstallment(earlyConfirm),
                ErrorCode.Business.DEPOSIT_CONFIRM_TOO_EARLY);

        // 2.3 Tier-1 干净存单编辑：将本金从 60,000 改为 100,000，起存日改为 today - 2 个月（两期均已进入可确认窗口）
        FortuneDepositModifyCommand tier1Mod = new FortuneDepositModifyCommand();
        tier1Mod.setBookId(bookId);
        tier1Mod.setDepositId(created.getDepositId());
        tier1Mod.setPrincipal(new BigDecimal("100000.00"));
        tier1Mod.setStartDate(LocalDate.now().minusMonths(2));
        FortuneDepositDetailVo rebuilt = fortuneDepositService.modify(tier1Mod);

        assertThat(rebuilt.getPrincipal()).isEqualByComparingTo("100000.00");
        // 储蓄卡 200,000 -> 退回旧 60,000 -> 扣新 100,000 = 100,000.00；定存总账 = 100,000.00
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("100000.00");
        assertThat(fortuneAccountRepo.getById(rebuilt.getDepositAccountId()).getBalance()).isEqualByComparingTo("100000.00");

        // 7 天内/已到期提醒列表应包含这 2 期
        List<FortuneDepositReminderVo> reminders = fortuneDepositService.reminders(bookId);
        assertThat(reminders).hasSize(2);

        // 2.4 确认第 1 期利息 (200.00) -> 存单进入 Tier-2 已产流水锁定态
        FortuneDepositDetailVo.InstallmentVo p1 = rebuilt.getInstallments().get(0);
        FortuneDepositConfirmCommand c1 = new FortuneDepositConfirmCommand();
        c1.setBookId(bookId);
        c1.setDepositId(rebuilt.getDepositId());
        c1.setInstallmentId(p1.getInstallmentId());
        FortuneDepositConfirmVo c1Res = fortuneDepositService.confirmInstallment(c1);
        assertThat(c1Res.getMatured()).isFalse();
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("100200.00");

        // Tier-2 锁定验证：改本金抛 33015，仅改名称和备注放行
        FortuneDepositModifyCommand badTier2 = new FortuneDepositModifyCommand();
        badTier2.setBookId(bookId);
        badTier2.setDepositId(rebuilt.getDepositId());
        badTier2.setPrincipal(new BigDecimal("120000.00"));
        assertApiError(() -> fortuneDepositService.modify(badTier2), ErrorCode.Business.DEPOSIT_PARAMS_LOCKED);

        FortuneDepositModifyCommand safeTier2 = new FortuneDepositModifyCommand();
        safeTier2.setBookId(bookId);
        safeTier2.setDepositId(rebuilt.getDepositId());
        safeTier2.setDepositName("工行双月定存-家庭备用金");
        safeTier2.setRemark("夫妻共享");
        FortuneDepositDetailVo renamed = fortuneDepositService.modify(safeTier2);
        assertThat(renamed.getDepositName()).isEqualTo("工行双月定存-家庭备用金");

        // 2.5 账单页编辑第 1 期利息金额（银行尾差微调 200.00 -> 201.50）：放行且联动更新已收利息！
        Long p1IntBillId = c1Res.getInterestBillId();
        FortuneBillBo p1BillBo = loadBillBo(bookId, p1IntBillId);
        assertThat(p1BillBo.getDepositBillRole()).isEqualTo(DepositBillRoleEnum.INTEREST_PERIODIC.getValue());

        FortuneBillModifyCommand tweakInterest = new FortuneBillModifyCommand();
        tweakInterest.setBookId(bookId);
        tweakInterest.setBillId(p1IntBillId);
        tweakInterest.setAccountId(cnyCardId);
        tweakInterest.setBillType(BillTypeEnum.INCOME.getValue());
        tweakInterest.setTitle(p1BillBo.getTitle());
        tweakInterest.setTradeTime(p1BillBo.getTradeTime());
        tweakInterest.setPayeeId(p1BillBo.getPayeeId());
        tweakInterest.setConfirm(Boolean.TRUE);
        tweakInterest.setInclude(Boolean.TRUE);
        CategoryAmountDTO tweakedPair = new CategoryAmountDTO();
        tweakedPair.setCategoryId(renamed.getInterestCategoryId());
        tweakedPair.setAmount(new BigDecimal("201.50"));
        tweakInterest.setCategoryAmountPair(List.of(tweakedPair));
        fortuneBillService.modify(tweakInterest);

        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("100201.50");
        assertThat(fortuneDepositService.detail(bookId, renamed.getDepositId()).getReceivedInterest())
                .isEqualByComparingTo("201.50");

        // 试图在账单页把存单利息单取消确认 (confirm=false) 或绑定归物 -> 必须被拦截！
        tweakInterest.setConfirm(Boolean.FALSE);
        assertApiError(() -> fortuneBillService.modify(tweakInterest), ErrorCode.Business.DEPOSIT_BILL_LOCKED);
        tweakInterest.setConfirm(Boolean.TRUE);
        tweakInterest.setGoodsKeeperId(keeperId);
        assertThatThrownBy(() -> fortuneBillService.modify(tweakInterest)).isInstanceOf(ApiException.class);

        // 试图在账单页单笔删除建单本金划转流水 (PRINCIPAL_TRANSFER_IN) -> 33016 硬拦截！
        FortuneDepositQuery billRoleQuery = new FortuneDepositQuery();
        billRoleQuery.setBookId(bookId);
        FortuneBillQuery findTransferIn = new FortuneBillQuery();
        findTransferIn.setBookId(bookId);
        Long principalInBillId = fortuneBillService.getPage(findTransferIn).getRows().stream()
                .filter(b -> DepositBillRoleEnum.PRINCIPAL_TRANSFER_IN.getValue().equals(b.getDepositBillRole()))
                .map(FortuneBillBo::getBillId)
                .findFirst().orElseThrow();
        assertApiError(() -> fortuneBillService.remove(bookId, principalInBillId),
                ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);

        // 2.6 登记一笔额外加息券 (INTEREST_EXTRA = 50.00)，再确认第 2 期（末期到期本息同结）
        FortuneDepositExtraCommand extraCmd = new FortuneDepositExtraCommand();
        extraCmd.setBookId(bookId);
        extraCmd.setDepositId(renamed.getDepositId());
        extraCmd.setAccountId(cnyCardId);
        extraCmd.setAmount(new BigDecimal("50.00"));
        extraCmd.setReceivedDate(LocalDateTime.now().withNano(0));
        extraCmd.setRemark("新客加息礼");
        FortuneDepositExtraVo extraVo = fortuneDepositService.addExtraInterest(extraCmd);
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("100251.50");

        // 确认第 2 期（末期：利息 200.00 + 本金回卡 100,000.00）
        FortuneDepositDetailVo.InstallmentVo p2 = renamed.getInstallments().get(1);
        FortuneDepositConfirmCommand c2 = new FortuneDepositConfirmCommand();
        c2.setBookId(bookId);
        c2.setDepositId(renamed.getDepositId());
        c2.setInstallmentId(p2.getInstallmentId());
        FortuneDepositConfirmVo c2Res = fortuneDepositService.confirmInstallment(c2);

        assertThat(c2Res.getMatured()).isTrue();
        assertThat(c2Res.getDepositStatus()).isEqualTo(DepositStatusEnum.MATURED.getValue());
        assertThat(c2Res.getRolloverPrincipal()).isEqualByComparingTo("100000.00");
        assertThat(c2Res.getRolloverPrincipalAndInterest()).isEqualByComparingTo("100200.00");
        // 定存总账归零，储蓄卡收到本金 100,000 + 末期利息 200 = 200,451.50
        assertThat(fortuneAccountRepo.getById(renamed.getDepositAccountId()).getBalance()).isEqualByComparingTo("0.00");
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("200451.50");

        // 2.7 验证可回导账单 Excel 导出必须排除所有 deposit_id IS NOT NULL 的存单派生流水（防回导重放翻倍）
        addOrdinaryExpense(bookId, cnyCardId, expCatId, new BigDecimal("88.00"), "普通买菜");
        List<FortuneBillImportExcelVo> exportableBills = fortuneBillService.listImportExcelRows(findTransferIn);
        assertThat(exportableBills).hasSize(1);
        assertThat(exportableBills.get(0).getTitle()).isEqualTo("普通买菜");

        // 2.8 验证从账单页直接删除末期本金回卡单 (PRINCIPAL_MATURITY)：
        // DepositBillPipelineAdapter 必须原子联删末期兄弟利息单 + 回滚第2期为 PENDING + 存单状态从 MATURED 退回 ACTIVE！
        fortuneBillService.remove(bookId, c2Res.getPrincipalBillId());

        FortuneDepositDetailVo afterCoDelete = fortuneDepositService.detail(bookId, renamed.getDepositId());
        assertThat(afterCoDelete.getStatus()).isEqualTo(DepositStatusEnum.ACTIVE.getValue());
        assertThat(afterCoDelete.getInstallments().get(1).getStatus())
                .isEqualTo(DepositInstallmentStatusEnum.PENDING.getValue());
        assertThat(afterCoDelete.getInstallments().get(1).getInterestBillId()).isNull();
        assertThat(afterCoDelete.getInstallments().get(1).getPrincipalBillId()).isNull();
        // 定存总账重新回到 100,000.00，储蓄卡精确回退 (200451.50 - 88.00 - 100000.00 - 200.00) = 100,163.50
        assertThat(fortuneAccountRepo.getById(renamed.getDepositAccountId()).getBalance()).isEqualByComparingTo("100000.00");
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("100163.50");

        // 从账单页删除额外利息流水 -> 自动联动清理 fortune_deposit_extra 记录
        fortuneBillService.remove(bookId, extraVo.getBillId());
        assertThat(fortuneDepositService.detail(bookId, renamed.getDepositId()).getExtras()).isEmpty();
    }

    @Test
    @DisplayName("3. 提前支取全分支闭环：已派息倒扣负收入冲回(Δ<0)、到期一次性正补差(Δ>0，修复原PR零利息缺陷)与不冲回开关")
    void earlyWithdrawal_coversNegativeClawback_positiveMaturityOnce_andNoRecoverBranches() {
        Long groupId = createGroup("提前支取测试组-" + System.nanoTime(), "CNY");
        Long bookId = createBook(groupId, "提前支取账本", "CNY");
        Long cnyCardId = createBankCard(groupId, "建行储蓄卡", "CNY", new BigDecimal("500000.00"), "6217000011112222");

        // 场景 A：按月付息存单 100,000 @ 2.40%，已确认第 1 期 200.00，持有 45 天按活期 0.35% 提前支取且开启倒扣
        // 活期应得 I = 100000 * 0.35% * 45 / 365 = 43.15；已派 C = 200.00 -> 结算差额 Δ = 43.15 - 200.00 = -156.85（负收入冲回）
        LocalDate startA = LocalDate.now().minusDays(45);
        FortuneDepositDetailVo depA = fortuneDepositService.add(buildAddCmd(
                bookId, cnyCardId, "按月付息提前支取单",
                new BigDecimal("100000.00"), new BigDecimal("2.4000"),
                startA, 12, DepositInterestTypeEnum.PERIODIC.getValue(),
                DepositPayFrequencyEnum.MONTHLY.getValue(),
                DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "ew-neg-1"));

        FortuneDepositConfirmCommand confirmP1 = new FortuneDepositConfirmCommand();
        confirmP1.setBookId(bookId);
        confirmP1.setDepositId(depA.getDepositId());
        confirmP1.setInstallmentId(depA.getInstallments().get(0).getInstallmentId());
        fortuneDepositService.confirmInstallment(confirmP1);
        // 此时卡余额 = 500,000 - 100,000 + 200 = 400,200.00

        FortuneDepositEarlyWithdrawCommand ewNegCmd = new FortuneDepositEarlyWithdrawCommand();
        ewNegCmd.setBookId(bookId);
        ewNegCmd.setDepositId(depA.getDepositId());
        ewNegCmd.setWithdrawDate(LocalDate.now());
        ewNegCmd.setDemandAnnualRate(new BigDecimal("0.3500"));
        ewNegCmd.setRecoverPaidInterest(Boolean.TRUE);

        FortuneDepositEarlyWithdrawPreviewVo prevNeg = fortuneDepositService.previewEarlyWithdraw(ewNegCmd);
        assertThat(prevNeg.getHeldDays()).isEqualTo(45L);
        assertThat(prevNeg.getDemandYearDays()).isEqualTo(365);
        assertThat(prevNeg.getDemandInterest()).isEqualByComparingTo("43.15");
        assertThat(prevNeg.getPaidInterest()).isEqualByComparingTo("200.00");
        assertThat(prevNeg.getRecoverAmount()).isEqualByComparingTo("156.85");
        assertThat(prevNeg.getSettlementInterestDelta()).isEqualByComparingTo("-156.85");
        assertThat(prevNeg.getActualReceipt()).isEqualByComparingTo("99843.15");

        FortuneDepositEarlyWithdrawVo execNeg = fortuneDepositService.earlyWithdraw(ewNegCmd);
        assertThat(execNeg.getStatus()).isEqualTo(DepositStatusEnum.EARLY_WITHDRAWN.getValue());
        assertThat(execNeg.getSettlementInterestDelta()).isEqualByComparingTo("-156.85");
        // 卡最终余额 = 400,200 + 100,000 - 156.85 = 500,043.15（净赚正好等于 43.15 活期利息！），总账退回 0.00
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("500043.15");
        assertThat(fortuneAccountRepo.getById(depA.getDepositAccountId()).getBalance()).isEqualByComparingTo("0.00");
        // 提前支取结算流水禁止在账单页单笔删除
        assertApiError(() -> fortuneBillService.remove(bookId, execNeg.getInterestBillId()),
                ErrorCode.Business.DEPOSIT_BILL_NOT_DELETABLE);

        // 场景 B：到期一次性还本付息存单 (C = 0.00)，持有 73 天按活期 0.50% 提前支取 -> Δ = +100.00 正收入补差（修复原 PR 漏派活期利息 bug）
        // I = 100000 * 0.50% * 73 / 365 = 100.00, C = 0 -> Δ = +100.00
        FortuneDepositDetailVo depB = fortuneDepositService.add(buildAddCmd(
                bookId, cnyCardId, "整存整取提前支取单",
                new BigDecimal("100000.00"), new BigDecimal("2.2000"),
                LocalDate.now().minusDays(73), 12, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "ew-pos-1"));

        FortuneDepositEarlyWithdrawCommand ewPosCmd = new FortuneDepositEarlyWithdrawCommand();
        ewPosCmd.setBookId(bookId);
        ewPosCmd.setDepositId(depB.getDepositId());
        ewPosCmd.setWithdrawDate(LocalDate.now());
        ewPosCmd.setDemandAnnualRate(new BigDecimal("0.5000"));
        ewPosCmd.setRecoverPaidInterest(Boolean.TRUE);

        FortuneDepositEarlyWithdrawVo execPos = fortuneDepositService.earlyWithdraw(ewPosCmd);
        assertThat(execPos.getSettlementInterestDelta()).isEqualByComparingTo("100.00");
        assertThat(execPos.getRecoveredInterest()).isEqualByComparingTo("0.00");
        assertThat(execPos.getActualReceipt()).isEqualByComparingTo("100100.00");
        // 卡余额 = 500,043.15 + 100.00 = 500,143.15，总账归零
        assertThat(fortuneAccountRepo.getById(cnyCardId).getBalance()).isEqualByComparingTo("500143.15");
        assertThat(fortuneAccountRepo.getById(depB.getDepositAccountId()).getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("4. 跨币种汇率折算、引用守卫(33021)+分类/机构软删除降级、防公式注入导出与零 AWT GraalVM 安全家庭分享快照")
    void multiCurrencyFx_referenceGuards_formulaSafeExport_andZeroAwtShareSnapshot() throws IOException {
        Long groupId = createGroup("家庭财富分享测试组-" + System.nanoTime(), "CNY");
        Long bookId = createBook(groupId, "家庭财富总账本", "CNY");
        Long cnyCardId = createBankCard(groupId, "招行金葵花", "CNY", new BigDecimal("500000.00"), "6225880099993344");
        Long usdCardId = createBankCard(groupId, "汇丰美元账户", "USD", new BigDecimal("50000.00"), "4111222233339988");

        Long cmbPayeeId = createPayee(bookId, "招商银行");
        Long hsbcPayeeId = createPayee(bookId, "汇丰银行");
        Long customYieldCatId = createCategory(bookId, "外币定存收益", CategoryTypeEnum.INCOME.getValue());

        // 创建 1 张 CNY 存单 (100,000 CNY @ 2.00%) + 1 张 USD 存单 (=恶意公式名测试, 10,000 USD @ 5.00%, 折合 72,000 CNY)
        FortuneDepositAddCommand cnyAdd = buildAddCmd(bookId, cnyCardId, "家庭教育金三年定存",
                new BigDecimal("100000.00"), new BigDecimal("2.0000"),
                LocalDate.now().minusMonths(1), 12, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "share-cny-1");
        cnyAdd.setPayeeId(cmbPayeeId);
        FortuneDepositDetailVo cnyDep = fortuneDepositService.add(cnyAdd);

        FortuneDepositAddCommand usdAdd = buildAddCmd(bookId, usdCardId, "=SUM(1,2)美元高息单",
                new BigDecimal("10000.00"), new BigDecimal("5.0000"),
                LocalDate.now().minusMonths(1), 3, DepositInterestTypeEnum.PERIODIC.getValue(),
                DepositPayFrequencyEnum.MONTHLY.getValue(),
                DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "share-usd-1");
        usdAdd.setPayeeId(hsbcPayeeId);
        usdAdd.setInterestCategoryId(customYieldCatId);
        FortuneDepositDetailVo usdDep = fortuneDepositService.add(usdAdd);

        // 软删除/移入回收站 自定义收益分类与汇丰交易对象 -> 随后确认 USD 第 1 期利息时应优雅降级至默认「理财收益」与 null payee 而不报错！
        fortuneCategoryService.moveToRecycleBin(bookId, customYieldCatId);
        fortunePayeeService.moveToRecycleBin(bookId, hsbcPayeeId);

        FortuneDepositConfirmCommand confirmUsdP1 = new FortuneDepositConfirmCommand();
        confirmUsdP1.setBookId(bookId);
        confirmUsdP1.setDepositId(usdDep.getDepositId());
        confirmUsdP1.setInstallmentId(usdDep.getInstallments().get(0).getInstallmentId());
        FortuneDepositConfirmVo usdConfirmVo = fortuneDepositService.confirmInstallment(confirmUsdP1);

        // 验证 USD 利息流水走 IncomeBillStrategy 自动按汇率 7.20 写入了 bookConvertedAmount!
        FortuneBillBo usdIntBill = loadBillBo(bookId, usdConfirmVo.getInterestBillId());
        BigDecimal usdP1Amt = usdDep.getInstallments().get(0).getInterestAmount();
        assertThat(usdIntBill.getAmount()).isEqualByComparingTo(usdP1Amt);
        assertThat(usdIntBill.getConvertedAmount())
                .isEqualByComparingTo(usdP1Amt.multiply(new BigDecimal("7.20")).setScale(2, java.math.RoundingMode.HALF_UP));

        // 4.1 引用守卫：
        // (a) 即使存量补录存单不在储蓄卡上产生本金流水，DepositReferenceGuard 依然拦截物理删除该关联银行卡 (ACCOUNT_USED_CANNOT_REMOVE)；
        // (b) 含存单历史记录的账本禁止物理删除 (33021 DEPOSIT_HISTORY_EXISTS)
        Long histOnlyCardId = createBankCard(groupId, "无流水存量关联卡", "CNY", new BigDecimal("10000.00"), "6222000099990000");
        FortuneDepositDetailVo histGuardDep = fortuneDepositService.add(buildAddCmd(
                bookId, histOnlyCardId, "存量引用守卫测试单",
                new BigDecimal("10000.00"), new BigDecimal("1.8000"),
                LocalDate.now(), 6, DepositInterestTypeEnum.MATURITY_ONCE.getValue(),
                null, DepositFundingModeEnum.HISTORICAL_INIT.getValue(), "hist-guard-1"));
        assertApiError(() -> fortuneAccountService.remove(groupId, histOnlyCardId), ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE);
        fortuneDepositService.voidDeposit(bookId, histGuardDep.getDepositId());
        assertApiError(() -> fortuneAccountService.remove(groupId, histOnlyCardId), ErrorCode.Business.ACCOUNT_USED_CANNOT_REMOVE);
        fortuneBookService.moveToRecycleBin(bookId);
        assertApiError(() -> fortuneBookService.remove(bookId), ErrorCode.Business.DEPOSIT_HISTORY_EXISTS);
        fortuneBookService.putBack(bookId);

        // 4.2 校验 overview 与 shareSnapshot 聚合快照（多币种折算、加权平均利率、卡号仅保留后4位脱敏、银行与到期时间轴分布）
        FortuneDepositOverviewVo overview = fortuneDepositRest.overview(bookId).getData();
        // 总在途本金折算 = 100,000 CNY + 10,000 * 7.20 CNY = 172,000.00 CNY
        assertThat(overview.getActiveCount()).isEqualTo(2);
        assertThat(overview.getActivePrincipalConverted()).isEqualByComparingTo("172000.00");
        assertThat(overview.getFxConversionIncomplete()).isFalse();
        assertThat(overview.getCurrencyBreakdown()).hasSize(2);
        // 加权平均年化利率 = (100000 * 2.00 + 72000 * 5.00) / 172000 = 560000 / 172000 = 3.2558%
        assertThat(overview.getWeightedAvgAnnualRate()).isEqualByComparingTo("3.2558");

        FortuneDepositShareSnapshotQuery snapQuery = new FortuneDepositShareSnapshotQuery();
        snapQuery.setBookId(bookId);
        FortuneDepositShareSnapshotVo snapshot = fortuneDepositRest.shareSnapshot(snapQuery).getData();
        assertThat(snapshot.getBookCurrency()).isEqualTo("CNY");
        assertThat(snapshot.getTotalCount()).isEqualTo(2);
        assertThat(snapshot.getTotalPrincipalConverted()).isEqualByComparingTo("172000.00");
        assertThat(snapshot.getWeightedAvgAnnualRate()).isEqualByComparingTo("3.2558");
        assertThat(snapshot.getCurrencyBreakdown()).hasSize(2);
        assertThat(snapshot.getBankBreakdown()).hasSize(2);
        assertThat(snapshot.getMaturityTimeline()).isNotEmpty();
        assertThat(snapshot.getItems()).hasSize(2);
        // 卡号安全校验：仅允许输出 4 位尾号（3344 / 9988），绝不暴露完整卡号
        assertThat(snapshot.getItems())
                .extracting(FortuneDepositShareSnapshotVo.ShareDepositItemVo::getBankCardTail4)
                .containsExactlyInAnyOrder("3344", "9988");

        // 单张指定 depositIds 快照过滤
        snapQuery.setDepositIds(List.of(cnyDep.getDepositId()));
        FortuneDepositShareSnapshotVo singleSnap = fortuneDepositRest.shareSnapshot(snapQuery).getData();
        assertThat(singleSnap.getItems()).hasSize(1);
        assertThat(singleSnap.getItems().get(0).getCertificateNo()).startsWith("FB-CD-");

        // 4.3 Excel 人读导出防公式注入校验
        FortuneDepositQuery exportQ = new FortuneDepositQuery();
        exportQ.setBookId(bookId);
        List<FortuneDepositExportVo> humanRows = fortuneDepositService.toHumanExport(fortuneDepositService.listForExport(exportQ));
        assertThat(humanRows).anyMatch(r -> "'=SUM(1,2)美元高息单".equals(r.getDepositName()));
        assertThat(FortuneDepositService.safeExcelText("@HYPERLINK()")).isEqualTo("'@HYPERLINK()");
        assertThat(FortuneDepositService.safeExcelText("+12345")).isEqualTo("'+12345");
        assertThat(FortuneDepositService.safeExcelText("-12345")).isEqualTo("'-12345");

        // 4.4 GraalVM Native Image 架构红线守卫：扫描新增存单服务端全部源码，确保零 java.awt.* / javax.imageio.* 依赖
        Path repoRoot = Path.of("..").toAbsolutePath().normalize();
        List<Path> depositJavaFiles = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(repoRoot)) {
            walk.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .filter(p -> p.toString().contains("/deposit/"))
                    .forEach(depositJavaFiles::add);
        }
        assertThat(depositJavaFiles).isNotEmpty();
        for (Path javaFile : depositJavaFiles) {
            String src = Files.readString(javaFile);
            assertThat(src)
                    .withFailMessage("GraalVM Native Image 违规：存单源码 %s 不得引入 java.awt 或 javax.imageio", javaFile)
                    .doesNotContain("import java.awt.")
                    .doesNotContain("import javax.imageio.");
        }
    }

    @Test
    @DisplayName("6. 按期付息四档频率契约对齐：1=按月、2=按季、3=按半年、4=按年 预览与建单闭环")
    void periodicPayFrequencies_semiAnnualAndAnnual_previewAndAdd() {
        Long groupId = createGroup("付息频率四档对齐组-" + System.nanoTime(), "CNY");
        Long bookId = createBook(groupId, "定存频率账本", "CNY");
        Long cardId = createBankCard(groupId, "工行储蓄卡", "CNY", new BigDecimal("50000.00"), "6222021000001122");

        // 按半年付息（wire value = 3，stepMonths = 6）：2 年（24 个月）10,000 元 @ 2.40% (30/360) -> 4 期 * 120.00 = 480.00
        DepositPreviewScheduleCommand semiAnnualPreviewCmd = new DepositPreviewScheduleCommand();
        semiAnnualPreviewCmd.setBookId(bookId);
        semiAnnualPreviewCmd.setBankAccountId(cardId);
        semiAnnualPreviewCmd.setPrincipal(new BigDecimal("10000.00"));
        semiAnnualPreviewCmd.setAnnualRate(new BigDecimal("2.4000"));
        semiAnnualPreviewCmd.setStartDate(LocalDate.of(2026, 12, 28));
        semiAnnualPreviewCmd.setTermMonths(24);
        semiAnnualPreviewCmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        semiAnnualPreviewCmd.setPayFrequency(3);
        semiAnnualPreviewCmd.setDayCountType(DepositDayCountEnum.THIRTY_360.getValue());
        DepositSchedulePreviewVo semiPreview = fortuneDepositRest.previewSchedule(semiAnnualPreviewCmd).getData();
        assertThat(semiPreview.getInstallmentCount()).isEqualTo(4);
        assertThat(semiPreview.getTotalInterest()).isEqualByComparingTo("480.00");
        assertThat(semiPreview.getInstallments())
                .allMatch(i -> i.getInterestAmount().compareTo(new BigDecimal("120.00")) == 0);

        // 按年付息（wire value = 4，stepMonths = 12）：5 年（60 个月）10,000 元 @ 2.00% (30/360) -> 5 期 * 200.00 = 1000.00
        DepositPreviewScheduleCommand annualPreviewCmd = new DepositPreviewScheduleCommand();
        annualPreviewCmd.setBookId(bookId);
        annualPreviewCmd.setBankAccountId(cardId);
        annualPreviewCmd.setPrincipal(new BigDecimal("10000.00"));
        annualPreviewCmd.setAnnualRate(new BigDecimal("2.0000"));
        annualPreviewCmd.setStartDate(LocalDate.of(2026, 12, 28));
        annualPreviewCmd.setTermMonths(60);
        annualPreviewCmd.setInterestType(DepositInterestTypeEnum.PERIODIC.getValue());
        annualPreviewCmd.setPayFrequency(4);
        annualPreviewCmd.setDayCountType(DepositDayCountEnum.THIRTY_360.getValue());
        DepositSchedulePreviewVo annualPreview = fortuneDepositRest.previewSchedule(annualPreviewCmd).getData();
        assertThat(annualPreview.getInstallmentCount()).isEqualTo(5);
        assertThat(annualPreview.getTotalInterest()).isEqualByComparingTo("1000.00");
        assertThat(annualPreview.getInstallments())
                .allMatch(i -> i.getInterestAmount().compareTo(new BigDecimal("200.00")) == 0);
        assertThat(annualPreview.getInstallments().get(4).getPrincipalAmount()).isEqualByComparingTo("10000.00");

        // 实际建单验证：按半年(3) 与 按年(4) 均可正常持久化并输出准确描述
        FortuneDepositDetailVo semiDep = fortuneDepositService.add(buildAddCmd(
                bookId, cardId, "两年按半年付息存单",
                new BigDecimal("10000.00"), new BigDecimal("2.4000"),
                LocalDate.of(2026, 12, 28), 24,
                DepositInterestTypeEnum.PERIODIC.getValue(), 3,
                DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "req-freq-3"));
        assertThat(semiDep.getPayFrequency()).isEqualTo(DepositPayFrequencyEnum.SEMI_ANNUALLY.getValue());
        assertThat(semiDep.getInstallments()).hasSize(4);

        FortuneDepositDetailVo annualDep = fortuneDepositService.add(buildAddCmd(
                bookId, cardId, "五年按年付息存单",
                new BigDecimal("10000.00"), new BigDecimal("2.0000"),
                LocalDate.of(2026, 12, 28), 60,
                DepositInterestTypeEnum.PERIODIC.getValue(), 4,
                DepositFundingModeEnum.TRANSFER_FROM_CARD.getValue(), "req-freq-4"));
        assertThat(annualDep.getPayFrequency()).isEqualTo(DepositPayFrequencyEnum.YEARLY.getValue());
        assertThat(annualDep.getInstallments()).hasSize(5);

        // 非法枚举值（如 5）仍被严格拒绝
        annualPreviewCmd.setPayFrequency(5);
        assertApiError(() -> fortuneDepositRest.previewSchedule(annualPreviewCmd),
                ErrorCode.Business.DEPOSIT_PARAM_INVALID);
    }

    // ==================== 测试辅助方法 ====================

    private void assertApiError(Runnable action, ErrorCode.Business expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode()).isEqualTo(expected));
    }

    private FortuneDepositAddCommand buildAddCmd(Long bookId, Long bankAccountId, String name,
                                                 BigDecimal principal, BigDecimal annualRate,
                                                 LocalDate startDate, Integer termMonths,
                                                 Integer interestType, Integer payFrequency,
                                                 Integer fundingMode, String requestId) {
        FortuneDepositAddCommand cmd = new FortuneDepositAddCommand();
        cmd.setBookId(bookId);
        cmd.setBankAccountId(bankAccountId);
        cmd.setDepositName(name);
        cmd.setPrincipal(principal);
        cmd.setAnnualRate(annualRate);
        cmd.setStartDate(startDate);
        cmd.setTermMonths(termMonths);
        cmd.setInterestType(interestType);
        cmd.setPayFrequency(payFrequency);
        cmd.setFundingMode(fundingMode);
        cmd.setRequestId(requestId);
        return cmd;
    }

    private Long createGroup(String groupName, String defaultCurrency) {
        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName(groupName);
        gCmd.setDefaultCurrency(defaultCurrency);
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);
        return fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> groupName.equals(g.getGroupName()))
                .findFirst().orElseThrow().getGroupId();
    }

    private Long createBook(Long groupId, String bookName, String defaultCurrency) {
        FortuneBookAddCommand bCmd = new FortuneBookAddCommand();
        bCmd.setGroupId(groupId);
        bCmd.setBookName(bookName);
        bCmd.setDefaultCurrency(defaultCurrency);
        return fortuneBookService.add(bCmd).getBookId();
    }

    private Long createBankCard(Long groupId, String name, String currency, BigDecimal balance, String cardNo) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode(currency);
        cmd.setCardNo(cardNo);
        cmd.setBalance(balance);
        cmd.setEnable(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setCanTransferIn(Boolean.TRUE);
        cmd.setCanTransferOut(Boolean.TRUE);
        fortuneAccountService.add(cmd);
        return fortuneAccountRepo.getEnableAccountList(groupId).stream()
                .filter(a -> name.equals(a.getAccountName()))
                .map(FortuneAccountEntity::getAccountId)
                .findFirst().orElseThrow();
    }

    private Long createPayee(Long bookId, String name) {
        FortunePayeeAddCommand cmd = new FortunePayeeAddCommand();
        cmd.setBookId(bookId);
        cmd.setPayeeName(name);
        cmd.setCanExpense(Boolean.TRUE);
        cmd.setCanIncome(Boolean.TRUE);
        cmd.setEnable(Boolean.TRUE);
        fortunePayeeService.add(cmd);
        return fortunePayeeService.getEnableList(bookId, null).stream()
                .filter(p -> name.equals(p.getPayeeName()))
                .map(FortunePayeeEntity::getPayeeId)
                .findFirst().orElseThrow();
    }

    private Long createCategory(Long bookId, String name, Integer type) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type);
        cmd.setParentId(-1L);
        cmd.setEnable(Boolean.TRUE);
        return fortuneCategoryService.add(cmd).getCategoryId();
    }

    private Long addOrdinaryExpense(Long bookId, Long accountId, Long categoryId, BigDecimal amount, String title) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setAccountId(accountId);
        cmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        cmd.setTitle(title);
        cmd.setTradeTime(LocalDateTime.now().withNano(0));
        cmd.setConfirm(Boolean.TRUE);
        cmd.setInclude(Boolean.TRUE);
        CategoryAmountDTO pair = new CategoryAmountDTO();
        pair.setCategoryId(categoryId);
        pair.setAmount(amount);
        cmd.setCategoryAmountPair(List.of(pair));
        return fortuneBillService.add(cmd);
    }

    private FortuneBillBo loadBillBo(Long bookId, Long billId) {
        FortuneBillQuery q = new FortuneBillQuery();
        q.setBookId(bookId);
        q.setBillIds(List.of(billId));
        return fortuneBillService.getPage(q).getRows().stream()
                .filter(b -> Objects.equals(billId, b.getBillId()))
                .findFirst().orElseThrow();
    }
}
