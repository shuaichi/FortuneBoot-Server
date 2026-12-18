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
        /* 仅暴露头像静态目录，统一使用规范化绝对路径，避免相对 file-base-dir 与上传目录不一致 */
        java.nio.file.Path avatarDir = com.fortuneboot.common.utils.file.FileUploadUtils.getNormalizedBaseDir()
                .resolve("avatar")
                .normalize();
        String avatarUri = avatarDir.toUri().toString();
        if (!avatarUri.endsWith("/")) {
            avatarUri = avatarUri + "/";
        }
        registry.addResourceHandler("/" + Constants.RESOURCE_PREFIX + "/avatar/**")
                .addResourceLocations(avatarUri);

        /* 前端静态资源（Vite 产物带 hash，可长期缓存） */
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic());
    }

}
