package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 账本
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/4 23:12
 **/
public interface FortuneBookMapper extends BaseMapper<FortuneBookEntity> {

    /**
     * 同事务原子递增账本流水单调修订水位（M0-S4）
     */
    @Update("UPDATE fortune_book SET bill_revision = COALESCE(bill_revision, 0) + 1 WHERE book_id = #{bookId}")
    int incrementBillRevision(@Param("bookId") Long bookId);

    /**
     * 读取账本当前流水单调修订水位（M0-S4）
     */
    @Select("SELECT COALESCE(bill_revision, 0) FROM fortune_book WHERE book_id = #{bookId}")
    Long selectBillRevision(@Param("bookId") Long bookId);
}
