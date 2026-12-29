package com.fortuneboot.integrationTest;

import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.toolkit.SqlHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestContextAnnotationUtils;
import org.springframework.test.context.support.AbstractTestExecutionListener;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 多 @SpringBootTest 上下文共享 JVM 时同步 MyBatis-Plus ActiveRecord 静态 TableInfo 缓存。
 * <p>MyBatis-Plus {@link TableInfoHelper#getTableInfo(Class)} 会将 Model 子类（如 FortuneBillModel）直接缓存到
 * JVM 级 {@code TABLE_INFO_CACHE} 中，而在新 {@link SqlSessionFactory} 初始化时仅覆盖 Entity 父类条目而不驱逐子类条目，
 * 导致同一 Surefire JVM 切换不同 SQLite 测试上下文时 ActiveRecord {@code insert()/updateById()} 写入旧上下文数据源。
 */
public class MybatisPlusActiveRecordContextSyncListener extends AbstractTestExecutionListener {

    private static volatile Configuration lastSyncedConfiguration;

    /**
     * 【工程约束 / 防误报】当非 SpringBootTest 的离线门禁测试（如 FortuneMysqlDruidWallAndMapperGateTest）
     * 在内存中临时构造独立 MybatisSqlSessionFactoryBean 审计完 SQL 后，显式失效同步游标，
     * 确保后续复用的 @SpringBootTest 上下文在 beforeTestMethod 时强制将全部 Entity TableInfo 与 SqlHelper.FACTORY 重绑回主上下文。
     */
    public static synchronized void invalidateSyncState() {
        lastSyncedConfiguration = null;
    }

    @Override
    public int getOrder() {
        return 2500;
    }

    @Override
    public void beforeTestMethod(TestContext testContext) throws Exception {
        if (!TestContextAnnotationUtils.hasAnnotation(testContext.getTestClass(), SpringBootTest.class)) {
            return;
        }
        ApplicationContext applicationContext = testContext.getApplicationContext();
        SqlSessionFactory sqlSessionFactory = applicationContext.getBeanProvider(SqlSessionFactory.class).getIfAvailable();
        if (sqlSessionFactory == null) {
            return;
        }
        Configuration activeConfig = sqlSessionFactory.getConfiguration();
        if (activeConfig == lastSyncedConfiguration) {
            return;
        }
        syncTableInfoCache(sqlSessionFactory, activeConfig);
    }

    @SuppressWarnings("unchecked")
    private static synchronized void syncTableInfoCache(SqlSessionFactory sqlSessionFactory, Configuration activeConfig)
            throws ReflectiveOperationException {
        if (activeConfig == lastSyncedConfiguration) {
            return;
        }
        Field cacheField = TableInfoHelper.class.getDeclaredField("TABLE_INFO_CACHE");
        cacheField.setAccessible(true);
        Map<Class<?>, TableInfo> tableInfoCache = (Map<Class<?>, TableInfo>) cacheField.get(null);

        Map<Class<?>, String> entityNamespaces = new LinkedHashMap<>();
        for (TableInfo info : tableInfoCache.values()) {
            if (info != null && info.getEntityType() != null && info.getCurrentNamespace() != null) {
                entityNamespaces.putIfAbsent(info.getEntityType(), info.getCurrentNamespace());
            }
        }

        // 驱逐 Model 子类等非 Entity 直系键，避免子类命中旧上下文的 TableInfo 实例
        tableInfoCache.keySet().removeIf(clazz -> !entityNamespaces.containsKey(clazz));

        // 将全部 Entity TableInfo 重新绑定到当前激活上下文的 MyBatis Configuration
        for (Map.Entry<Class<?>, String> entry : entityNamespaces.entrySet()) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(activeConfig, entry.getValue());
            assistant.setCurrentNamespace(entry.getValue());
            TableInfoHelper.initTableInfo(assistant, entry.getKey());
        }
        SqlHelper.FACTORY = sqlSessionFactory;
        lastSyncedConfiguration = activeConfig;
    }
}
