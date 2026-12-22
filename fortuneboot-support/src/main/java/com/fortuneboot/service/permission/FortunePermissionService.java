package com.fortuneboot.service.permission;

import cn.hutool.core.util.ObjectUtil;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.domain.entity.fortune.FortuneAccountEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.fortune.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;

/**
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/9 17:27
 **/
@Service("fortune")
@RequiredArgsConstructor
public class FortunePermissionService {

    private final FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    private final FortuneBookRepo fortuneBookRepo;

    private final FortuneBillRepo fortuneBillRepo;

    private final FortuneAccountRepo fortuneAccountRepo;

    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    /**
     * 验证是否是登录用户
     *
     * @param userId 用户id
     * @return 用户是否是登录用户
     */
    public Boolean has(Long userId) {
        if (userId == null || userId <= 0) {
            return Boolean.FALSE;
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        return loginUser != null && ObjectUtil.equals(loginUser.getUserId(), userId);
    }

    public Boolean groupVisitorPermission(Long groupId) {
        if (groupId == null || groupId <= 0) {
            return Boolean.FALSE;
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        List<FortuneUserGroupRelationEntity> userGroupRelation = fortuneUserGroupRelationRepo.getByGroupId(groupId);
        // 未根据分组id查到分组关系，说明没有权限
        if (CollectionUtils.isEmpty(userGroupRelation)) {
            return Boolean.FALSE;
        }
        for (FortuneUserGroupRelationEntity userGroupRelationEntity : userGroupRelation) {
            // 遍历分组关系，如果查到，说明有权限
            if (loginUser.getUserId().equals(userGroupRelationEntity.getUserId())) {
                return Boolean.TRUE;
            }
        }
        // 遍历未查到，说明没有权限
        return Boolean.FALSE;
    }

    public Boolean groupOwnerPermission(@NotNull(message = "分组不能为空") @Positive(message = "分组必须是正数") Long groupId) {
        if (groupId == null || groupId <= 0) {
            return Boolean.FALSE;
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        List<FortuneUserGroupRelationEntity> userGroupRelation = fortuneUserGroupRelationRepo.getByGroupId(groupId);
        // 未根据分组id查到分组关系，说明没有权限
        if (CollectionUtils.isEmpty(userGroupRelation)) {
            return Boolean.FALSE;
        }
        for (FortuneUserGroupRelationEntity userGroupRelationEntity : userGroupRelation) {
            // 遍历分组关系，如果查到，说明有权限
            if (ObjectUtil.equals(loginUser.getUserId(), userGroupRelationEntity.getUserId())
                    && ObjectUtil.equal(userGroupRelationEntity.getRoleType(), RoleTypeEnum.OWNER.getValue())) {
                return Boolean.TRUE;
            }
        }
        // 遍历未查到，说明没有权限
        return Boolean.FALSE;
    }

    public Boolean groupActorPermission(@NotNull(message = "分组不能为空") @Positive(message = "分组必须是正数") Long groupId) {
        if (groupId == null || groupId <= 0) {
            return Boolean.FALSE;
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        List<FortuneUserGroupRelationEntity> userGroupRelation = fortuneUserGroupRelationRepo.getByGroupId(groupId);
        // 未根据分组id查到分组关系，说明没有权限
        if (CollectionUtils.isEmpty(userGroupRelation)) {
            return Boolean.FALSE;
        }
        for (FortuneUserGroupRelationEntity userGroupRelationEntity : userGroupRelation) {
            // 遍历分组关系，如果查到，说明有权限
            if (ObjectUtil.equals(loginUser.getUserId(), userGroupRelationEntity.getUserId())
                    && (ObjectUtil.equal(userGroupRelationEntity.getRoleType(), RoleTypeEnum.OWNER.getValue())
                    || Objects.equals(userGroupRelationEntity.getRoleType(), RoleTypeEnum.ACTOR.getValue()))) {
                return Boolean.TRUE;
            }
        }
        // 遍历未查到，说明没有权限
        return Boolean.FALSE;
    }

    public Boolean groupOwnerPermissionByRelationId(Long relationId) {
        if (relationId == null || relationId <= 0) {
            return Boolean.FALSE;
        }
        FortuneUserGroupRelationEntity userGroupRelation = fortuneUserGroupRelationRepo.getById(relationId);
        if (Objects.isNull(userGroupRelation)) {
            return Boolean.FALSE;
        }
        return this.groupOwnerPermission(userGroupRelation.getGroupId());
    }

    public Boolean bookOwnerPermission(@NotNull(message = "账本不能为空") @Positive(message = "账本必须是正数") Long bookId) {
        if (bookId == null || bookId <= 0) {
            return Boolean.FALSE;
        }
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        // 未查找账本，则说明没权限
        if (ObjectUtil.isEmpty(book)) {
            return Boolean.FALSE;
        }
        return this.groupOwnerPermission(book.getGroupId());
    }

    public Boolean bookActorPermission(@NotNull(message = "账本不能为空") @Positive(message = "账本必须是正数") Long bookId) {
        if (bookId == null || bookId <= 0) {
            return Boolean.FALSE;
        }
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        // 未查找账本，则说明没权限
        if (ObjectUtil.isEmpty(book)) {
            return Boolean.FALSE;
        }
        return this.groupActorPermission(book.getGroupId());
    }

    public Boolean bookVisitorPermission(@NotNull(message = "账本不能为空") @Positive(message = "账本必须是正数") Long bookId) {
        if (bookId == null || bookId <= 0) {
            return Boolean.FALSE;
        }
        FortuneBookEntity book = fortuneBookRepo.getById(bookId);
        // 未查找账本，则说明没权限
        if (ObjectUtil.isEmpty(book)) {
            return Boolean.FALSE;
        }
        return this.groupVisitorPermission(book.getGroupId());
    }

    public Boolean billVisitorPermission(@NotNull(message = "账单不能为空") @Positive(message = "账单必须是正数") Long billId) {
        if (billId == null || billId <= 0) {
            return Boolean.FALSE;
        }
        FortuneBillEntity billEntity = fortuneBillRepo.getById(billId);
        if (ObjectUtil.isEmpty(billEntity)) {
            return Boolean.FALSE;
        }
        return this.bookVisitorPermission(billEntity.getBookId());
    }

    public Boolean accountVisitorPermission(@NotNull(message = "账户不能为空") @Positive(message = "账户必须是正数") Long accountId) {
        if (accountId == null || accountId <= 0) {
            return Boolean.FALSE;
        }
        FortuneAccountEntity account = fortuneAccountRepo.getById(accountId);
        if (ObjectUtil.isEmpty(account)) {
            return Boolean.FALSE;
        }
        return this.groupVisitorPermission(account.getGroupId());
    }

    public Boolean goodsKeeperVisitorPermission(@NotNull(message = "物品不能为空") @Positive(message = "物品ID必须是正数") Long keeperId) {
        if (keeperId == null || keeperId <= 0) {
            return Boolean.FALSE;
        }
        FortuneGoodsKeeperEntity keeper = fortuneGoodsKeeperRepo.getById(keeperId);
        if (ObjectUtil.isEmpty(keeper)) {
            return Boolean.FALSE;
        }
        return this.bookVisitorPermission(keeper.getBookId());
    }
}
