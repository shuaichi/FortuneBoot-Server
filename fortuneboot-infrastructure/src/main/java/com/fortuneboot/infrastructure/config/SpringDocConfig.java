package com.fortuneboot.infrastructure.config;

import com.fortuneboot.common.config.FortuneBootConfig;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author valarchie
 * SpringDoc API文档相关配置
 */
@Configuration
public class SpringDocConfig {

    private static final String DEFAULT_API_VERSION = "1.8.2";

    @Bean
    public OpenAPI fortuneBootApi(FortuneBootConfig fortuneBootConfig) {
        String configuredVersion = fortuneBootConfig != null ? fortuneBootConfig.getVersion() : null;
        String resolvedVersion = (configuredVersion != null && !configuredVersion.isBlank())
                ? configuredVersion.trim()
                : DEFAULT_API_VERSION;
        return new OpenAPI()
                .info(new Info().title("好记")
                        .description("好记记账管理系统演示")
                        .version(resolvedVersion)
                        .license(new License()
                                .name("MIT 3.0")
                                .url("https://demo.fortuneboot.com/")
                        )
                )
//            .externalDocs(new ExternalDocumentation()
//                .description("FortuneBoot后台管理系统接口文档")
                //.url("https://juejin.cn/column/7159946528827080734"));
//                .url(""))
                ;
    }

}
