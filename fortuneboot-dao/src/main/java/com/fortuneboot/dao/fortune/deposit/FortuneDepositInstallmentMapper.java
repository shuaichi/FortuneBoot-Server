package com.fortuneboot.dao.fortune.deposit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositInstallmentEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface FortuneDepositInstallmentMapper extends BaseMapper<FortuneDepositInstallmentEntity> {

    @Update("""
            UPDATE fortune_deposit_installment
            SET status = #{targetStatus},
                confirm_date = #{confirmDate},
                interest_bill_id = #{interestBillId},
                principal_bill_id = #{principalBillId}
            WHERE installment_id = #{installmentId}
              AND deposit_id = #{depositId}
              AND book_id = #{bookId}
              AND status = #{expectedStatus}
              AND deleted = 0
            """)
    int casConfirmInstallment(@Param("bookId") Long bookId,
                              @Param("depositId") Long depositId,
                              @Param("installmentId") Long installmentId,
                              @Param("expectedStatus") Integer expectedStatus,
                              @Param("targetStatus") Integer targetStatus,
                              @Param("confirmDate") LocalDateTime confirmDate,
                              @Param("interestBillId") Long interestBillId,
                              @Param("principalBillId") Long principalBillId);

    @Update("""
            UPDATE fortune_deposit_installment
            SET status = #{targetStatus},
                confirm_date = NULL,
                interest_bill_id = NULL,
                principal_bill_id = NULL
            WHERE installment_id = #{installmentId}
              AND deposit_id = #{depositId}
              AND book_id = #{bookId}
              AND status = #{expectedStatus}
              AND deleted = 0
            """)
    int casResetInstallmentToPending(@Param("bookId") Long bookId,
                                     @Param("depositId") Long depositId,
                                     @Param("installmentId") Long installmentId,
                                     @Param("expectedStatus") Integer expectedStatus,
                                     @Param("targetStatus") Integer targetStatus);

    @Delete("DELETE FROM fortune_deposit_installment WHERE deposit_id = #{depositId}")
    int phyDeleteByDepositId(@Param("depositId") Long depositId);
}
