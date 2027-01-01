package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.vo.fortune.include.*;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/**
 * 账单流水Mapper
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/3 23:27
 **/
public interface FortuneBillMapper extends BaseMapper<FortuneBillEntity> {

    /**
     * 双库兼容（MySQL 行锁 / SQLite 写锁）锁定账单记录，避免并发 modify/remove/confirm 导致余额漂移
     */
    @Update("UPDATE fortune_bill SET bill_id = bill_id WHERE bill_id = #{billId} AND deleted = 0")
    int lockBill(@Param("billId") Long billId);

    /**
     * 双库兼容加锁当前读（MySQL 使用 FOR UPDATE 避免 RR 快照读陈旧账单状态）
     */
    FortuneBillEntity selectByIdForUpdate(@Param("billId") Long billId);

    /**
     * 绕过 @TableLogic 逻辑删除过滤读取原账单三态生命周期（M0-S7：ACTIVE / RECYCLED / DELETED）
     */
    @Select("SELECT bill_id, recycle_bin, deleted FROM fortune_bill WHERE bill_id = #{billId}")
    FortuneBillEntity selectLifecycleByIdIncludeDeleted(@Param("billId") Long billId);

    @Select("""
            SELECT * FROM fortune_bill
            WHERE book_id = #{bookId}
              AND refund_of_bill_id = #{originBillId}
              AND bill_type = 13
              AND recycle_bin = 0
              AND deleted = 0
            ORDER BY trade_time DESC, bill_id DESC
            """)
    List<FortuneBillEntity> listActiveRefundsByOriginBillId(@Param("bookId") Long bookId,
                                                            @Param("originBillId") Long originBillId);

    @Select("""
            SELECT COUNT(1) FROM fortune_bill
            WHERE book_id = #{bookId}
              AND refund_of_bill_id = #{originBillId}
              AND bill_type = 13
              AND recycle_bin = 0
              AND deleted = 0
            """)
    int countActiveRefundsByOriginBillId(@Param("bookId") Long bookId,
                                         @Param("originBillId") Long originBillId);

    @Update("""
            UPDATE fortune_bill
            SET refunded_amount = #{refundedAmount}
            WHERE book_id = #{bookId}
              AND bill_id = #{billId}
              AND deleted = 0
            """)
    int updateRefundedAmount(@Param("bookId") Long bookId,
                             @Param("billId") Long billId,
                             @Param("refundedAmount") BigDecimal refundedAmount);

    /**
     * 快速探测账本是否存在未填充本币金额的有效流水（M0-S4：利用 idx_fortune_bill_book_amount_id 复合索引判断金额排序全序资格）
     */
    @Select("""
            SELECT CASE WHEN EXISTS (
                SELECT 1 FROM fortune_bill
                WHERE book_id = #{bookId} AND deleted = 0 AND book_converted_amount IS NULL
            ) THEN 1 ELSE 0 END
            """)
    int existsNullBookConvertedAmount(@Param("bookId") Long bookId);

    /**
     * 快速探测账本是否存在未填充 trade_time 的有效流水（M0-S4：利用 idx_fortune_bill_book_time_id 复合索引判断时间排序全序资格）
     */
    @Select("""
            SELECT CASE WHEN EXISTS (
                SELECT 1 FROM fortune_bill
                WHERE book_id = #{bookId} AND deleted = 0 AND trade_time IS NULL
            ) THEN 1 ELSE 0 END
            """)
    int existsNullTradeTime(@Param("bookId") Long bookId);

    /**
     * 【工程约束 / 防误报】M0-S4 KEYSET 总数查询与游标切片分离：
     * 基于不含游标切片谓词的基础筛选 Wrapper 统计满足筛选条件的去重流水总数，避免翻至尾页空切片时 total 归零。
     */
    @Select("""
            SELECT COUNT(DISTINCT bill.bill_id)
            FROM fortune_bill AS bill
            LEFT JOIN fortune_category_relation AS fcr ON bill.bill_id = fcr.bill_id AND fcr.deleted = 0
            LEFT JOIN fortune_tag_relation AS ftr ON bill.bill_id = ftr.bill_id AND ftr.deleted = 0
            LEFT JOIN fortune_member_relation AS fmr ON bill.bill_id = fmr.bill_id AND fmr.deleted = 0
            ${ew.customSqlSegment}
            """)
    Long countDistinctBills(@Param(Constants.WRAPPER) Wrapper<FortuneBillEntity> wrapper);

