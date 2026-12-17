package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 用户/分组关系
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:46
 **/
public interface FortuneUserGroupRelationMapper extends BaseMapper<FortuneUserGroupRelationEntity> {

    @Update("UPDATE fortune_user_group_relation "
            + "SET default_group = CASE WHEN group_id = #{groupId} THEN 1 ELSE 0 END "
            + "WHERE user_id = #{userId} AND deleted = 0")
    int switchDefaultGroupAtomic(@Param("userId") Long userId, @Param("groupId") Long groupId);
}
