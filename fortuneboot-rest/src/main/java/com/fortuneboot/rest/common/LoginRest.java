package com.fortuneboot.rest.common;

import cn.hutool.core.util.StrUtil;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.enums.common.StatusEnum;
import com.fortuneboot.common.enums.common.UserSourceEnum;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.common.dto.CurrentLoginUserDTO;
import com.fortuneboot.domain.common.dto.TokenDTO;
import com.fortuneboot.domain.dto.RoleDTO;
import com.fortuneboot.repository.system.SysConfigRepo;
import com.fortuneboot.service.system.MenuApplicationService;
import com.fortuneboot.domain.dto.menu.RouterDTO;
import com.fortuneboot.service.system.UserApplicationService;
import com.fortuneboot.domain.command.user.RegisterCommand;
import com.fortuneboot.common.core.validation.AddValidation;
import org.springframework.validation.annotation.Validated;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.CacheType;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimit.LimitType;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.service.login.dto.CaptchaDTO;
import com.fortuneboot.service.login.dto.ConfigDTO;
import com.fortuneboot.service.login.command.LoginCommand;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.infrastructure.annotations.ratelimit.RateLimitKey;
import com.fortuneboot.service.login.LoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

/**
 * 首页
 *
 * @author valarchie
 */
@Tag(name = "登录API", description = "登录相关接口")
@RestController
@RequiredArgsConstructor
public class LoginRest {

    private final LoginService loginService;

    private final MenuApplicationService menuApplicationService;

    private final UserApplicationService userApplicationService;

    private final FortuneBootConfig fortuneBootConfig;

    private final SysConfigRepo sysConfigRepo;

    @Operation(summary = "获取API版本号")
    @GetMapping("/getApiVersion")
    public ResponseDTO<String> getApiVersion() {
        return ResponseDTO.ok(fortuneBootConfig.getVersion());
    }

    @Operation(summary = "获取IPC备案信息", description = "IPC备案")
    @GetMapping("/getIcp")
    public ResponseDTO<String> getIcp() {
        return ResponseDTO.ok(userApplicationService.getIcp());
    }


    /**
     * 访问首页，转发到前端 index.html
     */
    @Operation(summary = "首页")
    @GetMapping("/")
    public ModelAndView index() {
        return new ModelAndView("forward:/index.html");
    }


    /**
     * 获取系统的内置配置
     *
     * @return 配置信息
     */
    @GetMapping("/getConfig")
    public ResponseDTO<ConfigDTO> getConfig() {
        ConfigDTO configDTO = loginService.getConfig();
        return ResponseDTO.ok(configDTO);
    }

    @GetMapping("/getRsaPublicKey")
    public ResponseDTO<String> getRsaPublicKey() {
        return ResponseDTO.ok(FortuneBootConfig.getRsaPublicKey());
    }

    /**
     * 生成验证码
     */
    @Operation(summary = "验证码")
    @RateLimit(key = RateLimitKey.LOGIN_CAPTCHA_KEY, time = 10, maxCount = 10, cacheType = CacheType.MEMORY,
            limitType = LimitType.IP)
    @GetMapping("/captchaImage")
    public ResponseDTO<CaptchaDTO> getCaptchaImg() {
        CaptchaDTO captchaImg = loginService.generateCaptchaImg();
        return ResponseDTO.ok(captchaImg);
    }

    /**
     * 登录方法
     *
     * @param loginCommand 登录信息
     * @return 结果
     */
    @Operation(summary = "登录")
    @RateLimit(key = "login:", time = 60, maxCount = 20, limitType = RateLimit.LimitType.IP)
    @PostMapping("/login")
    public ResponseDTO<TokenDTO> login(@jakarta.validation.Valid @RequestBody LoginCommand loginCommand) {
        // 生成令牌
        String token = loginService.login(loginCommand);
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        CurrentLoginUserDTO currentUserDTO = userApplicationService.getLoginUserInfo(loginUser);

        return ResponseDTO.ok(new TokenDTO(token, currentUserDTO));
    }

    /**
     * 获取用户信息
     *
     * @return 用户信息
     */
    @Operation(summary = "获取当前登录用户信息")
    @GetMapping("/getLoginUserInfo")
    public ResponseDTO<CurrentLoginUserDTO> getLoginUserInfo() {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();

        CurrentLoginUserDTO currentUserDTO = userApplicationService.getLoginUserInfo(loginUser);

        return ResponseDTO.ok(currentUserDTO);
    }

    /**
     * 获取路由信息
     * TODO 如果要在前端开启路由缓存的话 需要在ServerConfig.json 中  设置CachingAsyncRoutes=true  避免一直重复请求路由接口
     *
     * @return 路由信息
     */
    @Operation(summary = "获取用户对应的菜单路由", description = "用于动态生成路由")
    @GetMapping("/getRouters")
    public ResponseDTO<List<RouterDTO>> getRouters() {
        SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
        List<RouterDTO> routerTree = menuApplicationService.getRouterTree(loginUser);
        return ResponseDTO.ok(routerTree);
    }

    @Operation(summary = "检查用户名是否重复", description = "用于APP注册时检查用户名是否重复")
    @RateLimit(key = "check_repeat:", time = 60, maxCount = 30, limitType = LimitType.IP)
    @PostMapping("/{userName}/checkRepeat")
    public ResponseDTO<Boolean> checkUserNameRepeat(@PathVariable String userName) {
        return ResponseDTO.ok(userApplicationService.checkRepeat(userName));
    }

    @Operation(summary = "获取允许注册的角色", description = "用于用户注册使用，注册时必选")
    @GetMapping("/getAllowRegisterRoles")
    public ResponseDTO<List<RoleDTO>> getAllowRegisterRoles() {
        List<RoleDTO> roleDTOList = userApplicationService.getAllowRegisterRoles();
        return ResponseDTO.ok(roleDTOList);
    }

    @Operation(summary = "注册接口", description = "注册功能")
    @RateLimit(key = "register:", time = 300, maxCount = 10, limitType = LimitType.IP)
    @PostMapping("/register")
    public ResponseDTO<Void> register(@Validated(AddValidation.class) @RequestBody RegisterCommand command) {
        // 校验是否允许注册
        String configValue = sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.REGISTER.getValue());
        boolean registerUser = Boolean.parseBoolean(configValue);
        if (!registerUser) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
        }
        // 开启全局验证码时，注册接口同步强制校验图形验证码
        if (loginService.isCaptchaOn()) {
            loginService.validateCaptcha(command.getUsername(), command.getCaptchaCode(), command.getCaptchaCodeKey());
        }
        if (Boolean.TRUE.equals(command.getRsaEncrypted())) {
            String decrypted;
            try {
                decrypted = loginService.decryptPassword(command.getPassword());
            } catch (Exception e) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "注册密码RSA解密失败");
            }
            if (StrUtil.isBlank(decrypted) || decrypted.length() < 6 || decrypted.length() > 50) {
                throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "密码长度必须在6到50个字符之间");
            }
            command.setPassword(decrypted);
        }
        // 设置注册默认参数
        command.setSource(UserSourceEnum.REGISTER.getValue());
        command.setStatus(StatusEnum.ENABLE.getValue());
        // 注册用户
        userApplicationService.addUser(command);
        return ResponseDTO.ok();
    }

}
