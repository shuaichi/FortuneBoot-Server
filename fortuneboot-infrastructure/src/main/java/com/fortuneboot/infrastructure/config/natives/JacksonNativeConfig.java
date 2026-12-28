package com.fortuneboot.infrastructure.config.natives;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeHint;
import org.springframework.aot.hint.TypeReference;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotContribution;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.Ordered;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.util.ClassUtils;

import java.io.IOException;
import java.util.List;

/**
 * 项目业务类与 OpenAPI/Jackson 模型全量反射及数组实例化可达性注册。
 *
 * @author zhangchi118
 * @date 2026/1/9 13:15
 **/
@Slf4j
@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(JacksonNativeConfig.JacksonReflectionRegistrar.class)
public class JacksonNativeConfig {

    /**
     * 【工程约束 / 防误报】在 AOT 阶段末尾（LOWEST_PRECEDENCE）统一遍历所有已注册进 RuntimeHints 的反射类型
     * （包括 Spring AOT 动态生成的 $$SpringCGLIB$$0 作用域代理类、Spring Security / SpringDoc / Jackson / 第三方组件类），
     * 自动为其补齐一维数组 {@code T[]} 元数据，彻底防止 Jackson 3 {@code ArrayType.construct -> Array.newInstance(T, 0)}
     * 在 GraalVM 25 下抛出 {@code MissingReflectionRegistrationError}。
     */
    @Bean
    static BeanFactoryInitializationAotProcessor arrayReachabilityAotPostProcessor() {
        return new ArrayReachabilityAotPostProcessor();
    }

    static class ArrayReachabilityAotPostProcessor implements BeanFactoryInitializationAotProcessor, Ordered {

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }

        @Override
        public BeanFactoryInitializationAotContribution processAheadOfTime(ConfigurableListableBeanFactory beanFactory) {
            return (generationContext, beanFactoryInitializationCode) -> {
                RuntimeHints hints = generationContext.getRuntimeHints();
                List<String> registeredTypeNames = hints.reflection().typeHints()
                        .map(TypeHint::getType)
                        .map(TypeReference::getName)
                        .toList();
                for (String typeName : registeredTypeNames) {
                    if (typeName == null
                            || typeName.isEmpty()
                            || typeName.endsWith("]")
                            || "void".equals(typeName)
                            || "java.lang.Void".equals(typeName)) {
                        continue;
                    }
                    try {
                        hints.reflection().registerType(TypeReference.of(typeName + "[]"));
                    } catch (IllegalStateException e) {
                        log.debug("Skip registering array hint for {}: {}", typeName, e.getMessage());
                    }
                }
            };
        }
    }

    public static class JacksonReflectionRegistrar implements RuntimeHintsRegistrar {

        private static final List<String> SCAN_PATTERNS = List.of(
                "classpath*:com/fortuneboot/**/*.class",
                "classpath*:io/swagger/v3/oas/models/**/*.class"
        );

        private static final String GRAAL_HOSTED_FEATURE =
                "com.fortuneboot.infrastructure.config.natives.MybatisPlusNativeFeature";

        private static final MemberCategory[] FULL_PROJECT_REFLECTION = new MemberCategory[]{
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.INVOKE_DECLARED_METHODS,
                MemberCategory.ACCESS_PUBLIC_FIELDS,
                MemberCategory.ACCESS_DECLARED_FIELDS,
                MemberCategory.PUBLIC_CLASSES,
                MemberCategory.DECLARED_CLASSES
        };

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            // 【工程约束 / 防误报】
            // 1) 原先使用的 ClassPathScanningCandidateComponentProvider(false) 仅保留 isIndependent() && isConcrete() 的类，
            //    会静默丢弃 abstract 父类（如 AbstractQuery / AbstractPageQuery）、@interface 注解（如 @ExcelColumn / @ExcelSheet）
            //    以及匿名枚举常量内部类；因此必须基于字节码资源全扫描。
            // 2) Spring Boot 4 升级到 Jackson 3 (tools.jackson.databind) 后，序列化任何由 List.of() / Stream.toList() / Set.of() /
            //    Arrays.asList() 生成的集合（如 List<FortuneLineVo>、List<FortuneTagVo>），或内省 HashMap 子类（如 Hutool Tree）的
            //    Node[] 字段与 Spring AOP/CGLIB 代理的 Callback[] / Advisor[] 字段时，POJOPropertiesCollector 会触发
            //    ArrayType.construct() -> java.lang.reflect.Array.newInstance(E.class, 0)。
            //    在 GraalVM 25 严格模式下，仅注册元素类 E 不足以允许反射创建 E[]，必须同时显式注册一维数组 E[] 与二维数组 E[][]。
            ClassLoader effectiveLoader = classLoader != null ? classLoader : ClassUtils.getDefaultClassLoader();
            if (effectiveLoader == null) {
                effectiveLoader = JacksonReflectionRegistrar.class.getClassLoader();
            }
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(effectiveLoader);
            CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);

            for (String pattern : SCAN_PATTERNS) {
                scanAndRegisterPattern(pattern, resolver, readerFactory, effectiveLoader, hints);
            }

            // 注册 Jackson 3 核心节点/反序列化器、JDK Map 内部节点数组（Hutool Tree extends LinkedHashMap 内省必经）及 Spring AOP 代理字段类型
            String[] extraJacksonIntrospectedTypes = new String[]{
                    "tools.jackson.databind.JsonNode",
                    "tools.jackson.databind.node.ObjectNode",
                    "tools.jackson.databind.node.ArrayNode",
                    "tools.jackson.databind.node.ValueNode",
                    "tools.jackson.databind.deser.jdk.StringDeserializer",
                    "java.util.HashMap$Node",
                    "java.util.LinkedHashMap$Entry",
                    "java.util.TreeMap$Entry",
                    "java.util.concurrent.ConcurrentHashMap$Node",
                    "org.springframework.aop.Advisor",
                    "org.springframework.cglib.proxy.Callback"
            };
            for (String typeName : extraJacksonIntrospectedTypes) {
                registerTypeAndArraysByName(hints, typeName, typeName.startsWith("java."));
            }
        }

        private void scanAndRegisterPattern(
                String pattern,
                PathMatchingResourcePatternResolver resolver,
                CachingMetadataReaderFactory readerFactory,
                ClassLoader effectiveLoader,
                RuntimeHints hints) {
            try {
                Resource[] resources = resolver.getResources(pattern);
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
                        hints.reflection().registerType(TypeReference.of(className + "[]"));
                        hints.reflection().registerType(TypeReference.of(className + "[][]"));
                    } catch (ClassNotFoundException | LinkageError e) {
                        log.debug("Skip registering native reflection hint for class {}: {}", className, e.getMessage());
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException("扫描字节码注册 Native 反射与数组元数据失败: " + pattern, e);
            }
        }

        private void registerTypeAndArraysByName(RuntimeHints hints, String className, boolean jdkInternal) {
            if (jdkInternal) {
                hints.reflection().registerType(TypeReference.of(className),
                        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                        MemberCategory.INVOKE_PUBLIC_METHODS,
                        MemberCategory.ACCESS_PUBLIC_FIELDS);
            } else {
                hints.reflection().registerType(TypeReference.of(className), FULL_PROJECT_REFLECTION);
            }
            hints.reflection().registerType(TypeReference.of(className + "[]"));
            hints.reflection().registerType(TypeReference.of(className + "[][]"));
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