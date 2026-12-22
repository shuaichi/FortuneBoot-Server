package com.fortuneboot.infrastructure.config;

import com.fortuneboot.infrastructure.exception.GlobalExceptionFilter;
import com.fortuneboot.infrastructure.filter.ApiPrefixRewriteFilter;
import com.fortuneboot.infrastructure.filter.TestFilter;
import com.fortuneboot.infrastructure.filter.TraceIdFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Filter配置
 * @author valarchie
 */
@Configuration
public class FilterConfig {

    // TODO 后续统一到一个properties 类中比较好
    @Value("${fortuneboot.traceRequestIdKey}")
    private String requestIdKey;

    @Value("${fortuneboot.api-prefix:}")
    private String apiPrefix;

    @Value("${fortuneboot.cors.allowed-origins:}")
    private String allowedOrigins;



    @Bean
    public FilterRegistrationBean<TestFilter> testFilterRegistrationBean() {
        FilterRegistrationBean<TestFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new TestFilter());
        registration.addUrlPatterns("/*");
        registration.setName("testFilter");
        registration.setOrder(2);
        return registration;
    }


    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilterRegistrationBean() {
        FilterRegistrationBean<TraceIdFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new TraceIdFilter(requestIdKey));
        registration.addUrlPatterns("/*");
        registration.setName("traceIdFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<GlobalExceptionFilter> exceptionFilterRegistrationBean() {
        FilterRegistrationBean<GlobalExceptionFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new GlobalExceptionFilter());
        registration.addUrlPatterns("/*");
        registration.setName("exceptionFilter");
        // 严格排在 TraceIdFilter(HIGHEST_PRECEDENCE) 之后，确保过滤器链兜底异常响应始终携带 MDC traceId
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    /**
     * API 前缀重写过滤器
     * 将 /prod-api/xxx 或 /dev-api/xxx 重写为 /xxx，同时支持不带前缀的原生请求
     */
    @Bean
    public FilterRegistrationBean<ApiPrefixRewriteFilter> apiPrefixRewriteFilterRegistrationBean() {
        FilterRegistrationBean<ApiPrefixRewriteFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new ApiPrefixRewriteFilter(apiPrefix));
        registration.addUrlPatterns("/*");
        registration.setName("apiPrefixRewriteFilter");
        // 在 TraceIdFilter 与 GlobalExceptionFilter 之后、业务 Filter 之前执行
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    /**
     * 跨域配置
     */
    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        if (allowedOrigins != null && !allowedOrigins.isBlank()) {
            for (String origin : allowedOrigins.split(",")) {
                String trimmed = origin.trim();
                if (!trimmed.isEmpty()) {
                    config.addAllowedOriginPattern(trimmed);
                }
            }
            config.setAllowCredentials(true);
        } else {
            // 未配置显式白名单时禁止通配符携带凭据，主 API 使用 Authorization 请求头不受影响
            config.setAllowCredentials(false);
            config.addAllowedOriginPattern("*");
        }
        // 设置访问源请求头
        config.addAllowedHeader("*");
        // 设置访问源请求方法
        config.addAllowedMethod("*");
        // 有效期 1800秒
        config.setMaxAge(1800L);
        // 添加映射路径，拦截一切请求
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        // 返回新的CorsFilter
        return new CorsFilter(source);
    }


}
