package com.fortuneboot.infrastructure.config;

import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 通用静态资源配置
 *
 * <p>【工程约束 / 防误报】用户头像 {@code /profile/avatar/{fileName}} 已升级为由动态控制器
 * {@code AvatarAccessRest} 托管（支持数据库 BLOB / 安全磁盘双模实时热切换、三级零 404 回退、
 * 强 ETag 304 协商及 immutable 缓存头），此处不再注册写死启动期磁盘目录的静态处理器。
 *
 * @author valarchie
 */
@Configuration
@RequiredArgsConstructor
public class ResourcesConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        /* 前端静态资源（Vite 产物带 hash，可长期缓存） */
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic());
    }

}
