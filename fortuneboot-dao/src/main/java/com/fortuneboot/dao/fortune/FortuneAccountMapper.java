package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.vo.fortune.include.FortuneAssetsLiabilitiesVo;
import com.fortuneboot.domain.vo.fortune.include.FortunePieVo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

/**
 * 账户Dao
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/06/03 22:59
 */
public interface FortuneAccountMapper extends BaseMapper<FortuneAccountEntity> {

    @Update("UPDATE fortune_account SET balance = ROUND(balance + #{amount}, 4) WHERE account_id = #{accountId} AND deleted = 0")
    int addBalanceAtomic(@Param("accountId") Long accountId, @Param("amount") BigDecimal amount);

    /**
     * 双库兼容锁定账户记录，用于余额调整等强一致余额操作
     */
    @Update("UPDATE fortune_account SET account_id = account_id WHERE account_id = #{accountId} AND deleted = 0")
    int lockAccount(@Param("accountId") Long accountId);

    /**
     * 双库兼容加锁当前读（MySQL 使用 FOR UPDATE 避免 RR 快照读陈旧余额，SQLite 配合事务写锁）
     */
    FortuneAccountEntity selectByIdForUpdate(@Param("accountId") Long accountId);
}