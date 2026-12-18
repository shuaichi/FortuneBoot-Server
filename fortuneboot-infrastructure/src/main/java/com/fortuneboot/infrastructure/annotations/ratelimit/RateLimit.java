package com.fortuneboot.infrastructure.annotations.ratelimit;

import cn.hutool.extra.servlet.JakartaServletUtil;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.infrastructure.user.AuthenticationUtils;
import com.fortuneboot.infrastructure.user.app.AppLoginUser;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 限流注解
 *
 * @author valarchie
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {

    /**
     * 限流key
     */
    String key() default "None";

    /**
     * 限流时间,单位秒
     */
    int time() default 60;

    /**
     * 限流次数
     */
    int maxCount() default 100;

    /**
     * 限流条件类型
     */
    LimitType limitType() default LimitType.GLOBAL;

    /**
     * 限流使用的缓存类型
     */
    CacheType cacheType() default CacheType.MEMORY;



    enum LimitType {
        /**
         * 默认策略全局限流  不区分IP和用户
         */
        GLOBAL{
            @Override
            public String generateCombinedKey(RateLimit rateLimiter) {
                return rateLimiter.key() + this.name();
            }
        },

        /**
         * 根据请求者IP进行限流
         */
        IP {
            @Override
            public String generateCombinedKey(RateLimit rateLimiter) {
                // 使用容器解析的 remoteAddr（受信任代理交由 ForwardedHeaderFilter 处理），防止伪造 X-Forwarded-For 绕过限流
                jakarta.servlet.http.HttpServletRequest request = ServletHolderUtil.getRequest();
                String clientIP = (request != null && request.getRemoteAddr() != null)
                        ? request.getRemoteAddr()
                        : "127.0.0.1";
                return rateLimiter.key() + clientIP;
            }
        },

        /**
         * 按Web用户限流
         */
        SYSTEM_USER {
            @Override
            public String generateCombinedKey(RateLimit rateLimiter) {
                SystemLoginUser loginUser = AuthenticationUtils.getSystemLoginUser();
                if (loginUser == null) {
                    throw new ApiException(ErrorCode.Client.COMMON_NO_AUTHORIZATION);
                }
                return rateLimiter.key() + loginUser.getUsername();
            }
        },

        /**
         * 按App用户限流
         */
        APP_USER {
            @Override
            public String generateCombinedKey(RateLimit rateLimiter) {
                AppLoginUser loginUser = AuthenticationUtils.getAppLoginUser();
                if (loginUser == null) {
                    throw new ApiException(ErrorCode.Client.COMMON_NO_AUTHORIZATION);
                }
                return rateLimiter.key() + loginUser.getUsername();
            }
        };


        public abstract String generateCombinedKey(RateLimit rateLimiter);

    }

    enum CacheType {

        /**
         * 使用内存做缓存
         */
        MEMORY,

        /**
         * 使用map做缓存
         */
        Map

    }

}