    @Select("select count(*) from fortune_bill where order_id = #{orderId}")
    int countByOrderIdIncludeDeleted(@Param("orderId") Long orderId);

    @Select("select * from fortune_bill where book_id = #{bookId} order by bill_id")
    List<FortuneBillEntity> listByBookIdIncludeDeleted(@Param("bookId") Long bookId);

    @Select("select * from fortune_bill where book_id = #{bookId} and deleted = 0 and order_id is not null order by bill_id")
    List<FortuneBillEntity> listActiveOrderBillsByBookId(@Param("bookId") Long bookId);

    @Select("""
            select count(*) from fortune_bill
            where account_id = #{accountId} or to_account_id = #{accountId}
            """)
    int countAccountReferencesIncludeDeleted(@Param("accountId") Long accountId);

    @Select("select count(*) from fortune_bill where payee_id = #{payeeId}")
    int countPayeeReferencesIncludeDeleted(@Param("payeeId") Long payeeId);

    @Select("""
            <script>
            select distinct order_id from fortune_bill
            where
            <choose>
              <when test="orderIds != null and !orderIds.isEmpty()">
                order_id in
                <foreach collection="orderIds" item="orderId" open="(" separator="," close=")">
                    #{orderId}
                </foreach>
              </when>
              <otherwise>
                1 = 0
              </otherwise>
            </choose>
            </script>
            """)
    List<Long> listOrderIdsWithAnyBillIncludeDeleted(@Param("orderIds") Collection<Long> orderIds);

    @Select("""
            SELECT\n
                bill.*\n
            FROM fortune_bill AS bill\n
            LEFT JOIN fortune_category_relation AS fcr ON bill.bill_id = fcr.bill_id AND fcr.deleted = 0\n
            LEFT JOIN fortune_tag_relation AS ftr ON bill.bill_id = ftr.bill_id AND ftr.deleted = 0\n
            LEFT JOIN fortune_member_relation AS fmr ON bill.bill_id = fmr.bill_id AND fmr.deleted = 0\n
             ${ew.customSqlSegment}
            """)
    IPage<FortuneBillEntity> getPage(Page<FortuneBillEntity> page, @Param(Constants.WRAPPER) Wrapper<FortuneBillEntity> wrapper);

