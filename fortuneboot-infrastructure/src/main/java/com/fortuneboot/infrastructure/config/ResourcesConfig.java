package com.fortuneboot.infrastructure.config;

import com.fortuneboot.common.config.FortuneBootConfig;
import com.fortuneboot.common.constant.Constants;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 通用配置
 *
 * @author valarchie
 */
@Configuration
@RequiredArgsConstructor
public class ResourcesConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        /* 仅暴露头像静态目录，禁止将整个 file-base-dir（含日志/下载/私有上传）直接映射到 /profile/** */
        registry.addResourceHandler("/" + Constants.RESOURCE_PREFIX + "/avatar/**")
            .addResourceLocations("file:" + FortuneBootConfig.getFileBaseDir() + "/avatar/");

        /* 前端静态资源（Vite 产物带 hash，可长期缓存） */
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic());
    }

}
