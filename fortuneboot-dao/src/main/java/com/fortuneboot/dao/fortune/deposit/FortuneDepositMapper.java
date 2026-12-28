package com.fortuneboot.dao.fortune.deposit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

public interface FortuneDepositMapper extends BaseMapper<FortuneDepositEntity> {

    @Select("SELECT * FROM fortune_deposit WHERE book_id = #{bookId} AND request_id = #{requestId} LIMIT 1")
    FortuneDepositEntity selectByBookAndRequestIdIncludeDeleted(@Param("bookId") Long bookId,
                                                                @Param("requestId") String requestId);

    @Select("SELECT COUNT(1) FROM fortune_deposit WHERE book_id = #{bookId}")
    int countAnyByBookIdIncludeDeleted(@Param("bookId") Long bookId);

    @Select("""
            <script>
            SELECT COUNT(1) FROM fortune_deposit
            WHERE
            <choose>
                <when test="bookIds != null and !bookIds.isEmpty()">
                    book_id IN
                    <foreach collection="bookIds" item="bookId" open="(" separator="," close=")">
                        #{bookId}
                    </foreach>
                </when>
                <otherwise>
                    1 = 0
                </otherwise>
            </choose>
            </script>
            """)
    int countAnyByBookIdsIncludeDeleted(@Param("bookIds") Collection<Long> bookIds);

    @Select("""
            SELECT COUNT(1) FROM fortune_deposit
            WHERE group_id = #{groupId}
              AND (bank_account_id = #{accountId} OR account_id = #{accountId})
            """)
    int countAccountReferencesIncludeDeleted(@Param("groupId") Long groupId,
                                             @Param("accountId") Long accountId);

    @Update("""
            UPDATE fortune_deposit
            SET status = #{targetStatus}
            WHERE deposit_id = #{depositId}
              AND book_id = #{bookId}
              AND status = #{expectedStatus}
              AND deleted = 0
            """)
    int casUpdateStatus(@Param("bookId") Long bookId,
                        @Param("depositId") Long depositId,
                        @Param("expectedStatus") Integer expectedStatus,
                        @Param("targetStatus") Integer targetStatus);

    @Update("""
            UPDATE fortune_deposit
            SET status = #{targetStatus},
                early_withdraw_date = #{withdrawDate},
                early_withdraw_rate = #{demandRate},
                early_interest = #{earlyInterest},
                recovered_interest = #{recoveredInterest},
                early_principal_bill_id = #{principalBillId},
                early_interest_bill_id = #{interestBillId}
            WHERE deposit_id = #{depositId}
              AND book_id = #{bookId}
              AND status = #{expectedStatus}
              AND deleted = 0
            """)
    int casMarkEarlyWithdrawn(@Param("bookId") Long bookId,
                              @Param("depositId") Long depositId,
                              @Param("expectedStatus") Integer expectedStatus,
                              @Param("targetStatus") Integer targetStatus,
                              @Param("withdrawDate") LocalDate withdrawDate,
                              @Param("demandRate") BigDecimal demandRate,
                              @Param("earlyInterest") BigDecimal earlyInterest,
                              @Param("recoveredInterest") BigDecimal recoveredInterest,
                              @Param("principalBillId") Long principalBillId,
                              @Param("interestBillId") Long interestBillId);
}
