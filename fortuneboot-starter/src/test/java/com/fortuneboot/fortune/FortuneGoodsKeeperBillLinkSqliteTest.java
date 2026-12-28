package com.fortuneboot.fortune;

import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.fortune.AccountTypeEnum;
import com.fortuneboot.common.enums.fortune.BillTypeEnum;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.bo.fortune.FortuneBillBo;
import com.fortuneboot.domain.bo.fortune.tenplate.CurrencyTemplateBo;
import com.fortuneboot.domain.command.fortune.FortuneAccountAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneBillModifyCommand;
import com.fortuneboot.domain.command.fortune.FortuneBookAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneCategoryAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGroupAddCommand;
import com.fortuneboot.domain.dto.fortune.CategoryAmountDTO;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperOptionVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperUsageIncrementVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperVo;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.integrationTest.AbstractSqliteIntegrationTest;
import com.fortuneboot.repository.fortune.FortuneAccountRepo;
import com.fortuneboot.rest.fortune.FortuneGoodsKeeperRest;
import com.fortuneboot.service.fortune.FortuneAccountService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.service.fortune.FortuneBookService;
import com.fortuneboot.service.fortune.FortuneCategoryService;
import com.fortuneboot.service.fortune.FortuneGoodsKeeperService;
import com.fortuneboot.service.fortune.FortuneGroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("模块 B 集成验收：账单关联归物无状态实时索引聚合、多币种折算、全入口零漂移与跨账本守卫")
class FortuneGoodsKeeperBillLinkSqliteTest extends AbstractSqliteIntegrationTest {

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
    private FortuneGoodsKeeperService fortuneGoodsKeeperService;
    @Autowired
    private FortuneGoodsKeeperRest fortuneGoodsKeeperRest;
    @Autowired
    private FortuneBillService fortuneBillService;

    private List<CurrencyTemplateBo> savedRates;

