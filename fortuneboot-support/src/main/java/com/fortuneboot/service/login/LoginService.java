package com.fortuneboot.service.login;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.extra.servlet.JakartaServletUtil;
import cn.hutool.core.codec.Base64;
import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants.Captcha;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.exception.error.ErrorCode.Business;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.common.utils.i18n.MessageUtils;
import com.fortuneboot.customize.async.AsyncTaskFactory;
import com.fortuneboot.service.cache.GuavaCacheService;
import com.fortuneboot.service.cache.MapCache;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.infrastructure.thread.ThreadPoolManager;
import com.fortuneboot.infrastructure.config.captcha.SvgCaptchaUtil;
import com.fortuneboot.service.login.dto.CaptchaDTO;
import com.fortuneboot.service.login.dto.ConfigDTO;
import com.fortuneboot.service.login.command.LoginCommand;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.common.enums.common.ConfigKeyEnum;
import com.fortuneboot.common.enums.common.LoginStatusEnum;
import com.fortuneboot.domain.entity.system.SysUserEntity;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import lombok.RequiredArgsConstructor;

import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 登录校验方法
 *
 * @author ruoyi
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class LoginService {

    private final TokenService tokenService;

    private final CacheService cacheService;

    private final GuavaCacheService guavaCache;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.fortuneboot.repository.system.SysConfigRepo sysConfigRepo;

    /**
     * 【工程约束 / 防误报】：保持非 final @Autowired(required = false) 字段注入，严禁改动 @RequiredArgsConstructor 构造参数签名以免破坏既有单元测试。
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FortuneBootConfig fortuneBootConfig;

    public static final int MAX_LOGIN_FAILURES = 5;
    public static final long LOCKOUT_DURATION_MINUTES = 15L;

    private final AuthenticationManager authenticationManager;

    /**
     * 基于用户名的连续密码错误临时锁定缓存（弥补单 IP 限流在代理轮换或关闭验证码场景下的爆破缺口）
     */
    private final Cache<String, AtomicInteger> loginFailureCache = CacheBuilder.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(LOCKOUT_DURATION_MINUTES, TimeUnit.MINUTES)
            .build();

    /**
     * 登录验证
     *
     * @param loginCommand 登录参数
     * @return 结果
     */
    public String login(LoginCommand loginCommand) {
        if (loginCommand == null || StrUtil.isBlank(loginCommand.getUsername()) || StrUtil.isBlank(loginCommand.getPassword())) {
            throw new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "用户名或密码不能为空");
        }
        String normalizedUsername = normalizeUsername(loginCommand.getUsername());
        checkAccountNotLocked(loginCommand.getUsername(), normalizedUsername);

        // 验证码开关
        if (isCaptchaOn()) {
            validateCaptcha(loginCommand.getUsername(), loginCommand.getCaptchaCode(), loginCommand.getCaptchaCodeKey());
        }
        // 用户验证
        Authentication authentication;
        try {
            String decryptPassword = decryptPassword(loginCommand.getPassword());
            // 该方法会去调用UserDetailsServiceImpl#loadUserByUsername  校验用户名和密码  认证鉴权
            authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(
                loginCommand.getUsername(), decryptPassword));
        } catch (BadCredentialsException e) {
            int failures = recordLoginFailure(normalizedUsername);
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(loginCommand.getUsername(), LoginStatusEnum.LOGIN_FAIL,
                MessageUtils.message("Business.LOGIN_WRONG_USER_PASSWORD")));
            if (failures >= MAX_LOGIN_FAILURES) {
                log.warn("[认证安全] 账号连续密码错误达 {} 次，已触发 {} 分钟临时锁定, username={}",
                        failures, LOCKOUT_DURATION_MINUTES, loginCommand.getUsername());
            }
            throw new ApiException(e, ErrorCode.Business.LOGIN_WRONG_USER_PASSWORD);
        } catch (org.springframework.security.authentication.DisabledException e) {
            // 【工程陷阱说明 / 防误报】：默认 DaoAuthenticationProvider 走下方密码校验后的 loginUser.isAccountEnabled() 分支，
            // 此处保留 DisabledException 捕获作为自定义 AuthenticationProvider 扩展场景的防御性兜底。
            recordLoginFailure(normalizedUsername);
            String disableMsg = MessageUtils.message("Business.USER_IS_DISABLE", loginCommand.getUsername());
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(loginCommand.getUsername(), LoginStatusEnum.LOGIN_FAIL, disableMsg));
            throw new ApiException(e, ErrorCode.Business.USER_IS_DISABLE, loginCommand.getUsername());
        } catch (AuthenticationException e) {
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(loginCommand.getUsername(), LoginStatusEnum.LOGIN_FAIL, e.getMessage()));
            throw new ApiException(e, ErrorCode.Business.LOGIN_ERROR, e.getMessage());
        } catch (Exception e) {
            log.warn("[认证服务] 登录凭据解密或认证处理异常, username={}", loginCommand.getUsername(), e);
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(loginCommand.getUsername(), LoginStatusEnum.LOGIN_FAIL, "登录凭据解析失败"));
            throw new ApiException(e, Business.LOGIN_ERROR, "登录凭据无效或解析失败");
        }
        if (authentication == null || !(authentication.getPrincipal() instanceof SystemLoginUser loginUser)) {
            throw new ApiException(Business.LOGIN_ERROR, "认证主体无效");
        }
        if (!loginUser.isAccountEnabled()) {
            log.info("登录用户：{} 已被停用.", loginCommand.getUsername());
            recordLoginFailure(normalizedUsername);
            String disableMsg = MessageUtils.message("Business.USER_IS_DISABLE", loginCommand.getUsername());
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(
                    loginCommand.getUsername(), LoginStatusEnum.LOGIN_FAIL, disableMsg));
            throw new ApiException(ErrorCode.Business.USER_IS_DISABLE, loginCommand.getUsername());
        }
        clearLoginFailures(loginCommand.getUsername());
        // 仅在密码校验与账号启用态双重确认通过后，按纯本地离线 IP 库填充登录会话元数据并初始化滑动续期水位线
        loginUser.fillLoginInfo();
        loginUser.setAutoRefreshCacheTime(loginUser.getLoginInfo().getLoginTime()
                + TimeUnit.MINUTES.toMillis(tokenService.getAutoRefreshTime()));
        // 把当前登录用户 放入上下文中
        SecurityContextHolder.getContext().setAuthentication(authentication);
        recordLoginInfo(loginUser);
        // 生成token
        String jwt = tokenService.createTokenAndPutUserInCache(loginUser);
        log.info("[认证服务] 用户登录成功, userId={}, username={}, roleId={}, isAdmin={}",
                loginUser.getUserId(), loginUser.getUsername(), loginUser.getRoleId(), loginUser.getIsAdmin());
        return jwt;
    }

    /**
     * 获取验证码 data
     *
     * @return {@link ConfigDTO}
     */
    public ConfigDTO getConfig() {
        ConfigDTO configDTO = new ConfigDTO();

        boolean isCaptchaOn = isCaptchaOn();
        configDTO.setIsCaptchaOn(isCaptchaOn);
        String registerConfig = sysConfigRepo != null
                ? sysConfigRepo.getConfigValueByKey(ConfigKeyEnum.REGISTER.getValue())
                : guavaCache.configCache.get(ConfigKeyEnum.REGISTER.getValue());
        configDTO.setRegisterEnabled(Boolean.parseBoolean(registerConfig));
        configDTO.setDictionary(MapCache.dictionaryCache());
        configDTO.setPasswordRsaTransportSupported(Boolean.TRUE);
        configDTO.setServerTimezone(fortuneBootConfig != null
                ? fortuneBootConfig.resolveEffectiveTimezone()
                : FortuneBootConfig.DEFAULT_SERVER_TIMEZONE);
        return configDTO;
    }

    /**
     * 获取验证码 data
     *
     * @return 验证码
     */
    public CaptchaDTO generateCaptchaImg() {
        CaptchaDTO captchaDTO = new CaptchaDTO();

        boolean isCaptchaOn = isCaptchaOn();
        captchaDTO.setIsCaptchaOn(isCaptchaOn);

        if (isCaptchaOn) {
            SvgCaptchaUtil.CaptchaResult captchaResult;

            // 生成验证码（纯 SVG，不依赖 AWT，兼容 GraalVM native image）
            String captchaType = FortuneBootConfig.getCaptchaType();
            if (Captcha.MATH_TYPE.equals(captchaType)) {
                captchaResult = SvgCaptchaUtil.createMathCaptcha();
            } else if (Captcha.CHAR_TYPE.equals(captchaType)) {
                captchaResult = SvgCaptchaUtil.createCharCaptcha(4);
            } else {
                throw new ApiException(ErrorCode.Internal.LOGIN_CAPTCHA_GENERATE_FAIL);
            }

            // 保存验证码信息
            String imgKey = IdUtil.simpleUUID();
            cacheService.captchaCache.set(imgKey, captchaResult.getAnswer());

            captchaDTO.setCaptchaCodeKey(imgKey);
            captchaDTO.setCaptchaCodeImg(captchaResult.getImageBase64());
        }

        return captchaDTO;
    }


    /**
     * 校验验证码
     *
     * @param username 用户名
     * @param captchaCode 验证码
     * @param captchaCodeKey 验证码对应的缓存key
     */
    public void validateCaptcha(String username, String captchaCode, String captchaCodeKey) {
        String captcha = cacheService.captchaCache.getAndDelete(captchaCodeKey);

        if (captcha == null) {
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(username, LoginStatusEnum.LOGIN_FAIL,
                    ErrorCode.Business.LOGIN_CAPTCHA_CODE_EXPIRE.message()));
            throw new ApiException(ErrorCode.Business.LOGIN_CAPTCHA_CODE_EXPIRE);
        }
        if (StrUtil.isBlank(captchaCode) || !captchaCode.equalsIgnoreCase(captcha)) {
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(username, LoginStatusEnum.LOGIN_FAIL,
                    ErrorCode.Business.LOGIN_CAPTCHA_CODE_WRONG.message()));
            throw new ApiException(ErrorCode.Business.LOGIN_CAPTCHA_CODE_WRONG);
        }
    }
    /**
     * 记录登录信息
     * @param loginUser 登录用户
     */
    public void recordLoginInfo(SystemLoginUser loginUser) {
        if (loginUser == null) {
            return;
        }
        ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(loginUser.getUsername(), LoginStatusEnum.LOGIN_SUCCESS,
            LoginStatusEnum.LOGIN_SUCCESS.getDescription()));

        if (loginUser.getUserId() != null) {
            // 仅局部更新 login_ip 与 login_date，严禁直接修改缓存中的共享 SysUserEntity 并执行全字段 updateById，
            // 防止并发场景下旧缓存快照把管理员刚执行的改密、角色变更或禁用状态回退覆盖。
            jakarta.servlet.http.HttpServletRequest request = ServletHolderUtil.getRequest();
            SysUserEntity loginPatch = new SysUserEntity();
            loginPatch.setUserId(loginUser.getUserId());
            loginPatch.setLoginIp(com.fortuneboot.common.utils.ip.IpUtil.getSafeClientIp(request));
            loginPatch.setLoginDate(DateUtil.date());
            loginPatch.updateById();
            if (cacheService != null && cacheService.userCache != null) {
                cacheService.userCache.delete(loginUser.getUserId());
            }
        }
    }

    public String decryptPassword(String originalPassword) {
        byte[] decryptBytes = SecureUtil.rsa(FortuneBootConfig.getRsaPrivateKey(), null)
            .decrypt(Base64.decode(originalPassword), KeyType.PrivateKey);

        return StrUtil.str(decryptBytes, CharsetUtil.CHARSET_UTF_8);
    }

    public boolean isCaptchaOn() {
        return Convert.toBool(guavaCache.configCache.get(ConfigKeyEnum.CAPTCHA.getValue()));
    }

    public void clearLoginFailures(String username) {
        String normalized = normalizeUsername(username);
        if (!normalized.isEmpty()) {
            loginFailureCache.invalidate(normalized);
        }
    }

    private String normalizeUsername(String username) {
        return StrUtil.trimToEmpty(username).toLowerCase(Locale.ROOT);
    }

    private void checkAccountNotLocked(String rawUsername, String normalizedUsername) {
        if (normalizedUsername.isEmpty()) {
            return;
        }
        AtomicInteger counter = loginFailureCache.getIfPresent(normalizedUsername);
        if (counter != null && counter.get() >= MAX_LOGIN_FAILURES) {
            String lockMsg = "密码连续错误次数过多，账号已临时锁定" + LOCKOUT_DURATION_MINUTES + "分钟";
            ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(rawUsername, LoginStatusEnum.LOGIN_FAIL, lockMsg));
            throw new ApiException(ErrorCode.Business.LOGIN_ERROR, lockMsg);
        }
    }

    private int recordLoginFailure(String normalizedUsername) {
        if (normalizedUsername.isEmpty()) {
            return 0;
        }
        try {
            AtomicInteger counter = loginFailureCache.get(normalizedUsername, () -> new AtomicInteger(0));
            return counter.incrementAndGet();
        } catch (Exception e) {
            return 1;
        }
    }

}