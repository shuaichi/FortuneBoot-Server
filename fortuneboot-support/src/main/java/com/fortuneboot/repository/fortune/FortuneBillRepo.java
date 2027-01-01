package com.fortuneboot.repository.fortune;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderEntryQuery;
import com.fortuneboot.domain.vo.fortune.include.*;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/**
 * 账单流水Repository
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/06/03 23:29
 */
public interface FortuneBillRepo extends IService<FortuneBillEntity> {

    IPage<FortuneBillEntity> getPage(Page<FortuneBillEntity> page, LambdaQueryWrapper<FortuneBillEntity> wrapper);

    Long countDistinctBills(LambdaQueryWrapper<FortuneBillEntity> filterOnlyWrapper);

    FortuneBillEntity selectLifecycleByIdIncludeDeleted(Long billId);

    boolean existsNullBookConvertedAmount(Long bookId);

    boolean existsNullTradeTime(Long bookId);

    List<FortuneBillEntity> getByBookId(Long bookId);

    List<FortuneBillEntity> getByBookIds(List<Long> bookIds);

    Boolean existByPayeeId(Long payeeId);

    Boolean existByAccount(Long accountId);

    BillStatisticsVo getBillStatistics(FortuneBillQuery query);

    List<FortuneLineVo> getExpenseTrends(BillTrendsQuery billTrendsQuery);

    List<FortuneLineVo> getIncomeTrends(BillTrendsQuery billTrendsQuery);

    List<FortunePieVo> getCategoryInclude(CategoryTypeEnum typeEnum, CategoryIncludeQuery query);

    List<FortuneBarVo> getTagInclude(CategoryTypeEnum typeEnum, TagIncludeQuery query);

    List<FortunePieVo> getPayeeInclude(CategoryTypeEnum categoryTypeEnum, PayeeIncludeQuery query);

    Boolean existByOrderId(Long orderId);

    List<FortuneBillEntity> listByBookIdIncludeDeleted(Long bookId);

    List<FortuneBillEntity> listActiveOrderBillsByBookId(Long bookId);

    boolean existAnyAccountReferenceIncludeDeleted(Long accountId);

    boolean existAnyPayeeReferenceIncludeDeleted(Long payeeId);

    Boolean existAnyByOrderIdIncludeDeleted(Long orderId);

    List<Long> listOrderIdsWithAnyBillIncludeDeleted(List<Long> orderIds);

    List<FortuneBillEntity> getByOrderId(Long orderId);

    Page<FortuneBillEntity> pageByEntryQuery(FinanceOrderEntryQuery query);

    List<FortuneBillEntity> listByOrderIds(Collection<Long> orderIds);

    List<FortuneLineVo> getDateInclude(BillIncludeQuery query);

    List<FortuneBarVo> getMemberInclude(BillIncludeQuery query);

    List<BillCompareVo> getBillCompare(BillCompareQuery query);

    List<IncomeExpenseCalendarItemVo> getIncomeExpenseCalendar(IncomeExpenseCalendarQuery query);

    List<FortuneBarVo> getBillRank(BillRankQuery query);

    List<HeatmapVo> getCalendarHeatmap(CalendarHeatmapQuery query);

    List<AccountIncludeVo> getAccountInclude(BillIncludeQuery query);

    List<BillTypeDistributionVo> getBillTypeDistribution(BillIncludeQuery query);

    java.math.BigDecimal getMaxSingleExpense(BillIncludeQuery query);

    Integer countUnconfirmedBills(BillIncludeQuery query);

    BillStatisticsVo getBillStatisticsByIncludeQuery(BillIncludeQuery query);

    boolean compareAndSetConfirm(Long bookId, Long billId, boolean expectedConfirm, boolean targetConfirm);

    int lockBill(Long billId);

    FortuneBillEntity selectByIdForUpdate(Long billId);

    List<FortuneBillEntity> listActiveRefundsByOriginBillId(Long bookId, Long originBillId);

    int countActiveRefundsByOriginBillId(Long bookId, Long originBillId);

    int updateRefundedAmount(Long bookId, Long billId, BigDecimal refundedAmount);
}
