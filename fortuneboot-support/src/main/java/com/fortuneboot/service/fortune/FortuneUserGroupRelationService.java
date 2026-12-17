package com.fortuneboot.service.fortune;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneUserGroupRelationInviteCommand;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.domain.vo.fortune.FortuneUserGroupRelationVo;
import com.fortuneboot.factory.fortune.factory.FortuneUserGroupRelationFactory;
import com.fortuneboot.factory.fortune.model.FortuneUserGroupRelationModel;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户/分组关系
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/11 23:32
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneUserGroupRelationService {

    private final FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    private final FortuneUserGroupRelationFactory fortuneUserGroupRelationFactory;

    private final SysUserRepo userRepository;

    private final FortuneGroupRepo fortuneGroupRepo;

    private final org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    private static final int LOCK_STRIPES = 256;

    private final Object[] userMutationLocks = java.util.stream.IntStream.range(0, LOCK_STRIPES)
            .mapToObj(i -> new Object())
            .toArray();

    private Object lockForUser(Long userId) {
        int index = Math.floorMod(Objects.hashCode(userId), LOCK_STRIPES);
        return userMutationLocks[index];
    }

    public void add(FortuneUserGroupRelationAddCommand addCommand) {
        synchronized (lockForUser(addCommand.getUserId())) {
            transactionTemplate.executeWithoutResult(status -> {
                FortuneUserGroupRelationModel relationModel = fortuneUserGroupRelationFactory.create();
                relationModel.loadAddCommand(addCommand);
                relationModel.checkRepeat(addCommand.getUserId());
                Boolean exists = fortuneUserGroupRelationRepo.existsByUserId(addCommand.getUserId());
                // 如果不存在分组，则将本分组设置为默认分组
                relationModel.setDefaultGroup(!exists);
                relationModel.insert();
            });
        }
    }

    public void inviteUser(FortuneUserGroupRelationInviteCommand inviteCommand) {
        SysUserEntity user = userRepository.getUserByUserName(inviteCommand.getUsername());
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.Business.GROUP_USER_NON_EXIST);
        }
        synchronized (lockForUser(user.getUserId())) {
            transactionTemplate.executeWithoutResult(status -> {
                FortuneUserGroupRelationModel relationModel = fortuneUserGroupRelationFactory.create();
                relationModel.setUserId(user.getUserId());
                relationModel.loadInviteCommand(inviteCommand);
                relationModel.checkRepeat(inviteCommand.getUsername());
                relationModel.insert();
            });
        }
    }

    public void removeGroupUser(Long id) {
        FortuneUserGroupRelationModel relationModel = fortuneUserGroupRelationFactory.loadById(id);
        if (relationModel.getDefaultGroup()) {
            throw new ApiException(ErrorCode.Business.GROUP_CANNOT_DELETE_DEFAULT_GROUP);
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        if (Objects.equals(loginUser.getUserId(), relationModel.getUserId())) {
            throw new ApiException(ErrorCode.Business.GROUP_CANNOT_DELETE_SELF);
        }
        relationModel.deleteById();
    }

    public List<FortuneUserGroupRelationVo> getGroupUser(Long groupId) {
        List<FortuneUserGroupRelationEntity> userGroupList = fortuneUserGroupRelationRepo.getByGroupId(groupId);
        if (userGroupList.isEmpty()) {
            return List.of();
        }
        List<Long> userIds = userGroupList.stream().map(FortuneUserGroupRelationEntity::getUserId).toList();
        List<SysUserEntity> userEntityList = userRepository.listByIds(userIds);
        Map<Long, SysUserEntity> userEntityMap = userEntityList.stream().collect(Collectors.toMap(SysUserEntity::getUserId, Function.identity()));
        return userGroupList.stream()
                .filter(item -> userEntityMap.containsKey(item.getUserId()))
                .map(item -> {
                    SysUserEntity user = userEntityMap.get(item.getUserId());
                    FortuneUserGroupRelationVo userGroup = BeanUtil.copyProperties(item, FortuneUserGroupRelationVo.class);
                    userGroup.setUsername(user.getUsername());
                    userGroup.setNickname(user.getNickname());
                    userGroup.setRoleTypeDesc(RoleTypeEnum.getDescByValue(userGroup.getRoleType()));
                    return userGroup;
                }).toList();
    }

    public void setDefaultGroup(Long groupId) {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        synchronized (lockForUser(loginUser.getUserId())) {
            transactionTemplate.executeWithoutResult(status -> {
                List<FortuneUserGroupRelationEntity> groupRelationList = fortuneUserGroupRelationRepo.getByUserId(loginUser.getUserId());
                boolean memberOfTarget = groupRelationList.stream()
                        .anyMatch(relation -> Objects.equals(groupId, relation.getGroupId()));
                if (!memberOfTarget) {
                    throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, groupId, "分组");
                }
                FortuneGroupEntity groupEntity = fortuneGroupRepo.getById(groupId);
                if (groupEntity == null || !Boolean.TRUE.equals(groupEntity.getEnable())) {
                    throw new ApiException(ErrorCode.Business.GROUP_CANNOT_SET_UNABLE_GROUP_DEFAULT);
                }
                fortuneUserGroupRelationRepo.switchDefaultGroupAtomic(loginUser.getUserId(), groupId);
            });
        }
    }

    public Long getDefaultGroupId() {
        SystemLoginUser user = AuthenticationUtils.getSystemLoginUser();
        FortuneUserGroupRelationEntity entity = fortuneUserGroupRelationRepo.getDefaultGroupByUser(user.getUserId());
        return Objects.isNull(entity)?null:entity.getGroupId();
    }
}
