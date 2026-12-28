package com.fortuneboot.dao.fortune.deposit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.deposit.FortuneDepositExtraEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface FortuneDepositExtraMapper extends BaseMapper<FortuneDepositExtraEntity> {

    @Select("SELECT COUNT(1) FROM fortune_deposit_extra WHERE account_id = #{accountId}")
    int countAccountReferencesIncludeDeleted(@Param("accountId") Long accountId);
}
