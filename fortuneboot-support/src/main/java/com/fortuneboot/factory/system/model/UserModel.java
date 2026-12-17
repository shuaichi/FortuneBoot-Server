package com.fortuneboot.factory.system.model;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode.Business;
import com.fortuneboot.domain.command.user.AddUserCommand;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.command.user.UpdateUserCommand;
import com.fortuneboot.domain.command.user.UpdateUserPasswordCommand;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.fortuneboot.factory.system.factory.RoleModelFactory;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.repository.system.SysUserRepo;
import java.util.Objects;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * @author valarchie
 */
@EqualsAndHashCode(callSuper = true)
@Data
@NoArgsConstructor
public class UserModel extends SysUserEntity {

    private SysUserRepo userRepository;

    private RoleModelFactory roleModelFactory;

    public UserModel(SysUserEntity entity, SysUserRepo userRepository, RoleModelFactory roleModelFactory) {
        this(userRepository, roleModelFactory);

        if (entity != null) {
            BeanUtil.copyProperties(entity, this);
        }
    }

    public UserModel(SysUserRepo userRepository, RoleModelFactory roleModelFactory) {
        this.userRepository = userRepository;
        this.roleModelFactory = roleModelFactory;
    }

    public void loadAddUserCommand(AddUserCommand command) {
        if (command != null) {
            BeanUtil.copyProperties(command, this, "userId");
        }
    }


    public void loadUpdateUserCommand(UpdateUserCommand command) {
        if (command != null) {
            // 禁止通过编辑用户接口批量覆写密码、用户名、超管标记与注册来源
            BeanUtil.copyProperties(command, this, "userId", "password", "username", "isAdmin", "source");
        }
    }

    public void loadUpdateProfileCommand(UpdateProfileCommand command) {
        if (command != null) {
            this.setSex(command.getSex());
            this.setNickname(command.getNickname());
            this.setPhoneNumber(command.getPhoneNumber());
            this.setEmail(command.getEmail());
        }
    }


    public void checkUsernameIsUnique() {
        if (userRepository.isUserNameDuplicated(getUsername())) {
            throw new ApiException(Business.USER_NAME_IS_NOT_UNIQUE);
        }
    }

    public void checkPhoneNumberIsUnique() {
        if (StrUtil.isNotEmpty(getPhoneNumber()) && userRepository.isPhoneDuplicated(getPhoneNumber(),
            getUserId())) {
            throw new ApiException(Business.USER_PHONE_NUMBER_IS_NOT_UNIQUE);
        }
    }

    public void checkAddFieldRelatedEntityExist() {
        if (Objects.nonNull(this.getRoleId())) {
            RoleModel roleModel = roleModelFactory.loadById(this.getRoleId());
            UserSourceEnum sourceEnum = UserSourceEnum.getByValue(this.getSource());
            // 不同角色来源，做不同的操作
            switch (sourceEnum){
                case REGISTER:
                    if (!roleModel.getAllowRegister()) {
                        throw new ApiException(Business.USER_ROLE_NOT_ALLOW_REGISTER);
                    }
                    break;

                case ADMIN_ADD:
                case ADMIN_IMPORT:
                    break;

                case null:
                default:
                    throw new ApiException(Business.USER_ADD_SOURCE_ILLEGALITY);
            }
        }
    }

    public void checkModifyFieldRelatedEntityExist() {
        if (Objects.nonNull(this.getRoleId())) {
            RoleModel roleModel = roleModelFactory.loadById(this.getRoleId());
            UserSourceEnum sourceEnum = UserSourceEnum.getByValue(this.getSource());
            // 不同角色来源，做不同的操作
            switch (sourceEnum){
                case REGISTER:
                    if (!roleModel.getAllowRegister()) {
                        throw new ApiException(Business.USER_ROLE_NOT_ALLOW_REGISTER);
                    }
                    break;
                case INIT:
                case ADMIN_ADD:
                case ADMIN_IMPORT:
                    break;

                case null:
                default:
                    throw new ApiException(Business.USER_ADD_SOURCE_ILLEGALITY);
            }
        }
    }


    public void checkEmailIsUnique() {
        if (StrUtil.isNotEmpty(getEmail()) && userRepository.isEmailDuplicated(getEmail(), getUserId())) {
            throw new ApiException(Business.USER_EMAIL_IS_NOT_UNIQUE);
        }
    }

    /**
     * 校验自助注销时的密码
     */
    public void checkPassword(String rawPassword) {
        if (!AuthenticationUtils.matchesPassword(rawPassword, getPassword())) {
            throw new ApiException(Business.USER_PASSWORD_IS_NOT_CORRECT);
        }
    }

    /**
     * 管理员账号是系统的最后管理入口 不允许自助注销
     */
    public void checkSelfDeletionAllowed() {
        if (Boolean.TRUE.equals(this.getIsAdmin())) {
            throw new ApiException(Business.USER_ADMIN_CAN_NOT_BE_DELETE);
        }
    }

    /**
     * 注销时匿名化个人数据 用户名/昵称为非空字段 使用占位符
     */
    public void anonymizeForDeletion() {
        this.setUsername("deleted_user_" + this.getUserId());
        this.setNickname("已注销用户");
        this.setEmail(StrUtil.EMPTY);
        this.setPhoneNumber(StrUtil.EMPTY);
        this.setAvatar(StrUtil.EMPTY);
        this.setPassword(StrUtil.EMPTY);
        this.setLoginIp(StrUtil.EMPTY);
        this.setRemark(StrUtil.EMPTY);
    }

    public void checkCanBeDelete(SystemLoginUser loginUser) {
        if (Objects.equals(getUserId(), loginUser.getUserId())
            || Boolean.TRUE.equals(this.getIsAdmin())) {
            throw new ApiException(Business.USER_CURRENT_USER_CAN_NOT_BE_DELETE);
        }
    }


    public void modifyPassword(UpdateUserPasswordCommand command) {
        if (!AuthenticationUtils.matchesPassword(command.getOldPassword(), getPassword())) {
            throw new ApiException(Business.USER_PASSWORD_IS_NOT_CORRECT);
        }

        if (AuthenticationUtils.matchesPassword(command.getNewPassword(), getPassword())) {
            throw new ApiException(Business.USER_NEW_PASSWORD_IS_THE_SAME_AS_OLD);
        }
        setPassword(AuthenticationUtils.encryptPassword(command.getNewPassword()));
    }

    public void resetPassword(String newPassword) {
        setPassword(AuthenticationUtils.encryptPassword(newPassword));
    }

    @Override
    public boolean updateById() {
        if (Boolean.TRUE.equals(this.getIsAdmin()) && FortuneBootConfig.isDemoEnabled()) {
            throw new ApiException(Business.USER_ADMIN_CAN_NOT_BE_MODIFY);
        }
       return super.updateById();
    }
}