    /**
     * 【工程约束 / 防误报】M0-S5 跨币种统计防降级回退守卫 + v1.9.3 红字冲销口径：
     * 1. 有效退款单（bill_type = 13, confirm = 1）作为支出的负向红字冲减项抵扣净支出，总收入绝不包含 bill_type = 13；
     * 2. 跨币种缺汇率的隔离流水严格返回 NULL，避免原币金额混入账本本位币汇总。
     */
    @Select("""
            SELECT\s
                COALESCE(SUM(t.expense), 0) AS expense,
                COALESCE(SUM(t.income), 0) AS income,
                COALESCE(SUM(t.income), 0) - COALESCE(SUM(t.expense), 0) AS surplus
            FROM (
                SELECT\s
                    bill.bill_id,
                    MAX(CASE
                        WHEN bill.bill_type = 1 THEN (
                            CASE
                                WHEN bill.book_converted_amount IS NOT NULL THEN bill.book_converted_amount
                                WHEN bill.account_id IS NULL THEN bill.amount
                                WHEN EXISTS (
                                    SELECT 1
                                    FROM fortune_account fa_fx
                                    INNER JOIN fortune_book fb_fx ON fb_fx.book_id = bill.book_id
                                    WHERE fa_fx.account_id = bill.account_id
                                      AND UPPER(TRIM(fa_fx.currency_code)) = UPPER(TRIM(fb_fx.default_currency))
                                ) THEN bill.amount
                                ELSE NULL
                            END
                        )
                        WHEN bill.bill_type = 13 AND bill.confirm = 1 THEN -(
                            CASE
                                WHEN bill.book_converted_amount IS NOT NULL THEN bill.book_converted_amount
                                WHEN bill.account_id IS NULL THEN bill.amount
                                WHEN EXISTS (
                                    SELECT 1
                                    FROM fortune_account fa_fx
                                    INNER JOIN fortune_book fb_fx ON fb_fx.book_id = bill.book_id
                                    WHERE fa_fx.account_id = bill.account_id
                                      AND UPPER(TRIM(fa_fx.currency_code)) = UPPER(TRIM(fb_fx.default_currency))
                                ) THEN bill.amount
                                ELSE NULL
                            END
                        )
                        ELSE 0
                    END) AS expense,
                    MAX(CASE WHEN bill.bill_type = 2 THEN (
                        CASE
                            WHEN bill.book_converted_amount IS NOT NULL THEN bill.book_converted_amount
                            WHEN bill.account_id IS NULL THEN bill.amount
                            WHEN EXISTS (
                                SELECT 1
                                FROM fortune_account fa_fx
                                INNER JOIN fortune_book fb_fx ON fb_fx.book_id = bill.book_id
                                WHERE fa_fx.account_id = bill.account_id
                                  AND UPPER(TRIM(fa_fx.currency_code)) = UPPER(TRIM(fb_fx.default_currency))
                            ) THEN bill.amount
                            ELSE NULL
                        END
                    ) ELSE 0 END) AS income
                FROM fortune_bill AS bill
                LEFT JOIN fortune_category_relation AS fcr ON bill.bill_id = fcr.bill_id AND fcr.deleted = 0
                LEFT JOIN fortune_tag_relation AS ftr ON bill.bill_id = ftr.bill_id AND ftr.deleted = 0
                LEFT JOIN fortune_member_relation AS fmr ON bill.bill_id = fmr.bill_id AND fmr.deleted = 0
                ${ew.customSqlSegment}
            ) AS t
            """)
    BillStatisticsVo getBillStatistics(@Param(Constants.WRAPPER) Wrapper<FortuneBillEntity> wrapper);

    List<FortuneLineVo> getBillTrends(@Param("billTrendsQuery") BillTrendsQuery billTrendsQuery);

    List<FortunePieVo> getCategoryInclude(@Param("billType") Integer billType, @Param("query") CategoryIncludeQuery query);

    List<FortuneBarVo> getTagInclude(@Param("billType") Integer billType, @Param("query") TagIncludeQuery query);

    List<FortunePieVo> getPayeeInclude(@Param("billType") Integer billType, @Param("query") PayeeIncludeQuery query);

    List<FortuneLineVo> getDateInclude(@Param("query") BillIncludeQuery query);

    List<FortuneBarVo> getMemberInclude(@Param("query") BillIncludeQuery query);

    List<BillCompareVo> getBillCompare(@Param("query") BillCompareQuery query);

    List<IncomeExpenseCalendarItemVo> getIncomeExpenseCalendar(@Param("query") IncomeExpenseCalendarQuery query);

    List<FortuneBarVo> getBillRank(@Param("query") BillRankQuery query);

    List<HeatmapVo> getCalendarHeatmap(@Param("query") CalendarHeatmapQuery query);

    List<AccountIncludeVo> getAccountInclude(@Param("query") BillIncludeQuery query);

    List<BillTypeDistributionVo> getBillTypeDistribution(@Param("query") BillIncludeQuery query);

    java.math.BigDecimal getMaxSingleExpense(@Param("query") BillIncludeQuery query);

    Integer countUnconfirmedBills(@Param("query") BillIncludeQuery query);

    BillStatisticsVo getBillStatisticsByIncludeQuery(@Param("query") BillIncludeQuery query);
}
