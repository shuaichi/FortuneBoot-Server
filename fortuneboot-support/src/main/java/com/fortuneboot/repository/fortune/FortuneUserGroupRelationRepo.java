package com.fortuneboot.repository.fortune;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;

import java.util.List;

/**
 * 用户/分组关系
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:47
 **/
public interface FortuneUserGroupRelationRepo extends IService<FortuneUserGroupRelationEntity> {

    /**
     * 通过分组ID查询
     *
     * @param groupId
     * @return
     */
    List<FortuneUserGroupRelationEntity> getByGroupId(Long groupId);

    /**
     * 通过分组ID删除
     *
     * @param groupId
     */
    void removeByGroupId(Long groupId);

    /**
     * 通过用户ID查询
     *
     * @param
     * @return
     */
    List<FortuneUserGroupRelationEntity> getByUserId();

    /**
     * 通过指定用户ID查询
     *
     * @param userId
     * @return
     */
    List<FortuneUserGroupRelationEntity> getByUserId(Long userId);

    /**
     * 根据分组id和用户id查询
     *
     * @param groupId
     * @param userId
     * @return
     */
    FortuneUserGroupRelationEntity getByGroupAndUser(Long groupId, Long userId);

    /**
     * 根据用户id查询是否存在分组
     *
     * @param userId
     * @return
     */
    Boolean existsByUserId(Long userId);

    /**
     * 根据用户id查询默认分组
     *
     * @param userId
     * @return
     */
    FortuneUserGroupRelationEntity getDefaultGroupByUser(Long userId);

    /**
     * 根据分组ID查询把这个分组设置为默认分组的人
     *
     * @param groupId
     * @return
     */
    List<FortuneUserGroupRelationEntity> getDefaultGroupByGroupId(Long groupId);

    void switchDefaultGroupAtomic(Long userId, Long groupId);
}