    @BeforeEach
    void setUp() {
        savedRates = applicationScopeBo.getCurrencyTemplateBoList();
        List<CurrencyTemplateBo> rates = new ArrayList<>();
        rates.add(new CurrencyTemplateBo(1L, "USD", new BigDecimal("1.00")));
        rates.add(new CurrencyTemplateBo(2L, "CNY", new BigDecimal("7.20")));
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
    @DisplayName("跨币种收支关联、未确认/反确认过滤、改单解绑、按次递增及统计卡三处口径严格一致")
    void statelessMultiCurrencyAggregation_consistentAcrossLifecycleAndEndpoints() {
        String groupName = "归物关联测试组-" + System.nanoTime();
        FortuneGroupAddCommand gCmd = new FortuneGroupAddCommand();
        gCmd.setGroupName(groupName);
        gCmd.setDefaultCurrency("CNY");
        gCmd.setEnable(Boolean.TRUE);
        fortuneGroupService.add(gCmd, 1L);

        Long groupId = fortuneGroupService.getEnableGroupList().stream()
                .filter(g -> g.getGroupName().equals(groupName))
                .findFirst().orElseThrow().getGroupId();

        FortuneBookAddCommand bCmd = new FortuneBookAddCommand();
        bCmd.setGroupId(groupId);
        bCmd.setBookName("CNY主账本");
        bCmd.setDefaultCurrency("CNY");
        Long bookId = fortuneBookService.add(bCmd).getBookId();

        FortuneBookAddCommand otherBookCmd = new FortuneBookAddCommand();
        otherBookCmd.setGroupId(groupId);
        otherBookCmd.setBookName("隔离副账本");
        otherBookCmd.setDefaultCurrency("CNY");
        Long otherBookId = fortuneBookService.add(otherBookCmd).getBookId();

        Long cnyAccId = createAccount(groupId, "人民币卡", "CNY", new BigDecimal("10000.00"));
        Long usdAccId = createAccount(groupId, "美元卡", "USD", new BigDecimal("2000.00"));

        Long expCatId = createCategory(bookId, "维修保养", CategoryTypeEnum.EXPENSE.getValue());
        Long incCatId = createCategory(bookId, "闲置回血", CategoryTypeEnum.INCOME.getValue());

        // 创建按次计费归物：购入原价 1000.00，初始使用 2 次
        FortuneGoodsKeeperAddCommand kCmd = new FortuneGoodsKeeperAddCommand();
        kCmd.setBookId(bookId);
        kCmd.setGoodsName("无人机");
        kCmd.setCategoryId(expCatId);
        kCmd.setPrice(new BigDecimal("1000.00"));
        kCmd.setPurchaseDate(LocalDate.now().minusDays(4));
        kCmd.setUseByTimes(Boolean.TRUE);
        kCmd.setUsageNum(2L);
        kCmd.setStatus(GoodsKeeperStatusEnum.ACTIVE.getValue());
        Long keeperId = fortuneGoodsKeeperService.add(kCmd);

        // 1. 关联一笔 CNY 已确认支出 200.00 + 一笔 USD 已确认支出 10.00 (折合 72.00 CNY) + 一笔未确认支出 500.00 (不计入)
        Long cnyExpBillId = addOrdinaryBill(bookId, cnyAccId, BillTypeEnum.EXPENSE.getValue(),
                expCatId, new BigDecimal("200.00"), true, keeperId, "电池配件");
        Long usdExpBillId = addOrdinaryBill(bookId, usdAccId, BillTypeEnum.EXPENSE.getValue(),
                expCatId, new BigDecimal("10.00"), true, keeperId, "海外滤镜");
        Long unconfirmedBillId = addOrdinaryBill(bookId, cnyAccId, BillTypeEnum.EXPENSE.getValue(),
                expCatId, new BigDecimal("500.00"), false, keeperId, "待确认保险");

        // 2. 关联一笔 CNY 已确认回血收入 72.00 -> accumulatedCost = 200 + 72 - 72 = 200.00, netTotalCost = 1200.00
        Long incBillId = addOrdinaryBill(bookId, cnyAccId, BillTypeEnum.INCOME.getValue(),
                incCatId, new BigDecimal("72.00"), true, keeperId, "航拍补贴");

        FortuneGoodsKeeperVo vo = loadSingleKeeperVo(bookId, keeperId);
        assertThat(vo.getAccumulatedCost()).isEqualByComparingTo("200.00");
        assertThat(vo.getNetTotalCost()).isEqualByComparingTo("1200.00");
        assertThat(vo.getDailyAverageCost()).isEqualByComparingTo("600.00"); // 1200 / 2
        assertThat(vo.getLinkedBillCount()).isEqualTo(3L);
        assertThat(vo.getHasLinkedIncome()).isTrue();

        FortuneGoodsKeeperStatisticsVo stats = fortuneGoodsKeeperService.getGoodsKeeperStatistics(bookId);
        assertThat(stats.getAllPrice()).isEqualByComparingTo("1200.00");
        assertThat(stats.getActivePrice()).isEqualByComparingTo("1200.00");
        assertThat(stats.getAllDailyPrice()).isEqualByComparingTo("600.00");
        assertThat(stats.getActiveDailyPrice()).isEqualByComparingTo("600.00");

        // 3. options 接口与 bills 接口校验
        List<FortuneGoodsKeeperOptionVo> options = fortuneGoodsKeeperRest.getOptions(bookId).getData();
        assertThat(options).hasSize(1);
        assertThat(options.get(0).getAccumulatedCost()).isEqualByComparingTo("200.00");
        assertThat(options.get(0).getNetTotalCost()).isEqualByComparingTo("1200.00");

        var linkedBillsPage = fortuneGoodsKeeperRest.getLinkedBills(bookId, keeperId, new FortuneBillQuery()).getData();
        assertThat(linkedBillsPage.getTotal()).isEqualTo(4L); // 含未确认但未进回收站的关联账单
        assertThat(linkedBillsPage.getRows()).allMatch(row -> "无人机".equals(row.getGoodsKeeperName()));

        // 跨账本访问 bills 必须硬拦截
        assertThatThrownBy(() -> fortuneGoodsKeeperRest.getLinkedBills(otherBookId, keeperId, new FortuneBillQuery()))
                .isInstanceOf(ApiException.class);

        // 4. 确认 unconfirmedBillId (+500) -> accumulatedCost = 700, netTotalCost = 1700; 再反确认恢复 200
        fortuneBillService.confirm(bookId, unconfirmedBillId);
        assertThat(loadSingleKeeperVo(bookId, keeperId).getAccumulatedCost()).isEqualByComparingTo("700.00");
        fortuneBillService.unConfirm(bookId, unconfirmedBillId);
        assertThat(loadSingleKeeperVo(bookId, keeperId).getAccumulatedCost()).isEqualByComparingTo("200.00");

        // 5. P3 incrementUsage 原子 +1 (usageNum: 2 -> 3)，返回 dailyAverageCost 必须为 1200 / 3 = 400.00
        FortuneGoodsKeeperUsageIncrementVo incRes = fortuneGoodsKeeperService.incrementUsage(bookId, keeperId);
        assertThat(incRes.getUsageNum()).isEqualTo(3L);
        assertThat(incRes.getDailyAverageCost()).isEqualByComparingTo("400.00");
        assertThat(fortuneGoodsKeeperService.getGoodsKeeperStatistics(bookId).getAllDailyPrice())
                .isEqualByComparingTo("400.00");

        // 6. 编辑 cnyExpBillId 清空 goodsKeeperId -> DB 真实解绑为 NULL，accumulatedCost 降为 0.00
        FortuneBillModifyCommand unbindCmd = new FortuneBillModifyCommand();
        unbindCmd.setBillId(cnyExpBillId);
        unbindCmd.setBookId(bookId);
        unbindCmd.setAccountId(cnyAccId);
        unbindCmd.setBillType(BillTypeEnum.EXPENSE.getValue());
        unbindCmd.setTitle("电池配件-解绑");
        unbindCmd.setConfirm(Boolean.TRUE);
        unbindCmd.setInclude(Boolean.TRUE);
        unbindCmd.setGoodsKeeperId(null);
        CategoryAmountDTO pair = new CategoryAmountDTO();
        pair.setCategoryId(expCatId);
        pair.setAmount(new BigDecimal("200.00"));
        unbindCmd.setCategoryAmountPair(List.of(pair));
        fortuneBillService.modify(unbindCmd);

        assertThat(loadSingleKeeperVo(bookId, keeperId).getAccumulatedCost()).isEqualByComparingTo("0.00");

        // 7. 删除 incBillId (-72) 与 usdExpBillId (+72)
        fortuneBillService.remove(bookId, incBillId);
        assertThat(loadSingleKeeperVo(bookId, keeperId).getAccumulatedCost()).isEqualByComparingTo("72.00");
        assertThat(loadSingleKeeperVo(bookId, keeperId).getHasLinkedIncome()).isFalse();
        fortuneBillService.remove(bookId, usdExpBillId);
        assertThat(loadSingleKeeperVo(bookId, keeperId).getAccumulatedCost()).isEqualByComparingTo("0.00");

        // 8. 非法类型（转账单）与跨账本关联归物必须拒绝
        FortuneBillAddCommand badTransfer = new FortuneBillAddCommand();
        badTransfer.setBookId(bookId);
        badTransfer.setAccountId(cnyAccId);
        badTransfer.setToAccountId(usdAccId);
        badTransfer.setBillType(BillTypeEnum.TRANSFER.getValue());
        badTransfer.setTitle("非法关联转账");
        badTransfer.setAmount(new BigDecimal("100.00"));
        badTransfer.setCategoryAmountPair(List.of());
        badTransfer.setGoodsKeeperId(keeperId);
        assertThatThrownBy(() -> fortuneBillService.add(badTransfer)).isInstanceOf(ApiException.class);

        Long otherCatId = createCategory(otherBookId, "副账本分类", CategoryTypeEnum.EXPENSE.getValue());
        assertThatThrownBy(() -> addOrdinaryBill(otherBookId, cnyAccId, BillTypeEnum.EXPENSE.getValue(),
                otherCatId, new BigDecimal("50.00"), true, keeperId, "跨账本越权绑定"))
                .isInstanceOf(ApiException.class);

        // 9. 删除归物时自动解绑剩余 unconfirmedBillId 的 goods_keeper_id
        fortuneGoodsKeeperService.remove(bookId, keeperId);
        FortuneBillQuery checkBillQuery = new FortuneBillQuery();
        checkBillQuery.setBookId(bookId);
        checkBillQuery.setBillIds(List.of(unconfirmedBillId));
        PageDTO<FortuneBillBo> afterKeeperRemoved = fortuneBillService.getPage(checkBillQuery);
        assertThat(afterKeeperRemoved.getRows()).hasSize(1);
        assertThat(afterKeeperRemoved.getRows().get(0).getGoodsKeeperId()).isNull();
    }

    private FortuneGoodsKeeperVo loadSingleKeeperVo(Long bookId, Long keeperId) {
        FortuneGoodsKeeperQuery q = new FortuneGoodsKeeperQuery();
        q.setBookId(bookId);
        return fortuneGoodsKeeperService.getPage(q).getRows().stream()
                .filter(v -> keeperId.equals(v.getGoodsKeeperId()))
                .findFirst().orElseThrow();
    }

    private Long createAccount(Long groupId, String name, String currency, BigDecimal balance) {
        FortuneAccountAddCommand cmd = new FortuneAccountAddCommand();
        cmd.setGroupId(groupId);
        cmd.setAccountName(name);
        cmd.setAccountType(AccountTypeEnum.CURRENT.getValue());
        cmd.setCurrencyCode(currency);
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

    private Long createCategory(Long bookId, String name, Integer type) {
        FortuneCategoryAddCommand cmd = new FortuneCategoryAddCommand();
        cmd.setBookId(bookId);
        cmd.setCategoryName(name);
        cmd.setCategoryType(type);
        cmd.setParentId(-1L);
        cmd.setEnable(Boolean.TRUE);
        return fortuneCategoryService.add(cmd).getCategoryId();
    }

    private Long addOrdinaryBill(Long bookId, Long accountId, Integer billType, Long categoryId,
                                 BigDecimal amount, boolean confirm, Long goodsKeeperId, String title) {
        FortuneBillAddCommand cmd = new FortuneBillAddCommand();
        cmd.setBookId(bookId);
        cmd.setAccountId(accountId);
        cmd.setBillType(billType);
        cmd.setTitle(title);
        cmd.setTradeTime(LocalDateTime.now().withNano(0));
        cmd.setConfirm(confirm);
        cmd.setInclude(Boolean.TRUE);
        cmd.setGoodsKeeperId(goodsKeeperId);
        CategoryAmountDTO pair = new CategoryAmountDTO();
        pair.setCategoryId(categoryId);
        pair.setAmount(amount);
        cmd.setCategoryAmountPair(List.of(pair));
        return fortuneBillService.add(cmd);
    }
}
