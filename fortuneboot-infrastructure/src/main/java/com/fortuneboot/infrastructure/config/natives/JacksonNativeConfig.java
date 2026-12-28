package com.fortuneboot.infrastructure.config.natives;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.util.ClassUtils;

import java.io.IOException;

/**
 * 项目业务类全量反射可达性注册（覆盖 Jackson、Hutool BeanUtil、MyBatis OGNL、CustomExcelUtil 及自定义注解）。
 *
 * @author zhangchi118
 * @date 2026/1/9 13:15
 **/
@Slf4j
@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(JacksonNativeConfig.JacksonReflectionRegistrar.class)
public class JacksonNativeConfig {

    public static class JacksonReflectionRegistrar implements RuntimeHintsRegistrar {

        private static final String CLASS_PATTERN = "classpath*:com/fortuneboot/**/*.class";
        private static final String GRAAL_HOSTED_FEATURE =
                "com.fortuneboot.infrastructure.config.natives.MybatisPlusNativeFeature";

        private static final MemberCategory[] FULL_PROJECT_REFLECTION = new MemberCategory[]{
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.INVOKE_DECLARED_METHODS,
                MemberCategory.ACCESS_PUBLIC_FIELDS,
                MemberCategory.ACCESS_DECLARED_FIELDS
        };

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            // 【工程约束 / 防误报】原先使用的 ClassPathScanningCandidateComponentProvider(false) 默认仅保留
            // isIndependent() && isConcrete() 的类，会静默丢弃所有 abstract 父类（如 AbstractQuery / AbstractPageQuery /
            // AbstractLambdaQuery）、接口与 @interface 注解（如 @ExcelColumn / @ExcelSheet / BasicEnum / @AccessLog /
            // @RateLimit / @Unrepeatable）以及枚举匿名常量内部类。GraalVM 25 严格反射模式下访问父类字段/Getter 或读取自定义注解属性
            // 均会抛 MissingReflectionRegistrationError，因此必须直接基于字节码资源扫描 com.fortuneboot 全包。
            // 同时，Spring 7 的 ReflectionHints.registerType(Class<?>) 在 clazz.getCanonicalName() == null 时
            // （如枚举常量匿名子类 FinanceOrderTypeEnum$1 或方法内局部 record）会静默跳过，需回退使用 TypeReference.of(className)。
            ClassLoader effectiveLoader = classLoader != null ? classLoader : ClassUtils.getDefaultClassLoader();
            if (effectiveLoader == null) {
                effectiveLoader = JacksonReflectionRegistrar.class.getClassLoader();
            }
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(effectiveLoader);
            CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);

            try {
                Resource[] resources = resolver.getResources(CLASS_PATTERN);
                for (Resource resource : resources) {
                    if (!resource.isReadable()) {
                        continue;
                    }
                    MetadataReader metadataReader = readerFactory.getMetadataReader(resource);
                    String className = metadataReader.getClassMetadata().getClassName();
                    if (shouldSkipClass(className)) {
                        continue;
                    }
                    try {
                        Class<?> clazz = Class.forName(className, false, effectiveLoader);
                        if (clazz.getCanonicalName() != null) {
                            hints.reflection().registerType(clazz, FULL_PROJECT_REFLECTION);
                        } else {
                            hints.reflection().registerType(TypeReference.of(className), FULL_PROJECT_REFLECTION);
                        }
                    } catch (ClassNotFoundException | LinkageError e) {
                        log.debug("Skip registering native reflection hint for class {}: {}", className, e.getMessage());
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException("扫描 com.fortuneboot 字节码注册 Native 反射元数据失败", e);
            }
        }

        private boolean shouldSkipClass(String className) {
            return className.endsWith("package-info")
                    || className.endsWith("module-info")
                    || GRAAL_HOSTED_FEATURE.equals(className)
                    || className.contains("__BeanDefinitions")
                    || className.contains("__Autowiring")
                    || className.contains("__BeanFactoryRegistrations")
                    || className.contains("__TestContext")
                    || className.contains("$$SpringCGLIB$$");
        }
    }
}