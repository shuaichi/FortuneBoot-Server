package com.fortuneboot.rest.system;

import jakarta.validation.Valid;
import com.fortuneboot.common.core.base.BaseController;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.customize.accessLog.AccessLog;
import com.fortuneboot.domain.common.dto.UploadFileDTO;
import com.fortuneboot.domain.dto.user.AppPairingInfoDTO;
import com.fortuneboot.service.system.AppPairingInfoService;
import com.fortuneboot.service.system.AvatarStorageService;
import com.fortuneboot.service.system.UserApplicationService;
import com.fortuneboot.domain.command.user.UpdateProfileCommand;
import com.fortuneboot.domain.command.user.UpdateUserPasswordCommand;
import com.fortuneboot.domain.command.user.DeleteAccountCommand;
import com.fortuneboot.domain.dto.user.UserProfileDTO;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.CacheType;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.LimitType;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimitKey;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.common.enums.common.BusinessTypeEnum;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.multipart.MultipartFile;

/**
 * 个人信息 业务处理
 *
 * @author ruoyi
 */
@Tag(name = "个人信息API", description = "个人信息相关接口")
@RestController
@RequestMapping("/system/user/profile")
@RequiredArgsConstructor
public class SysProfileRest extends BaseController {

    private final UserApplicationService userApplicationService;
    private final AvatarStorageService avatarStorageService;
    private final AppPairingInfoService appPairingInfoService;

    /**
     * 个人信息
     */
    @Operation(summary = "获取个人信息")
    @GetMapping
    public ResponseDTO<UserProfileDTO> profile() {
        SystemLoginUser user = AuthenticationUtils.getSystemLoginUser();
        UserProfileDTO userProfile = userApplicationService.getUserProfile(user.getUserId());
        return ResponseDTO.ok(userProfile);
    }

    /**
     * 获取移动端 App 连接与自签 TLS 证书 64 位指纹配对信息（仅限已登录用户访问，严禁匿名暴露）
     */
    @Operation(summary = "获取连接手机 App 配对信息与 TLS 安全指纹")
    @GetMapping("/appPairingInfo")
    public ResponseDTO<AppPairingInfoDTO> appPairingInfo() {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new ApiException(ErrorCode.Client.COMMON_NO_AUTHORIZATION, "/system/user/profile/appPairingInfo");
        }
        return ResponseDTO.ok(appPairingInfoService.getAppPairingInfo());
    }

    /**
     * 修改用户
     */
    @Operation(summary = "修改个人信息")
    @AccessLog(title = "个人信息", businessType = BusinessTypeEnum.MODIFY)
    @PutMapping
    public ResponseDTO<Void> updateProfile(@Valid @RequestBody UpdateProfileCommand command) {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        command.setUserId(loginUser.getUserId());
        userApplicationService.updateUserProfile(command);
        return ResponseDTO.ok();
    }

    /**
     * 重置密码
     */
    @Operation(summary = "重置个人密码")
    @AccessLog(title = "个人信息", businessType = BusinessTypeEnum.MODIFY, isSaveRequestData = false)
    @RateLimit(key = "update_password:", time = 300, maxCount = 10, limitType = LimitType.SYSTEM_USER)
    @PutMapping("/password")
    public ResponseDTO<Void> updatePassword(@Validated @RequestBody UpdateUserPasswordCommand command) {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        command.setUserId(loginUser.getUserId());
        userApplicationService.updatePasswordBySelf(loginUser, command);
        return ResponseDTO.ok();
    }

    /**
     * 头像上传（支持数据库 BLOB 与安全磁盘双模动态存储）
     */
    @Operation(summary = "修改个人头像")
    @AccessLog(title = "用户头像", businessType = BusinessTypeEnum.MODIFY)
    @RateLimit(key = "upload_avatar:", time = 300, maxCount = 10, limitType = LimitType.SYSTEM_USER)
    @PostMapping("/avatar")
    public ResponseDTO<UploadFileDTO> avatar(@RequestParam("avatarfile") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.Business.USER_UPLOAD_FILE_FAILED);
        }
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        String avatarUrl = avatarStorageService.uploadAndBindUserAvatar(loginUser.getUserId(), file);
        return ResponseDTO.ok(new UploadFileDTO(avatarUrl));
    }

    /**
     * 注销当前登录账号 (App Store 要求账号可自助注销)
     */
    @Operation(summary = "注销账号", description = "当前登录用户自助注销 需要验证登录密码")
    @AccessLog(title = "个人信息", businessType = BusinessTypeEnum.DELETE, isSaveRequestData = false)
    @RateLimit(key = RateLimitKey.ACCOUNT_DELETE_KEY, time = 3600, maxCount = 10,
            cacheType = CacheType.MEMORY, limitType = LimitType.SYSTEM_USER)
    @DeleteMapping
    public ResponseDTO<Void> deleteAccount(@Validated @RequestBody DeleteAccountCommand command) {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        userApplicationService.deleteAccountBySelf(loginUser, command);
        return ResponseDTO.ok();
    }
}
