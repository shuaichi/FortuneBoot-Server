package com.fortuneboot.service.fortune;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.enums.common.UserStatusEnum;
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
import java.util.Set;
import java.util.TreeSet;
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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard financeOrderReferenceGuard;

    private static final int LOCK_STRIPES = 256;

    private final Object[] userMutationLocks = java.util.stream.IntStream.range(0, LOCK_STRIPES)
            .mapToObj(i -> new Object())
            .toArray();

    Object lockForUser(Long userId) {
        int index = Math.floorMod(Objects.hashCode(userId), LOCK_STRIPES);
        return userMutationLocks[index];
    }

    private void validateRoleType(Integer roleType) {
        if (roleType == null || RoleTypeEnum.getDescByValue(roleType) == null) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "无效的角色类型");
        }
    }

    public void add(FortuneUserGroupRelationAddCommand addCommand) {
        validateRoleType(addCommand.getRoleType());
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
        validateRoleType(inviteCommand.getRoleType());
        SysUserEntity user = userRepository.getUserByUserName(inviteCommand.getUsername());
        // 对不存在、已禁用或冻结的账号统一返回相同业务错误码，配合 Controller 层 @RateLimit 防止状态侧信道探测与批量账号枚举
        if (Objects.isNull(user) || !Objects.equals(UserStatusEnum.NORMAL.getValue(), user.getStatus())) {
            throw new ApiException(ErrorCode.Business.GROUP_USER_NON_EXIST);
        }
        // 【工程陷阱说明 / 防误报】：
        // 1. 自托管家庭/团队记账当前前后端契约（FortuneBoot-Ui / FortuneBoot-App）均为同步直接拉入分组，
        //    客户端尚未实现“待接受邀请收件箱（PENDING -> ACCEPTED）”二阶段状态机与交互页面，严禁单方面更改后端协议；
        // 2. 下方 setDefaultGroup(!Boolean.TRUE.equals(exists)) 仅在被邀请人当前没有任何分组（孤儿账号）时兜底初始化默认分组，
        //    已有默认分组的正常用户 exists == true，绝不会篡改其原有默认分组。
        synchronized (lockForUser(user.getUserId())) {
            transactionTemplate.executeWithoutResult(status -> {
                if (financeOrderReferenceGuard != null) {
                    financeOrderReferenceGuard.lockGroupScope(inviteCommand.getGroupId());
                }
                FortuneGroupEntity targetGroup = fortuneGroupRepo.getById(inviteCommand.getGroupId());
                if (targetGroup == null) {
                    throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, inviteCommand.getGroupId(), "分组");
                }
                if (!Boolean.TRUE.equals(targetGroup.getEnable())) {
                    throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                            "分组已停用，无法执行该操作：" + targetGroup.getGroupName());
                }
                FortuneUserGroupRelationModel relationModel = fortuneUserGroupRelationFactory.create();
                relationModel.setUserId(user.getUserId());
                relationModel.loadInviteCommand(inviteCommand);
                relationModel.checkRepeat(inviteCommand.getUsername());
                Boolean exists = fortuneUserGroupRelationRepo.existsByUserId(user.getUserId());
                relationModel.setDefaultGroup(!Boolean.TRUE.equals(exists));
                relationModel.insert();
                log.info("[分组成员] 邀请成员加入分组成功, groupId={}, invitedUserId={}, roleType={}, defaultGroup={}",
                        inviteCommand.getGroupId(), user.getUserId(), inviteCommand.getRoleType(),
                        relationModel.getDefaultGroup());
            });
        }
    }

    public void removeGroupUser(Long id) {
        FortuneUserGroupRelationModel relationModel = fortuneUserGroupRelationFactory.loadById(id);
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        if (Objects.equals(loginUser.getUserId(), relationModel.getUserId())) {
            throw new ApiException(ErrorCode.Business.GROUP_CANNOT_DELETE_SELF);
        }
        Long targetUserId = relationModel.getUserId();
        synchronized (lockForUser(targetUserId)) {
            FortuneUserGroupRelationEntity preCheck = fortuneUserGroupRelationRepo.getById(id);
            if (Objects.isNull(preCheck)) {
                return;
            }
            // 全局无环锁序：userLock -> groupLock（多分组严格按 groupId 升序在写事务首条 SQL 统一加行锁），
            // 既防止双 OWNER 并发互踢绕过锁外 @PreAuthorize 产生无主/零成员幽灵分组，又消除默认分组回退候选锁逆序死锁
            Set<Long> sortedGroupsToLock = new TreeSet<>();
            if (preCheck.getGroupId() != null) {
                sortedGroupsToLock.add(preCheck.getGroupId());
            }
            if (Boolean.TRUE.equals(preCheck.getDefaultGroup())) {
                fortuneUserGroupRelationRepo.getByUserId(targetUserId).stream()
                        .map(FortuneUserGroupRelationEntity::getGroupId)
                        .filter(Objects::nonNull)
                        .forEach(sortedGroupsToLock::add);
            }

            for (int attempt = 0; attempt < 2; attempt++) {
                final boolean retryOnOutOfOrder = (attempt == 0);
                final Set<Long> lockedSnapshot = new TreeSet<>(sortedGroupsToLock);
                Long retryGroupId = transactionTemplate.execute(status -> {
                    long maxLockedGroupId = Long.MIN_VALUE;
                    for (Long gid : lockedSnapshot) {
                        if (Objects.equals(gid, preCheck.getGroupId())) {
                            if (financeOrderReferenceGuard != null) {
                                financeOrderReferenceGuard.lockGroupScope(gid);
                            }
                            maxLockedGroupId = Math.max(maxLockedGroupId, gid);
                        } else if (fortuneGroupRepo.lockGroup(gid) == 1) {
                            maxLockedGroupId = Math.max(maxLockedGroupId, gid);
                        }
                    }
                    FortuneUserGroupRelationEntity latest = fortuneUserGroupRelationRepo.getById(id);
                    if (Objects.isNull(latest)) {
                        return null;
                    }
                    if (latest.getGroupId() != null && !lockedSnapshot.contains(latest.getGroupId())) {
                        if (retryOnOutOfOrder) {
                            status.setRollbackOnly();
                            return latest.getGroupId();
                        }
                        throw new ApiException(ErrorCode.Client.COMMON_REQUEST_RESUBMIT);
                    }
                    List<FortuneUserGroupRelationEntity> groupMembers =
                            fortuneUserGroupRelationRepo.getByGroupId(latest.getGroupId());
                    boolean operatorStillOwner = groupMembers.stream()
                            .anyMatch(member -> Objects.equals(loginUser.getUserId(), member.getUserId())
                                    && Objects.equals(RoleTypeEnum.OWNER.getValue(), member.getRoleType()));
                    if (!operatorStillOwner) {
                        throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
                    }
                    boolean hasRemainingOwner = groupMembers.stream()
                            .anyMatch(member -> !Objects.equals(id, member.getUserGroupRelationId())
                                    && Objects.equals(RoleTypeEnum.OWNER.getValue(), member.getRoleType()));
                    if (!hasRemainingOwner) {
                        throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION, "分组至少需要保留一名管理员");
                    }
                    boolean wasDefault = Boolean.TRUE.equals(latest.getDefaultGroup());
                    fortuneUserGroupRelationRepo.removeById(id);
                    if (wasDefault) {
                        List<FortuneUserGroupRelationEntity> remainingRelations =
                                fortuneUserGroupRelationRepo.getByUserId(targetUserId);
                        if (!remainingRelations.isEmpty()) {
                            List<Long> remainingGroupIds = remainingRelations.stream()
                                    .map(FortuneUserGroupRelationEntity::getGroupId)
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .toList();
                            if (!remainingGroupIds.isEmpty()) {
                                List<FortuneGroupEntity> enabledGroups =
                                        fortuneGroupRepo.getEnableByGroupIds(remainingGroupIds);
                                if (!enabledGroups.isEmpty()) {
                                    java.util.Set<Long> enabledGroupIdSet = enabledGroups.stream()
                                            .map(FortuneGroupEntity::getGroupId)
                                            .collect(Collectors.toSet());
                                    java.util.List<Long> orderedCandidates = new java.util.ArrayList<>();
                                    remainingRelations.stream()
                                            .filter(rel -> enabledGroupIdSet.contains(rel.getGroupId())
                                                    && Objects.equals(RoleTypeEnum.OWNER.getValue(), rel.getRoleType()))
                                            .map(FortuneUserGroupRelationEntity::getGroupId)
                                            .forEach(orderedCandidates::add);
                                    enabledGroups.stream()
                                            .map(FortuneGroupEntity::getGroupId)
                                            .filter(gid -> !orderedCandidates.contains(gid))
                                            .forEach(orderedCandidates::add);
                                    for (Long candidateGroupId : orderedCandidates) {
                                        if (!lockedSnapshot.contains(candidateGroupId)) {
                                            if (candidateGroupId <= maxLockedGroupId) {
                                                // 严禁在事务中途逆序补锁更小的 groupId（防 AB-BA 死锁）：首轮自动回滚并合并升序锁集重试
                                                if (retryOnOutOfOrder) {
                                                    status.setRollbackOnly();
                                                    return candidateGroupId;
                                                }
                                                continue;
                                            }
                                            if (fortuneGroupRepo.lockGroup(candidateGroupId) != 1) {
                                                continue;
                                            }
                                            maxLockedGroupId = candidateGroupId;
                                        }
                                        FortuneGroupEntity latestCandidate = fortuneGroupRepo.getById(candidateGroupId);
                                        if (latestCandidate == null || !Boolean.TRUE.equals(latestCandidate.getEnable())) {
                                            continue;
                                        }
                                        fortuneUserGroupRelationRepo.switchDefaultGroupAtomic(targetUserId, candidateGroupId);
                                        log.info("[分组成员] 被移除成员原默认分组已自动回退切换, targetUserId={}, removedGroupId={}, fallbackGroupId={}",
                                                targetUserId, latest.getGroupId(), candidateGroupId);
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    log.info("[分组成员] 移除分组成员成功, operatorUserId={}, relationId={}, groupId={}, removedUserId={}, wasDefault={}",
                            loginUser.getUserId(), id, latest.getGroupId(), targetUserId, wasDefault);
                    return null;
                });
                if (retryGroupId == null) {
                    break;
                }
                sortedGroupsToLock.add(retryGroupId);
            }
        }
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
        // 全局无环锁序：userLock -> groupLock，与 FortuneGroupService.disable/modify/remove 严格互斥，
        // 避免 MySQL RR 下无锁快照读绕过分组停用/删除检查导致用户默认分组被停用或并发删除置空
        synchronized (lockForUser(loginUser.getUserId())) {
            transactionTemplate.executeWithoutResult(status -> {
                if (financeOrderReferenceGuard != null) {
                    financeOrderReferenceGuard.lockGroupScope(groupId);
                }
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
