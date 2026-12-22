package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneBalanceSnapshotEntity;
import com.fortuneboot.domain.vo.fortune.include.FortuneLineVo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 账户余额快照Mapper
 *
 * @author zhangchi118
 * @date 2026/8/4 20:08
 **/
public interface FortuneBalanceSnapshotMapper extends BaseMapper<FortuneBalanceSnapshotEntity> {

    @Delete("DELETE FROM fortune_balance_snapshot WHERE snapshot_date = #{snapshotDate}")
    void deleteBySnapshotDate(@Param("snapshotDate") LocalDate snapshotDate);

    @Delete("DELETE FROM fortune_balance_snapshot WHERE snapshot_date BETWEEN #{startDate} AND #{endDate}")
    void deleteBySnapshotDateBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Delete("""
            <script>
            DELETE FROM fortune_balance_snapshot
            WHERE snapshot_date BETWEEN #{startDate} AND #{endDate}
              AND
              <choose>
                <when test="accountIds != null and !accountIds.isEmpty()">
                  account_id IN
                  <foreach collection="accountIds" item="accountId" open="(" separator="," close=")">#{accountId}</foreach>
                </when>
                <otherwise>
                  1 = 0
                </otherwise>
              </choose>
            </script>
            """)
    void deleteByAccountIdsAndDateBetween(@Param("accountIds") List<Long> accountIds,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate);

    @Delete("""
            <script>
            DELETE FROM fortune_balance_snapshot
            WHERE snapshot_date BETWEEN #{startDate} AND #{endDate}
              AND
              <choose>
                <when test="groupIds != null and !groupIds.isEmpty()">
                  group_id IN
                  <foreach collection="groupIds" item="groupId" open="(" separator="," close=")">#{groupId}</foreach>
                </when>
                <otherwise>
                  1 = 0
                </otherwise>
              </choose>
            </script>
            """)
    void deleteByGroupIdsAndDateBetween(@Param("groupIds") List<Long> groupIds,
                                         @Param("startDate") LocalDate startDate,
                                         @Param("endDate") LocalDate endDate);

    @Delete("DELETE FROM fortune_balance_snapshot")
    void deleteAllSnapshots();

    @Delete("""
            <script>
            DELETE FROM fortune_balance_snapshot
            <where>
              <if test="excludedGroupIds != null and !excludedGroupIds.isEmpty()">
                group_id NOT IN
                <foreach collection="excludedGroupIds" item="groupId" open="(" separator="," close=")">#{groupId}</foreach>
              </if>
            </where>
            </script>
            """)
    void deleteAllSnapshotsExceptGroups(@Param("excludedGroupIds") List<Long> excludedGroupIds);

    @Select("SELECT DISTINCT group_id FROM fortune_balance_snapshot")
    List<Long> selectDistinctGroupIds();

    @Delete("""
            <script>
            DELETE FROM fortune_balance_snapshot
            WHERE
              <choose>
                <when test="groupIds != null and !groupIds.isEmpty()">
                  group_id IN
                  <foreach collection="groupIds" item="groupId" open="(" separator="," close=")">#{groupId}</foreach>
                </when>
                <otherwise>
                  1 = 0
                </otherwise>
              </choose>
            </script>
            """)
    void deleteByGroupIds(@Param("groupIds") List<Long> groupIds);

    List<FortuneLineVo> getNetAssetsTrend(@Param("groupId") Long groupId, @Param("periodType") Integer periodType);

    List<FortuneLineVo> getAccountBalanceTrend(@Param("accountId") Long accountId, @Param("periodType") Integer periodType);
}
