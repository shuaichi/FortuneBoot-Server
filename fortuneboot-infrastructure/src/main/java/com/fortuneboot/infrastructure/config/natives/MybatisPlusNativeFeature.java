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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * GraalVM Native Image 编译期 Feature：注册 MyBatis-Plus SFunction Lambda 捕获类、核心代理及业务数组反射。
 *
 * @author zhangchi118
 * @date 2026/1/8 23:35
 **/
@AutomaticFeature
public class MybatisPlusNativeFeature implements Feature {

    private static final Logger log = LoggerFactory.getLogger(MybatisPlusNativeFeature.class);
    private static final String CLASS_PATTERN = "classpath*:com/fortuneboot/**/*.class";

    private Set<Class<?>> scannedProjectClasses = Collections.emptySet();

    @Override
    public void duringSetup(DuringSetupAccess access) {
        this.scannedProjectClasses = scanProjectClasses(access);
        int lambdaCount = 0;
        for (Class<?> clazz : this.scannedProjectClasses) {
            if (!clazz.isAnnotation()) {
                RuntimeSerialization.registerLambdaCapturingClass(clazz);
                lambdaCount++;
            }
        }
        RuntimeSerialization.register(
                SerializedLambda.class,
                java.lang.invoke.SerializedLambda.class,
                Object[].class
        );
        log.info("[Native][LambdaRegister] 成功注册了 {} 个可能会使用 Lambda 表达式的类", lambdaCount);
    }

    /**
     * 【工程约束 / 防误报】使用字节码全扫描覆盖所有具体类、abstract 抽象基类（如 AbstractLambdaQuery）、
     * 含 default 方法的接口（如 FortuneBillRepo）及内部类。
     */
    private Set<Class<?>> scanProjectClasses(FeatureAccess access) {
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
                if (clazz != null && !clazz.isPrimitive() && clazz != void.class && !clazz.isSynthetic()) {
                    result.add(clazz);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to scan project classes for GraalVM native feature", e);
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

        // 【工程约束 / 防误报】在 GraalVM Hosted Feature 层为全部业务类双重兜底注册一维/二维数组实例化能力（Array.newInstance）
        Set<Class<?>> classesToRegister = this.scannedProjectClasses.isEmpty()
                ? scanProjectClasses(access)
                : this.scannedProjectClasses;
        for (Class<?> clazz : classesToRegister) {
            RuntimeReflection.register(clazz);
            if (!clazz.isArray()) {
                Class<?> array1d = clazz.arrayType();
                RuntimeReflection.register(array1d, array1d.arrayType());
            }
        }
    }

    private void register(Class<?> type) {
        RuntimeReflection.register(type);
        if (!type.isArray()) {
            RuntimeReflection.register(type.arrayType());
        }
        RuntimeReflection.register(type.getDeclaredConstructors());
        RuntimeReflection.register(type.getDeclaredMethods());
        RuntimeReflection.register(type.getDeclaredFields());
    }
}