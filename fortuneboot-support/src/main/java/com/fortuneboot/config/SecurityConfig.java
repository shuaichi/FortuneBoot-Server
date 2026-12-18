package com.fortuneboot.config;

import com.fortuneboot.common.utils.jackson.JacksonUtil;
import com.fortuneboot.customize.async.AsyncTaskFactory;
import com.fortuneboot.service.login.LoginService;
import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode.Client;
import com.fortuneboot.common.utils.ServletHolderUtil;
import com.fortuneboot.service.login.TokenService;
import com.fortuneboot.service.cache.CacheService;
import com.fortuneboot.infrastructure.thread.ThreadPoolManager;
import com.fortuneboot.infrastructure.user.web.SystemLoginUser;
import com.fortuneboot.common.enums.common.LoginStatusEnum;
import com.fortuneboot.service.login.UserDetailsServiceImpl;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.web.filter.CorsFilter;

import java.util.Objects;

/**
 * 主要配置登录流程逻辑涉及以下几个类
 *
 * @author valarchie
 * @see UserDetailsServiceImpl#loadUserByUsername  用于登录流程通过用户名加载用户
 * @see this#unauthorizedHandler()  用于用户未授权或登录失败处理
 * @see this#logOutSuccessHandler 用于退出登录成功后的逻辑
 * @see JwtAuthenticationTokenFilter#doFilter token的校验和刷新
 * @see LoginService#login 登录逻辑
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final TokenService tokenService;

    private final CacheService cacheService;

    /**
     * token认证过滤器
     */
    private final JwtAuthenticationTokenFilter jwtTokenFilter;

    private final UserDetailsService userDetailsService;

    /**
     * 跨域过滤器
     */
    private final CorsFilter corsFilter;


    /**
     * 登录异常处理类
     * 用户未登陆的话  在这个Bean中处理
     */
    @Bean
    public AuthenticationEntryPoint unauthorizedHandler() {
        return (request, response, exception) -> {
            ResponseDTO<Object> responseDTO = ResponseDTO.fail(
                    new ApiException(Client.COMMON_NO_AUTHORIZATION, request.getRequestURI())
            );
            ServletHolderUtil.renderString(response, JacksonUtil.to(responseDTO));
        };
    }


    /**
     * 退出成功处理类 返回成功
     * 在SecurityConfig类当中 定义了/logout 路径对应处理逻辑
     */
    @Bean
    public LogoutSuccessHandler logOutSuccessHandler() {
        return (request, response, authentication) -> {
            SystemLoginUser loginUser = null;
            try {
                loginUser = tokenService.getLoginUser(request, response, false);
            } catch (Exception ignored) {
                // 令牌已过期、失效或格式异常时按幂等退出处理，确保前端总能正常登出清理本地状态
            }
            if (Objects.nonNull(loginUser)) {
                String userName = loginUser.getUsername();
                cacheService.removeLoginUser(loginUser.getCachedKey());
                ThreadPoolManager.execute(AsyncTaskFactory.loginInfoTask(
                        userName, LoginStatusEnum.LOGOUT, LoginStatusEnum.LOGOUT.getDescription()));
            }
            ServletHolderUtil.renderString(response, JacksonUtil.to(ResponseDTO.ok()));
        };
    }

    /**
     * 强散列哈希加密实现
     */
    @Bean
    public BCryptPasswordEncoder bCryptPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }


    /**
     * 鉴权管理类
     *
     * @see UserDetailsServiceImpl#loadUserByUsername
     */
    @Bean
    public AuthenticationManager authManager(HttpSecurity http) throws Exception {
        AuthenticationManagerBuilder authenticationManagerBuilder = http.getSharedObject(AuthenticationManagerBuilder.class);
        authenticationManagerBuilder
                .userDetailsService(userDetailsService)
                .passwordEncoder(bCryptPasswordEncoder());
        return authenticationManagerBuilder.build();
    }


    @Bean
    public SecurityFilterChain filterChain(HttpSecurity httpSecurity) throws Exception {
        httpSecurity
                // CSRF禁用，因为不使用session
                .csrf(AbstractHttpConfigurer::disable)
                // 认证失败处理类
                .exceptionHandling(handling -> handling.authenticationEntryPoint(unauthorizedHandler()))
                // 基于token，所以不需要session
                .sessionManagement(management -> management.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 过滤请求
                .authorizeHttpRequests(request -> request
                        // 对于登录login 注册register 验证码captchaImage 以及公共Api的请求允许匿名访问
                        // 注意： 当携带token请求以下这几个接口时 会返回403的错误
                        .requestMatchers("/login", "/*/checkRepeat", "/getAllowRegisterRoles", "/register",
                                "/getConfig", "/getRsaPublicKey", "/captchaImage").anonymous()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/favicon.ico",
                                "/*.html", "/**/*.html", "/**/*.css", "/**/*.js", "/**/*.json",
                                "/assets/**", "/static/**",
                                "/**/*.ico", "/**/*.woff", "/**/*.woff2", "/**/*.ttf", "/**/*.eot",
                                "/profile/avatar/**").permitAll()
                        // 完全公开的接口，不管是否有token都可以访问
                        .requestMatchers("/getApiVersion").permitAll()
                        .requestMatchers("/getIcp").permitAll()
                        // Druid 监控台仅允许超级管理员访问
                        .requestMatchers("/druid/**").access((authentication, context) -> {
                            var auth = authentication.get();
                            boolean isAdmin = auth != null && auth.isAuthenticated()
                                    && auth.getPrincipal() instanceof SystemLoginUser loginUser
                                    && loginUser.isAdmin();
                            return new AuthorizationDecision(isAdmin);
                        })
                        // 除上面外的所有请求全部需要鉴权认证
                        .anyRequest().authenticated())
                // 禁用 X-Frame-Options 响应头。下面是具体解释：
                // X-Frame-Options 是一个 HTTP 响应头，用于防止网页被嵌入到其他网页的 <frame>、<iframe> 或 <object> 标签中，从而可以减少点击劫持攻击的风险
                .headers(header -> header.frameOptions(HeadersConfigurer.FrameOptionsConfig::disable));
        httpSecurity.logout(logout -> logout.logoutUrl("/logout").logoutSuccessHandler(logOutSuccessHandler()));
        // 添加JWT filter   需要一开始就通过token识别出登录用户 并放到上下文中   所以jwtFilter需要放前面
        httpSecurity.addFilterBefore(jwtTokenFilter, UsernamePasswordAuthenticationFilter.class);
        // 添加CORS filter
        httpSecurity.addFilterBefore(corsFilter, JwtAuthenticationTokenFilter.class);
        httpSecurity.addFilterBefore(corsFilter, LogoutFilter.class);
        return httpSecurity.build();
    }


}
