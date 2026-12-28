package com.fortuneboot.infrastructure.config.natives;

import com.baomidou.mybatisplus.core.metadata.MapperProxyMetadata;
import com.baomidou.mybatisplus.core.override.MybatisMapperProxy;
import com.baomidou.mybatisplus.core.toolkit.support.IdeaProxyLambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.ReflectLambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.SerializedLambda;
import com.baomidou.mybatisplus.core.toolkit.support.ShadowLambdaMeta;
import com.baomidou.mybatisplus.extension.repository.AbstractRepository;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.oracle.svm.core.annotate.AutomaticFeature;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.graalvm.nativeimage.hosted.RuntimeSerialization;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReader;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * GraalVM Native Image 编译期 Feature：注册 MyBatis-Plus SFunction Lambda 捕获类与核心代理反射。
 *
 * @author zhangchi118
 * @date 2026/1/8 23:35
 **/
@AutomaticFeature
public class MybatisPlusNativeFeature implements Feature {

    private static final Logger log = LoggerFactory.getLogger(MybatisPlusNativeFeature.class);
    private static final String CLASS_PATTERN = "classpath*:com/fortuneboot/**/*.class";

    @Override
    public void duringSetup(DuringSetupAccess access) {
        Set<Class<?>> lambdaClasses = scanLambdaCapturingClasses(access);
        for (Class<?> clazz : lambdaClasses) {
            RuntimeSerialization.registerLambdaCapturingClass(clazz);
        }
        RuntimeSerialization.register(
                SerializedLambda.class,
                java.lang.invoke.SerializedLambda.class,
                Object[].class
        );
        log.info("[Native][LambdaRegister] 成功注册了 {} 个可能会使用 Lambda 表达式的类", lambdaClasses.size());
    }

    /**
     * 【工程约束 / 防误报】原先的 ClassPathScanningCandidateComponentProvider(false) 会过滤掉 abstract 类与 interface，
     * 导致使用 LambdaQueryWrapper 的抽象基类（如 AbstractLambdaQuery）和带有 default 方法的仓储接口（如 FortuneBillRepo）
     * 以及非独立内部类未被注册到 RuntimeSerialization.registerLambdaCapturingClass，运行时触发 SerializedLambda 解析失败。
     * 此处改用字节码资源全扫描，确保所有业务类、抽象基类、default 方法接口与内部类全部纳入 Lambda 捕获注册。
     */
    private Set<Class<?>> scanLambdaCapturingClasses(DuringSetupAccess access) {
        Set<Class<?>> result = new LinkedHashSet<>();
        try {
            ClassLoader appClassLoader = access.getApplicationClassLoader();
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(appClassLoader);
            CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
            Resource[] resources = resolver.getResources(CLASS_PATTERN);
            for (Resource resource : resources) {
                if (!resource.isReadable()) {
                    continue;
                }
                MetadataReader metadataReader = readerFactory.getMetadataReader(resource);
                String className = metadataReader.getClassMetadata().getClassName();
                if (className.endsWith("package-info")
                        || className.endsWith("module-info")
                        || MybatisPlusNativeFeature.class.getName().equals(className)
                        || className.contains("$$SpringCGLIB$$")) {
                    continue;
                }
                Class<?> clazz = access.findClassByName(className);
                if (clazz == null && appClassLoader != null) {
                    try {
                        clazz = Class.forName(className, false, appClassLoader);
                    } catch (ClassNotFoundException | LinkageError ignored) {
                        // ignore non-loadable compile-only classes
                    }
                }
                if (clazz != null && !clazz.isAnnotation() && !clazz.isPrimitive() && !clazz.isSynthetic()) {
                    result.add(clazz);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to scan lambda capturing classes", e);
        }
        return result;
    }

    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        register(MybatisMapperProxy.class);
        register(MapperProxyMetadata.class);
        register(AbstractRepository.class);
        register(ServiceImpl.class);
        register(SerializedLambda.class);
        register(ReflectLambdaMeta.class);
        register(ShadowLambdaMeta.class);
        register(IdeaProxyLambdaMeta.class);
    }

    private void register(Class<?> type) {
        RuntimeReflection.register(type);
        RuntimeReflection.register(type.getDeclaredConstructors());
        RuntimeReflection.register(type.getDeclaredMethods());
        RuntimeReflection.register(type.getDeclaredFields());
    }
}