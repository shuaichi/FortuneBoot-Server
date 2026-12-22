package com.fortuneboot.service.system;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.enums.fortune.RoleTypeEnum;
import com.fortuneboot.common.enums.common.TrueFalseEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.user.DeleteAccountCommand;
import com.fortuneboot.domain.entity.fortune.FortuneUserGroupRelationEntity;
import com.fortuneboot.domain.event.UserRegisteredEvent;
import com.fortuneboot.factory.system.factory.UserModelFactory;
import com.fortuneboot.factory.system.model.UserModel;
import com.fortuneboot.repository.fortune.FortuneUserGroupRelationRepo;
import com.fortuneboot.service.fortune.FortuneGroupService;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.repository.system.SysRoleRepo;
import com.fortuneboot.service.cache.CacheCenter;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.domain.common.command.BulkOperationCommand;
import com.fortuneboot.domain.common.dto.CurrentLoginUserDTO;
import com.fortuneboot.domain.dto.RoleDTO;
import com.fortuneboot.domain.command.user.AddUserCommand;
import com.fortuneboot.domain.command.user.ChangeStatusCommand;
import com.fortuneboot.domain.command.user.ResetPasswordCommand;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.command.user.UpdateUserAvatarCommand;
import com.fortuneboot.domain.command.user.UpdateUserCommand;
import com.fortuneboot.domain.command.user.UpdateUserPasswordCommand;
import com.fortuneboot.domain.entity.system.SearchUserDO;
import com.fortuneboot.domain.dto.user.UserDTO;
import com.fortuneboot.domain.dto.user.UserDetailDTO;
import com.fortuneboot.domain.dto.user.UserProfileDTO;
import com.fortuneboot.domain.query.system.SearchUserQuery;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.infrastructure.user.web.DataScopeEnum;
import com.fortuneboot.domain.entity.system.SysMenuEntity;
import java.util.Set;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.domain.entity.system.SysRoleEntity;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.repository.system.SysUserRepo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * @author valarchie
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserApplicationService {

    private final SysUserRepo userRepository;

    private final SysRoleRepo roleRepository;


    private final UserModelFactory userModelFactory;

    private final SysConfigRepo sysConfigRepo;

    private final ApplicationEventPublisher eventPublisher;

    private final CacheService cacheService;

    private final FortuneUserGroupRelationRepo fortuneUserGroupRelationRepo;

    private final FortuneGroupService fortuneGroupService;

    private final LoginService loginService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.service.fortune.order.FinanceOrderReferenceGuard financeOrderReferenceGuard;

    public PageDTO<UserDTO> getUserList(SearchUserQuery<SearchUserDO> query) {
        SystemLoginUser current = this.getCurrentLoginUserOrNull();
        if (current != null && !current.isAdmin() && current.getRoleInfo() != null
                && DataScopeEnum.ONLY_SELF.equals(current.getRoleInfo().getDataScope())) {
            query.setUserId(current.getUserId());
        }
        Page<SearchUserDO> userPage = userRepository.getUserList(query);
        List<UserDTO> userDTOList = userPage.getRecords().stream().map(UserDTO::new).collect(Collectors.toList());
        return new PageDTO<>(userDTOList, userPage.getTotal());
    }

    public UserProfileDTO getUserProfile(Long userId) {

        SysUserEntity userEntity = userRepository.getById(userId);
        SysRoleEntity roleEntity = userRepository.getRoleOfUser(userId);

        return new UserProfileDTO(userEntity, roleEntity);
    }


    /**
     * 获取当前登录用户信息
     *
     * @return 当前登录用户信息
     */
    public CurrentLoginUserDTO getLoginUserInfo(SystemLoginUser loginUser) {
        CurrentLoginUserDTO permissionDTO = new CurrentLoginUserDTO();

        permissionDTO.setUserInfo(new UserDTO(CacheCenter.userCache.getObjectById(loginUser.getUserId())));
        permissionDTO.setRoleKey(loginUser.getRoleInfo().getRoleKey());
        permissionDTO.setPermissions(loginUser.getRoleInfo().getMenuPermissions());

        return permissionDTO;
    }


    @Transactional(rollbackFor = Exception.class)
    public void updateUserProfile(UpdateProfileCommand command) {
        UserModel userModel = userModelFactory.loadById(command.getUserId());
        userModel.loadUpdateProfileCommand(command);

        userModel.checkPhoneNumberIsUnique();
        userModel.checkEmailIsUnique();

        userModel.updateById();
        // 【工程陷阱说明 / 防误报】：SysUserEntity 必须维持默认 FieldStrategy.NOT_NULL，以保护 LoginService.recordLoginInfo()
        // 及改密/改状态等局部 ActiveRecord updateById 不误清空其它列；此处通过 LambdaUpdateWrapper 显式同步个人资料可空字段。
        userRepository.update(null, Wrappers.<SysUserEntity>lambdaUpdate()
                .eq(SysUserEntity::getUserId, userModel.getUserId())
                .set(SysUserEntity::getEmail, command.getEmail())
                .set(SysUserEntity::getPhoneNumber, command.getPhoneNumber())
                .set(SysUserEntity::getSex, command.getSex()));

        if (CacheCenter.userCache != null) {
            CacheCenter.userCache.delete(userModel.getUserId());
        }
    }

    /**
     * 当前登录用户自助注销账号
     * 1. 校验密码 防止误操作或共用设备上的恶意注销
     * 2. 清理分组关系: 仅剩本人时删除整个分组 否则移除本人关系并将 OWNER 移交给其他成员
     * 3. 匿名化个人信息并逻辑删除用户
     * 4. 清理用户缓存和全部登录会话
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteAccountBySelf(SystemLoginUser loginUser, DeleteAccountCommand command) {
        UserModel userModel = userModelFactory.loadById(loginUser.getUserId());

        // 客户端与登录一致使用 RSA 加密传输密码 服务端解密后再校验
        String rawPassword;
        try {
            rawPassword = loginService.decryptPassword(command.getPassword());
        } catch (Exception e) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "密码RSA解密失败");
        }
        if (StrUtil.isBlank(rawPassword)) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "密码不能为空");
        }
        userModel.checkPassword(rawPassword);
        userModel.checkSelfDeletionAllowed();

        cleanupUserGroups(loginUser.getUserId());

        userModel.anonymizeForDeletion();
        userModel.updateById();
        userModel.deleteById();

        if (CacheCenter.userCache != null) {
            CacheCenter.userCache.delete(loginUser.getUserId());
        }
        cacheService.removeLoginUserByUserId(loginUser.getUserId());
        log.info("[用户管理] 用户自助注销完成并已清理个人数据与会话, userId={}", loginUser.getUserId());
    }

    private void cleanupUserGroups(Long userId) {
        List<FortuneUserGroupRelationEntity> relations = fortuneUserGroupRelationRepo.getByUserId(userId);
        if (relations == null || relations.isEmpty()) {
            return;
        }
        // 多分组清理必须严格按 groupId 去重升序加排他锁，彻底消除共享多分组用户并发注销时的 InnoDB 行锁环路死锁
        List<Long> sortedGroupIds = relations.stream()
                .map(FortuneUserGroupRelationEntity::getGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();

        for (Long groupId : sortedGroupIds) {
            // 先按分组获取排他行锁再重读最新成员列表，防止共享分组最后两名成员并发注销时产生无主幽灵分组及残留定时任务
            if (financeOrderReferenceGuard != null) {
                financeOrderReferenceGuard.lockGroupScope(groupId);
            }
            List<FortuneUserGroupRelationEntity> members = fortuneUserGroupRelationRepo.getByGroupId(groupId);
            if (members == null || members.isEmpty()) {
                continue;
            }
            FortuneUserGroupRelationEntity currentMember = members.stream()
                    .filter(member -> Objects.equals(userId, member.getUserId()))
                    .findFirst()
                    .orElse(null);
            if (currentMember == null) {
                continue;
            }

            boolean soleMember = members.size() == 1;
            if (soleMember) {
                // 仅本人使用的分组 直接删除分组及其账本、账户、单据等关联数据
                log.info("[用户管理] 清理用户独有分组及级联账本/账户/单据, userId={}, groupId={}",
                        userId, groupId);
                fortuneGroupService.removeForAccountDeletion(groupId);
                continue;
            }

            // 必须基于加锁后重读的 currentMember.getRoleType() 判断（防止原 OWNER 并发退出刚将本人晋升为唯一 OWNER 后，旧快照漏判导致分组零 OWNER）
            boolean isOwnerLeaving = Objects.equals(RoleTypeEnum.OWNER.getValue(), currentMember.getRoleType());
            boolean hasOtherOwner = members.stream()
                    .anyMatch(member -> !Objects.equals(userId, member.getUserId())
                            && Objects.equals(RoleTypeEnum.OWNER.getValue(), member.getRoleType()));
            if (isOwnerLeaving && !hasOtherOwner) {
                members.stream()
                        .filter(member -> !Objects.equals(userId, member.getUserId()))
                        .findFirst()
                        .ifPresent(member -> {
                            member.setRoleType(RoleTypeEnum.OWNER.getValue());
                            fortuneUserGroupRelationRepo.updateById(member);
                            log.info("[用户管理] 共享分组唯一管理员退出，已自动移交 OWNER 权限, groupId={}, fromUserId={}, toUserId={}",
                                    groupId, userId, member.getUserId());
                        });
            }

            fortuneUserGroupRelationRepo.removeById(currentMember.getUserGroupRelationId());
            log.info("[用户管理] 已移除用户在共享分组中的成员关系, userId={}, groupId={}", userId, groupId);
        }
    }

    public UserDetailDTO getUserDetailInfo(Long userId) {
        SysUserEntity userEntity = userRepository.getById(userId);
        UserDetailDTO detailDTO = new UserDetailDTO();

        LambdaQueryWrapper<SysRoleEntity> roleQuery = new LambdaQueryWrapper<SysRoleEntity>()
                .orderByAsc(SysRoleEntity::getRoleSort);
        List<RoleDTO> roleDtoList = roleRepository.list(roleQuery).stream().map(RoleDTO::new).collect(Collectors.toList());
        detailDTO.setRoleOptions(roleDtoList);

        if (userEntity != null) {
            detailDTO.setUser(new UserDTO(userEntity));
            detailDTO.setRoleId(userEntity.getRoleId());
        }
        return detailDTO;
    }

    private SystemLoginUser getCurrentLoginUserOrNull() {
        try {
            return AuthenticationUtils.getSystemLoginUser();
        } catch (Exception ignored) {
            return null;
        }
    }

    private void checkCanAssignRole(SysRoleEntity targetRole) {
        if (targetRole == null) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, null, "角色");
        }
        SystemLoginUser current = this.getCurrentLoginUserOrNull();
        if (Boolean.TRUE.equals(targetRole.getIsAdmin())) {
            if (current == null || !current.isAdmin()) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
            return;
        }
        if (current != null && !current.isAdmin()) {
            DataScopeEnum callerScope = current.getRoleInfo() == null
                    ? DataScopeEnum.ONLY_SELF
                    : current.getRoleInfo().getDataScope();
            if (callerScope != DataScopeEnum.ALL
                    && Objects.equals(targetRole.getDataScope(), DataScopeEnum.ALL.getValue())) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
            Set<Long> callerMenuIds = current.getRoleInfo() == null ? Set.of() : current.getRoleInfo().getMenuIds();
            List<SysMenuEntity> targetMenus = roleRepository.getMenuListByRoleId(targetRole.getRoleId());
            boolean exceedsCaller = targetMenus.stream()
                    .map(SysMenuEntity::getMenuId)
                    .anyMatch(menuId -> !callerMenuIds.contains(menuId));
            if (exceedsCaller) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
        }
    }

    private void checkTargetUserRoleCeiling(UserModel targetUser) {
        SystemLoginUser current = this.getCurrentLoginUserOrNull();
        if (current == null || current.isAdmin() || targetUser == null || targetUser.getRoleId() == null) {
            return;
        }
        SysRoleEntity existingRole = roleRepository.getById(targetUser.getRoleId());
        if (existingRole == null) {
            return;
        }
        this.checkCanAssignRole(existingRole);
    }

    @Transactional(rollbackFor = Exception.class)
    public void importUsers(List<AddUserCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            return;
        }
        for (AddUserCommand command : commands) {
            if (command == null
                    || StrUtil.isBlank(command.getUsername())
                    || StrUtil.isBlank(command.getPassword())
                    || command.getRoleId() == null) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "导入数据中存在缺失用户名、密码或角色ID的记录");
            }
            this.addUser(command);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void addUser(AddUserCommand command) {
        SysRoleEntity role = roleRepository.getById(command.getRoleId());
        if (Objects.equals(UserSourceEnum.REGISTER.getValue(), command.getSource())) {
            if (role == null
                    || Boolean.TRUE.equals(role.getIsAdmin())
                    || !Boolean.TRUE.equals(role.getAllowRegister())
                    || !Objects.equals(StatusEnum.ENABLE.getValue(), role.getStatus())) {
                throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
            }
        }
        this.checkCanAssignRole(role);
        UserModel model = userModelFactory.create();

        // 1. 加载数据
        model.loadAddUserCommand(command);
        model.setIsAdmin(role.getIsAdmin());

        // 2. 校验数据
        model.checkUsernameIsUnique();
        model.checkPhoneNumberIsUnique();
        model.checkEmailIsUnique();
        model.checkAddFieldRelatedEntityExist();
        model.resetPassword(command.getPassword());

        // 3. 新增用户入库
        model.insert();
        CacheCenter.userCache.delete(model.getUserId());

        // 4. 发布用户注册成功事件
        // 注意：此处不会阻塞，真实的异步逻辑会在当前事务 commit 之后，由我们的自定义线程池接管执行
        UserRegisteredEvent registeredEvent = new UserRegisteredEvent(
                model.getUserId(),
                model.getUsername(),
                model.getNickname()
        );
        eventPublisher.publishEvent(registeredEvent);
        log.info("[用户管理] 新增/注册用户成功, userId={}, username={}, roleId={}, source={}",
                model.getUserId(), model.getUsername(), model.getRoleId(), model.getSource());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUser(UpdateUserCommand command) {
        SysRoleEntity role = roleRepository.getById(command.getRoleId());
        this.checkCanAssignRole(role);
        UserModel model = userModelFactory.loadById(command.getUserId());
        SystemLoginUser current = this.getCurrentLoginUserOrNull();
        if (Boolean.TRUE.equals(model.getIsAdmin()) && (current == null || !current.isAdmin())) {
            throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
        }
        this.checkTargetUserRoleCeiling(model);
        if (current != null && Objects.equals(current.getUserId(), model.getUserId())
                && !Objects.equals(model.getRoleId(), command.getRoleId())) {
            throw new ApiException(ErrorCode.Business.PERMISSION_NOT_ALLOWED_TO_OPERATE);
        }
        model.setIsAdmin(role.getIsAdmin());
        command.setSource(model.getSource());

        model.loadUpdateUserCommand(command);
        model.checkPhoneNumberIsUnique();
        model.checkEmailIsUnique();
        model.checkModifyFieldRelatedEntityExist();
        model.updateById();
        // 显式写回可空可选字段，解决 MyBatis-Plus updateById 默认 NOT_NULL 策略无法清空邮箱/手机/性别/头像/备注的问题
        userRepository.update(null, Wrappers.<SysUserEntity>lambdaUpdate()
                .eq(SysUserEntity::getUserId, model.getUserId())
                .set(SysUserEntity::getEmail, command.getEmail())
                .set(SysUserEntity::getPhoneNumber, command.getPhoneNumber())
                .set(SysUserEntity::getSex, command.getSex())
                .set(SysUserEntity::getAvatar, command.getAvatar())
                .set(SysUserEntity::getRemark, command.getRemark()));

        if (CacheCenter.userCache != null) {
            CacheCenter.userCache.delete(model.getUserId());
        }
        // 角色/权限变更，强制使该用户的登录会话失效，权限立即生效
        cacheService.removeLoginUserByUserId(model.getUserId());
        log.info("[用户管理] 修改用户资料及角色成功并已刷新会话, userId={}, roleId={}, status={}",
                model.getUserId(), model.getRoleId(), model.getStatus());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUsers(SystemLoginUser loginUser, BulkOperationCommand<Long> command) {
        for (Long id : command.getIds()) {
            UserModel userModel = userModelFactory.loadById(id);
            userModel.checkCanBeDelete(loginUser);
            this.checkTargetUserRoleCeiling(userModel);
            // 同步清理用户的分组关联，避免共享分组无主或残留默认分组阻止删除
            this.cleanupUserGroups(id);
            userModel.deleteById();
            if (CacheCenter.userCache != null) {
                CacheCenter.userCache.delete(id);
            }
            // 用户被删除，同步清除其登录会话
            cacheService.removeLoginUserByUserId(id);
            log.info("[用户管理] 管理员删除用户成功, operatorUserId={}, deletedUserId={}",
                    loginUser != null ? loginUser.getUserId() : null, id);
        }
    }

    public void updatePasswordBySelf(SystemLoginUser loginUser, UpdateUserPasswordCommand command) {
        if (Boolean.TRUE.equals(command.getRsaEncrypted())) {
            String plainOld;
            String plainNew;
            try {
                plainOld = loginService.decryptPassword(command.getOldPassword());
                plainNew = loginService.decryptPassword(command.getNewPassword());
            } catch (Exception e) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "密码RSA解密失败");
            }
            if (StrUtil.isBlank(plainOld)) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "旧密码不能为空");
            }
            if (StrUtil.isBlank(plainNew) || plainNew.length() < 6 || plainNew.length() > 50) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "新密码长度必须在6到50个字符之间");
            }
            command.setOldPassword(plainOld);
            command.setNewPassword(plainNew);
        }
        UserModel userModel = userModelFactory.loadById(command.getUserId());
        userModel.modifyPassword(command);
        userModel.updateById();

        CacheCenter.userCache.delete(userModel.getUserId());
        // 改密后强制吊销旧登录会话，防止已泄露 Token 继续使用
        cacheService.removeLoginUserByUserId(userModel.getUserId());
    }

    public void resetUserPassword(ResetPasswordCommand command) {
        UserModel userModel = userModelFactory.loadById(command.getUserId());
        SystemLoginUser current = this.getCurrentLoginUserOrNull();
        if (Boolean.TRUE.equals(userModel.getIsAdmin()) && (current == null || !current.isAdmin())) {
            throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
        }
        this.checkTargetUserRoleCeiling(userModel);

        userModel.resetPassword(command.getPassword());
        userModel.updateById();

        CacheCenter.userCache.delete(userModel.getUserId());
        // 密码重置后强制吊销旧登录会话
        cacheService.removeLoginUserByUserId(userModel.getUserId());
    }

    public void changeUserStatus(ChangeStatusCommand command) {
        UserModel userModel = userModelFactory.loadById(command.getUserId());
        if (Boolean.TRUE.equals(userModel.getIsAdmin())) {
            throw new ApiException(ErrorCode.Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
        }
        this.checkTargetUserRoleCeiling(userModel);

        userModel.setStatus(Convert.toInt(command.getStatus()));
        userModel.updateById();

        CacheCenter.userCache.delete(userModel.getUserId());
        // 用户状态变更（禁用），强制使其登录会话失效
        cacheService.removeLoginUserByUserId(userModel.getUserId());
    }

    public void updateUserAvatar(UpdateUserAvatarCommand command) {
        UserModel userModel = userModelFactory.loadById(command.getUserId());
        String previousAvatar = userModel.getAvatar();

        userModel.setAvatar(command.getAvatar());
        userModel.updateById();

        CacheCenter.userCache.delete(userModel.getUserId());
        if (!Objects.equals(previousAvatar, command.getAvatar())) {
            com.fortuneboot.common.utils.file.FileUploadUtils.deleteUploadedFileSafely(
                    com.fortuneboot.common.constant.Constants.UploadSubDir.AVATAR_PATH,
                    previousAvatar);
        }
    }

    public List<RoleDTO> getAllowRegisterRoles() {
        String configValue = sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.REGISTER.getValue());
        boolean registerUser = Boolean.parseBoolean(configValue);
        if (registerUser) {
            List<SysRoleEntity> roleEntityList = roleRepository.getAllowRegisterRoles();
            return roleEntityList.stream().map(RoleDTO::new).collect(Collectors.toList());
        }
        throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
    }

    public Boolean checkRepeat(String userName) {
        if (this.getCurrentLoginUserOrNull() == null) {
            String configValue = sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.REGISTER.getValue());
            if (!Boolean.parseBoolean(configValue)) {
                throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
            }
        }
        SysUserEntity user = userRepository.getUserByUserName(userName);
        return Objects.nonNull(user);
    }

    public String getIcp() {
        return sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.ICP.getValue());
    }

    public String getDisplayConfig() {
        String display = sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.DISPLAY.getValue());
        return StringUtils.isBlank(display) ? TrueFalseEnum.TRUE.getDescription() : display;
    }
}
