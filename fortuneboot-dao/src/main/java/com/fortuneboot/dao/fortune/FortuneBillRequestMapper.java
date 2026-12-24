package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBillRequestEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 普通流水请求幂等收据 Mapper（M0-S7）
 */
public interface FortuneBillRequestMapper extends BaseMapper<FortuneBillRequestEntity> {

    @Select("""
            SELECT *
            FROM fortune_bill_request
            WHERE book_id = #{bookId}
              AND user_id = #{userId}
              AND request_id = #{requestId}
            LIMIT 1
            """)
    FortuneBillRequestEntity findByKey(@Param("bookId") Long bookId,
                                       @Param("userId") Long userId,
                                       @Param("requestId") String requestId);

    @Delete("""
            DELETE FROM fortune_bill_request
            WHERE book_id = #{bookId}
              AND user_id = #{userId}
              AND request_id = #{requestId}
              AND expires_at <= #{now}
            """)
    int deleteExpiredByKey(@Param("bookId") Long bookId,
                           @Param("userId") Long userId,
                           @Param("requestId") String requestId,
                           @Param("now") LocalDateTime now);

    /**
     * 【工程约束 / 防误报】双库零方言隐患的两步小批量清理第 1 步：
     * 先按 idx_fortune_bill_request_expires 升序查询最多 limit 条过期主键，再按主键集合 IN 批量删除，
     * 避免 SQLite 默认不支持 DELETE ... ORDER BY ... LIMIT 语法导致的跨库方言失败。
     */
    @Select("""
            SELECT id
            FROM fortune_bill_request
            WHERE expires_at <= #{now}
            ORDER BY expires_at ASC
            LIMIT #{limit}
            """)
    List<Long> selectExpiredIds(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Delete("""
            <script>
            DELETE FROM fortune_bill_request
            WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">
                #{id}
            </foreach>
            </script>
            """)
    int deleteByIdsInBatch(@Param("ids") Collection<Long> ids);
}
