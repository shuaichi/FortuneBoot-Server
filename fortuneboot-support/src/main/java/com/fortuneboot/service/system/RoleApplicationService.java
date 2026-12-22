package com.fortuneboot.service.system;

import cn.hutool.core.collection.CollUtil;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.factory.system.factory.RoleModelFactory;
import com.fortuneboot.factory.system.model.RoleModel;
import com.fortuneboot.repository.system.SysMenuRepo;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.domain.command.system.AddRoleCommand;
import com.fortuneboot.domain.command.system.UpdateDataScopeCommand;
import com.fortuneboot.domain.command.system.UpdateRoleCommand;
import com.fortuneboot.domain.command.system.UpdateStatusCommand;
import com.fortuneboot.domain.dto.RoleDTO;
import com.fortuneboot.domain.query.system.AllocatedRoleQuery;
import com.fortuneboot.domain.query.system.RoleQuery;
import com.fortuneboot.domain.query.system.UnallocatedRoleQuery;
import com.fortuneboot.domain.dto.user.UserDTO;
import com.fortuneboot.factory.system.model.UserModel;
import com.fortuneboot.factory.system.factory.UserModelFactory;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.repository.system.SysUserRepo;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author valarchie
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleApplicationService {

    private final RoleModelFactory roleModelFactory;

    private final UserModelFactory userModelFactory;

    private final SysRoleRepo roleRepository;

    private final SysUserRepo userRepository;

    private final SysMenuRepo menuRepository;

    private final CacheService cacheService;


    public PageDTO<RoleDTO> getRoleList(RoleQuery query) {
        Page<SysRoleEntity> page = roleRepository.page(query.toPage(), query.toQueryWrapper());
        List<RoleDTO> records = page.getRecords().stream().map(RoleDTO::new).collect(Collectors.toList());
        return new PageDTO<>(records, page.getTotal());
    }

    public RoleDTO getRoleInfo(Long roleId) {
        SysRoleEntity byId = roleRepository.getById(roleId);
        RoleDTO roleDTO = new RoleDTO(byId);
        roleDTO.setSelectedMenuList(menuRepository.getMenuIdsByRoleId(roleId));
        return roleDTO;
    }


    private void checkMenuPrivilegeCeiling(List<Long> menuIds) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (current.isAdmin() || CollUtil.isEmpty(menuIds)) {
            return;
        }
        Set<Long> callerMenuIds = current.getRoleInfo() == null ? Set.of() : current.getRoleInfo().getMenuIds();
        boolean exceeds = menuIds.stream().anyMatch(id -> !callerMenuIds.contains(id));
        if (exceeds) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
    }

    private void checkCanModifyTargetRole(RoleModel roleModel) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (current.isAdmin()) {
            return;
        }
        if (Boolean.TRUE.equals(roleModel.getIsAdmin())) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
        if (current.getRoleInfo() != null && Objects.equals(current.getRoleInfo().getRoleId(), roleModel.getRoleId())) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
        // 校验目标角色当前的 DataScope 与菜单权限不高于当前操作者，防止低权限管理员停用/削权/删除高权限角色
        this.checkDataScopeCeiling(roleModel.getDataScope());
        List<Long> existingMenuIds = roleRepository.getMenuListByRoleId(roleModel.getRoleId()).stream()
                .map(com.fortuneboot.domain.entity.system.SysMenuEntity::getMenuId)
                .toList();
        this.checkMenuPrivilegeCeiling(existingMenuIds);
    }

    private void checkDataScopeCeiling(Integer targetDataScope) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (current.isAdmin() || targetDataScope == null) {
            return;
        }
        DataScopeEnum callerScope = current.getRoleInfo() == null ? DataScopeEnum.ONLY_SELF : current.getRoleInfo().getDataScope();
        if (callerScope != DataScopeEnum.ALL && Objects.equals(targetDataScope, DataScopeEnum.ALL.getValue())) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
    }

    private void checkDataScopeCeiling(String targetDataScope) {
        if (targetDataScope == null || targetDataScope.isBlank()) {
            return;
        }
        try {
            this.checkDataScopeCeiling(Integer.valueOf(targetDataScope.trim()));
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
    }

    private void checkAllowRegisterPrivilege(Boolean allowRegister) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (!current.isAdmin() && Boolean.TRUE.equals(allowRegister)) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void addRole(AddRoleCommand addCommand) {
        this.checkMenuPrivilegeCeiling(addCommand.getMenuIds());
        this.checkDataScopeCeiling(addCommand.getDataScope());
        this.checkAllowRegisterPrivilege(addCommand.getAllowRegister());
        RoleModel roleModel = roleModelFactory.create();
        roleModel.loadAddCommand(addCommand);
        roleModel.setIsAdmin(Boolean.FALSE);

        roleModel.checkRoleNameUnique();
        roleModel.checkRoleKeyUnique();

        roleModel.insert();
        CacheCenter.roleCache.delete(roleModel.getRoleId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRoleByBulk(List<Long> roleIds) {
        if (roleIds != null) {
            for (Long roleId : roleIds) {
                RoleModel roleModel = roleModelFactory.loadById(roleId);
                this.checkCanModifyTargetRole(roleModel);

                roleModel.checkRoleCanBeDelete();

                roleModel.deleteById();
                CacheCenter.roleCache.delete(roleModel.getRoleId());
            }
        }
    }


    @Transactional(rollbackFor = Exception.class)
    public void updateRole(UpdateRoleCommand updateCommand) {
        RoleModel roleModel = roleModelFactory.loadById(updateCommand.getRoleId());
        this.checkCanModifyTargetRole(roleModel);
        this.checkMenuPrivilegeCeiling(updateCommand.getMenuIds());
        this.checkDataScopeCeiling(updateCommand.getDataScope());
        this.checkAllowRegisterPrivilege(updateCommand.getAllowRegister());
        roleModel.loadUpdateCommand(updateCommand);

        roleModel.checkRoleKeyUnique();
        roleModel.checkRoleNameUnique();

        roleModel.updateById();
        // 显式写回可空 remark，避免 MyBatis-Plus updateById 默认 NOT_NULL 策略无法清空角色备注
        roleRepository.update(null, Wrappers.<SysRoleEntity>lambdaUpdate()
                .eq(SysRoleEntity::getRoleId, roleModel.getRoleId())
                .set(SysRoleEntity::getRemark, updateCommand.getRemark()));
        CacheCenter.roleCache.delete(updateCommand.getRoleId());
        // 角色权限变更，踢出所有使用该角色的用户会话
        invalidateLoginCacheByRoleId(updateCommand.getRoleId());
    }

    public void updateStatus(UpdateStatusCommand command) {
        RoleModel roleModel = roleModelFactory.loadById(command.getRoleId());
        this.checkCanModifyTargetRole(roleModel);

        // 定向更新 status，避免 RoleModel.updateById() 在 menuIds 为空时清空 sys_role_menu
        roleRepository.update(null, new LambdaUpdateWrapper<SysRoleEntity>()
                .eq(SysRoleEntity::getRoleId, command.getRoleId())
                .set(SysRoleEntity::getStatus, command.getStatus()));
        CacheCenter.roleCache.delete(command.getRoleId());
        // 角色状态变更（禁用），踢出所有使用该角色的用户会话
        invalidateLoginCacheByRoleId(command.getRoleId());
    }

    public void updateDataScope(UpdateDataScopeCommand command) {
        RoleModel roleModel = roleModelFactory.loadById(command.getRoleId());
        this.checkCanModifyTargetRole(roleModel);
        this.checkDataScopeCeiling(command.getDataScope());

        // 定向更新 dataScope，避免 RoleModel.updateById() 清空 sys_role_menu
        roleRepository.update(null, new LambdaUpdateWrapper<SysRoleEntity>()
                .eq(SysRoleEntity::getRoleId, command.getRoleId())
                .set(SysRoleEntity::getDataScope, command.getDataScope()));
        CacheCenter.roleCache.delete(command.getRoleId());
        // 数据范围变更，踢出所有使用该角色的用户会话
        invalidateLoginCacheByRoleId(command.getRoleId());
    }


    public PageDTO<UserDTO> getAllocatedUserList(AllocatedRoleQuery query) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (!current.isAdmin() && (current.getRoleInfo() == null
                || current.getRoleInfo().getDataScope() == DataScopeEnum.ONLY_SELF)) {
            query.setUserId(current.getUserId());
        }
        Page<SysUserEntity> page = userRepository.getUserListByRole(query);
        List<UserDTO> dtoList = page.getRecords().stream().map(UserDTO::new).collect(Collectors.toList());
        return new PageDTO<>(dtoList, page.getTotal());
    }

    public PageDTO<UserDTO> getUnallocatedUserList(UnallocatedRoleQuery query) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (!current.isAdmin() && (current.getRoleInfo() == null
                || current.getRoleInfo().getDataScope() == DataScopeEnum.ONLY_SELF)) {
            query.setUserId(current.getUserId());
        }
        Page<SysUserEntity> page = userRepository.getUserListByRole(query);
        List<UserDTO> dtoList = page.getRecords().stream().map(UserDTO::new).collect(Collectors.toList());
        return new PageDTO<>(dtoList, page.getTotal());
    }

    private void checkTargetUserRoleCeiling(UserModel targetUser) {
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        if (current.isAdmin() || targetUser.getRoleId() == null) {
            return;
        }
        SysRoleEntity existingRole = roleRepository.getById(targetUser.getRoleId());
        if (existingRole == null) {
            return;
        }
        if (Boolean.TRUE.equals(existingRole.getIsAdmin())) {
            throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
        }
        this.checkDataScopeCeiling(existingRole.getDataScope());
        List<Long> existingMenuIds = roleRepository.getMenuListByRoleId(existingRole.getRoleId()).stream()
                .map(com.fortuneboot.domain.entity.system.SysMenuEntity::getMenuId)
                .toList();
        this.checkMenuPrivilegeCeiling(existingMenuIds);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRoleOfUserByBulk(List<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return;
        }
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();

        for (Long userId : userIds) {
            UserModel target = userModelFactory.loadById(userId);
            if (Boolean.TRUE.equals(target.getIsAdmin()) && !current.isAdmin()) {
                throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
            }
            this.checkTargetUserRoleCeiling(target);
            LambdaUpdateWrapper<SysUserEntity> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.set(SysUserEntity::getRoleId, null)
                    .set(SysUserEntity::getIsAdmin, Boolean.FALSE)
                    .eq(SysUserEntity::getUserId, userId);

            userRepository.update(updateWrapper);

            CacheCenter.userCache.delete(userId);
            // 用户角色被移除，踢出其登录会话
            cacheService.removeLoginUserByUserId(userId);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void addRoleOfUserByBulk(Long roleId, List<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return;
        }
        SystemLoginUser current = AuthenticationUtils.getSystemLoginUser();
        RoleModel roleModel = roleModelFactory.loadById(roleId);
        roleModel.checkRoleAvailable();
        if (Boolean.TRUE.equals(roleModel.getIsAdmin()) && !current.isAdmin()) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
        if (!current.isAdmin()) {
            this.checkDataScopeCeiling(roleModel.getDataScope());
            List<Long> targetMenuIds = roleRepository.getMenuListByRoleId(roleId).stream()
                    .map(com.fortuneboot.domain.entity.system.SysMenuEntity::getMenuId)
                    .toList();
            this.checkMenuPrivilegeCeiling(targetMenuIds);
        }

        for (Long userId : userIds) {
            if (!current.isAdmin() && Objects.equals(current.getUserId(), userId)) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
            UserModel user = userModelFactory.loadById(userId);
            if (Boolean.TRUE.equals(user.getIsAdmin()) && !current.isAdmin()) {
                throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
            }
            this.checkTargetUserRoleCeiling(user);
            user.setRoleId(roleId);
            user.setIsAdmin(Boolean.TRUE.equals(roleModel.getIsAdmin()));
            user.updateById();

            CacheCenter.userCache.delete(userId);
            // 用户角色变更，踢出其旧的登录会话，下次登录将使用新角色权限
            cacheService.removeLoginUserByUserId(userId);
        }
    }

    /**
     * 查找指定角色的所有用户，批量使其登录会话失效
     */
    private void invalidateLoginCacheByRoleId(Long roleId) {
        List<Long> userIds = userRepository.list(
                Wrappers.<SysUserEntity>lambdaQuery()
                        .select(SysUserEntity::getUserId)
                        .eq(SysUserEntity::getRoleId, roleId)
        ).stream().map(SysUserEntity::getUserId).collect(Collectors.toList());

        if (!userIds.isEmpty()) {
            cacheService.removeLoginUsersByUserIds(userIds);
        }
        log.info("[角色管理] 角色权限/状态/数据范围变更已同步清理在线会话, roleId={}, evictedUserCount={}",
                roleId, userIds.size());
    }

}
