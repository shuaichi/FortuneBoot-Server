package com.fortuneboot.repository.fortune.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fortuneboot.common.enums.fortune.CategoryTypeEnum;
import com.fortuneboot.common.utils.mybatis.WrapperUtil;
import com.fortuneboot.dao.fortune.FortuneBillMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderEntryQuery;
import com.fortuneboot.domain.query.fortune.order.FinanceOrderPageUtil;
import com.fortuneboot.domain.vo.fortune.include.*;
import com.fortuneboot.repository.fortune.FortuneBillRepo;
import lombok.AllArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/3 23:30
 **/
@Service
@AllArgsConstructor
public class FortuneBillRepoImpl extends ServiceImpl<FortuneBillMapper, FortuneBillEntity> implements FortuneBillRepo {

    private final FortuneBillMapper fortuneBillMapper;

    private static List<Long> sanitizeIds(Collection<Long> rawIds) {
        if (CollectionUtils.isEmpty(rawIds)) {
            return List.of();
        }
        return rawIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    @Override
    public IPage<FortuneBillEntity> getPage(Page<FortuneBillEntity> page, LambdaQueryWrapper<FortuneBillEntity> wrapper) {
        return fortuneBillMapper.getPage(page, wrapper);
    }

    @Override
    public Long countDistinctBills(LambdaQueryWrapper<FortuneBillEntity> filterOnlyWrapper) {
        return fortuneBillMapper.countDistinctBills(filterOnlyWrapper);
    }

    @Override
    public FortuneBillEntity selectLifecycleByIdIncludeDeleted(Long billId) {
        if (billId == null) {
            return null;
        }
        return fortuneBillMapper.selectLifecycleByIdIncludeDeleted(billId);
    }

    @Override
    public boolean existsNullBookConvertedAmount(Long bookId) {
        if (bookId == null) {
            return false;
        }
        return fortuneBillMapper.existsNullBookConvertedAmount(bookId) > 0;
    }

    @Override
    public boolean existsNullTradeTime(Long bookId) {
        if (bookId == null) {
            return false;
        }
        return fortuneBillMapper.existsNullTradeTime(bookId) > 0;
    }

    @Override
    public List<FortuneBillEntity> getByBookId(Long bookId) {
        LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        queryWrapper.eq(FortuneBillEntity::getBookId, bookId);
        return this.list(queryWrapper);
    }

    @Override
    public List<FortuneBillEntity> getByBookIds(List<Long> bookIds) {
        List<Long> cleanBookIds = sanitizeIds(bookIds);
        if (cleanBookIds.isEmpty()) {
            return List.of();
        }
        List<FortuneBillEntity> result = new ArrayList<>();
        for (int start = 0; start < cleanBookIds.size(); start += 500) {
            List<Long> chunk = cleanBookIds.subList(start, Math.min(start + 500, cleanBookIds.size()));
            LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
            queryWrapper.in(FortuneBillEntity::getBookId, chunk);
            result.addAll(this.list(queryWrapper));
        }
        return result;
    }

    @Override
    public Boolean existByPayeeId(Long payeeId) {
        LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        queryWrapper.eq(FortuneBillEntity::getPayeeId, payeeId);
        return this.exists(queryWrapper);
    }

    @Override
    public Boolean existByAccount(Long accountId) {
        LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        queryWrapper.eq(FortuneBillEntity::getAccountId, accountId)
                .or().eq(FortuneBillEntity::getToAccountId, accountId);
        return this.exists(queryWrapper);
    }

    @Override
    public BillStatisticsVo getBillStatistics(FortuneBillQuery query) {
        return fortuneBillMapper.getBillStatistics(query.addQueryCondition());
    }

    @Override
    public List<FortuneLineVo> getExpenseTrends(BillTrendsQuery billTrendsQuery) {
        return fortuneBillMapper.getBillTrends(billTrendsQuery);
    }

    @Override
    public List<FortuneLineVo> getIncomeTrends(BillTrendsQuery billTrendsQuery) {
        return fortuneBillMapper.getBillTrends(billTrendsQuery);
    }

    @Override
    public List<FortunePieVo> getCategoryInclude(CategoryTypeEnum typeEnum, CategoryIncludeQuery query) {
        return fortuneBillMapper.getCategoryInclude(typeEnum.getValue(), query);
    }

    @Override
    public List<FortuneBarVo> getTagInclude(CategoryTypeEnum typeEnum, TagIncludeQuery query) {
        return fortuneBillMapper.getTagInclude(typeEnum.getValue(), query);
    }

    @Override
    public List<FortunePieVo> getPayeeInclude(CategoryTypeEnum categoryTypeEnum, PayeeIncludeQuery query) {
        return fortuneBillMapper.getPayeeInclude(typeEnumValue(categoryTypeEnum), query);
    }

    private Integer typeEnumValue(CategoryTypeEnum categoryTypeEnum) {
        return categoryTypeEnum.getValue();
    }

    @Override
    public Boolean existByOrderId(Long orderId) {
        LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        queryWrapper.eq(FortuneBillEntity::getOrderId, orderId);
        return this.exists(queryWrapper);
    }

    @Override
    public List<FortuneBillEntity> listByBookIdIncludeDeleted(Long bookId) {
        return fortuneBillMapper.listByBookIdIncludeDeleted(bookId);
    }

    @Override
    public List<FortuneBillEntity> listActiveOrderBillsByBookId(Long bookId) {
        return fortuneBillMapper.listActiveOrderBillsByBookId(bookId);
    }

    @Override
    public boolean existAnyAccountReferenceIncludeDeleted(Long accountId) {
        return fortuneBillMapper.countAccountReferencesIncludeDeleted(accountId) > 0;
    }

    @Override
    public boolean existAnyPayeeReferenceIncludeDeleted(Long payeeId) {
        return fortuneBillMapper.countPayeeReferencesIncludeDeleted(payeeId) > 0;
    }

    @Override
    public Boolean existAnyByOrderIdIncludeDeleted(Long orderId) {
        return fortuneBillMapper.countByOrderIdIncludeDeleted(orderId) > 0;
    }

    @Override
    public List<Long> listOrderIdsWithAnyBillIncludeDeleted(List<Long> orderIds) {
        List<Long> cleanOrderIds = sanitizeIds(orderIds);
        if (cleanOrderIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> matched = new LinkedHashSet<>();
        for (int start = 0; start < cleanOrderIds.size(); start += 500) {
            List<Long> chunk = cleanOrderIds.subList(start, Math.min(start + 500, cleanOrderIds.size()));
            List<Long> chunkResult = fortuneBillMapper.listOrderIdsWithAnyBillIncludeDeleted(chunk);
            if (CollectionUtils.isNotEmpty(chunkResult)) {
                matched.addAll(chunkResult);
            }
        }
        return new ArrayList<>(matched);
    }

    @Override
    public List<FortuneBillEntity> getByOrderId(Long orderId) {
        LambdaQueryWrapper<FortuneBillEntity> queryWrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        queryWrapper.eq(FortuneBillEntity::getOrderId, orderId);
        return this.list(queryWrapper);
    }

    @Override
    public Page<FortuneBillEntity> pageByEntryQuery(FinanceOrderEntryQuery query) {
        LambdaQueryWrapper<FortuneBillEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
        wrapper.eq(FortuneBillEntity::getOrderId, query.getOrderId())
                .eq(Objects.nonNull(query.getBillId()), FortuneBillEntity::getBillId, query.getBillId());
        FinanceOrderEntryQuery.EntryStatus entryStatus = query.getEntryStatus();
        if (entryStatus == FinanceOrderEntryQuery.EntryStatus.ACTIVE) {
            wrapper.eq(FortuneBillEntity::getRecycleBin, false);
        } else if (entryStatus == FinanceOrderEntryQuery.EntryStatus.VOIDED) {
            wrapper.eq(FortuneBillEntity::getRecycleBin, true);
        }
        wrapper.orderByDesc(FortuneBillEntity::getTradeTime)
                .orderByDesc(FortuneBillEntity::getBillId);
        return this.page(new Page<>(FinanceOrderPageUtil.pageNum(query.getPageNum()),
                FinanceOrderPageUtil.pageSize(query.getPageSize())), wrapper);
    }

    @Override
    public List<FortuneBillEntity> listByOrderIds(Collection<Long> orderIds) {
        List<Long> idList = sanitizeIds(orderIds);
        if (idList.isEmpty()) {
            return List.of();
        }
        List<FortuneBillEntity> result = new ArrayList<>();
        for (int start = 0; start < idList.size(); start += 500) {
            List<Long> chunk = idList.subList(start, Math.min(start + 500, idList.size()));
            LambdaQueryWrapper<FortuneBillEntity> wrapper = WrapperUtil.getLambdaQueryWrapper(FortuneBillEntity.class);
            wrapper.in(FortuneBillEntity::getOrderId, chunk);
            result.addAll(this.list(wrapper));
        }
        return result;
    }

    @Override
    public List<FortuneLineVo> getDateInclude(BillIncludeQuery query) {
        return fortuneBillMapper.getDateInclude(query);
    }

    @Override
    public List<FortuneBarVo> getMemberInclude(BillIncludeQuery query) {
        return fortuneBillMapper.getMemberInclude(query);
    }

    @Override
    public List<BillCompareVo> getBillCompare(BillCompareQuery query) {
        return fortuneBillMapper.getBillCompare(query);
    }

    @Override
    public List<IncomeExpenseCalendarItemVo> getIncomeExpenseCalendar(IncomeExpenseCalendarQuery query) {
        return fortuneBillMapper.getIncomeExpenseCalendar(query);
    }

    @Override
    public List<FortuneBarVo> getBillRank(BillRankQuery query) {
        return fortuneBillMapper.getBillRank(query);
    }

    @Override
    public List<HeatmapVo> getCalendarHeatmap(CalendarHeatmapQuery query) {
        return fortuneBillMapper.getCalendarHeatmap(query);
    }

    @Override
    public List<AccountIncludeVo> getAccountInclude(BillIncludeQuery query) {
        return fortuneBillMapper.getAccountInclude(query);
    }

    @Override
    public List<BillTypeDistributionVo> getBillTypeDistribution(BillIncludeQuery query) {
        return fortuneBillMapper.getBillTypeDistribution(query);
    }

    @Override
    public java.math.BigDecimal getMaxSingleExpense(BillIncludeQuery query) {
        return fortuneBillMapper.getMaxSingleExpense(query);
    }

    @Override
    public Integer countUnconfirmedBills(BillIncludeQuery query) {
        return fortuneBillMapper.countUnconfirmedBills(query);
    }

    @Override
    public BillStatisticsVo getBillStatisticsByIncludeQuery(BillIncludeQuery query) {
        return fortuneBillMapper.getBillStatisticsByIncludeQuery(query);
    }

    @Override
    public boolean compareAndSetConfirm(Long bookId, Long billId, boolean expectedConfirm, boolean targetConfirm) {
        LambdaUpdateWrapper<FortuneBillEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(FortuneBillEntity::getBookId, bookId)
                .eq(FortuneBillEntity::getBillId, billId)
                .eq(FortuneBillEntity::getConfirm, expectedConfirm)
                .set(FortuneBillEntity::getConfirm, targetConfirm);
        return this.update(wrapper);
    }

    @Override
    public int lockBill(Long billId) {
        return fortuneBillMapper.lockBill(billId);
    }

    @Override
    public FortuneBillEntity selectByIdForUpdate(Long billId) {
        return fortuneBillMapper.selectByIdForUpdate(billId);
    }

    @Override
    public List<FortuneBillEntity> listActiveRefundsByOriginBillId(Long bookId, Long originBillId) {
        if (bookId == null || originBillId == null) {
            return List.of();
        }
        return fortuneBillMapper.listActiveRefundsByOriginBillId(bookId, originBillId);
    }

    @Override
    public int countActiveRefundsByOriginBillId(Long bookId, Long originBillId) {
        if (bookId == null || originBillId == null) {
            return 0;
        }
        return fortuneBillMapper.countActiveRefundsByOriginBillId(bookId, originBillId);
    }

    @Override
    public int updateRefundedAmount(Long bookId, Long billId, BigDecimal refundedAmount) {
        if (bookId == null || billId == null) {
            return 0;
        }
        return fortuneBillMapper.updateRefundedAmount(bookId, billId, refundedAmount != null ? refundedAmount : BigDecimal.ZERO);
    }
}
