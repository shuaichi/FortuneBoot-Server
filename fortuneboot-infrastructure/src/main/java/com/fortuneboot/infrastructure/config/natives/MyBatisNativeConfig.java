package com.fortuneboot.infrastructure.config.natives;

import com.baomidou.mybatisplus.annotation.IEnum;
import com.baomidou.mybatisplus.core.MybatisParameterHandler;
import com.baomidou.mybatisplus.core.MybatisXMLLanguageDriver;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.ISqlSegment;
import com.baomidou.mybatisplus.core.conditions.SharedString;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.segments.AbstractISegmentList;
import com.baomidou.mybatisplus.core.conditions.segments.GroupBySegmentList;
import com.baomidou.mybatisplus.core.conditions.segments.HavingSegmentList;
import com.baomidou.mybatisplus.core.conditions.segments.MergeSegments;
import com.baomidou.mybatisplus.core.conditions.segments.NormalSegmentList;
import com.baomidou.mybatisplus.core.conditions.segments.OrderBySegmentList;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.handlers.CompositeEnumTypeHandler;
import com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.core.toolkit.support.ColumnCache;
import com.baomidou.mybatisplus.core.toolkit.support.IdeaProxyLambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.LambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.ReflectLambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.core.toolkit.support.SerializedLambda;
import com.baomidou.mybatisplus.core.toolkit.support.ShadowLambdaMeta;
import com.baomidou.mybatisplus.extension.handlers.FastjsonTypeHandler;
import com.baomidou.mybatisplus.extension.handlers.GsonTypeHandler;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.plugins.pagination.PageDTO;
import com.baomidou.mybatisplus.extension.repository.AbstractRepository;
import com.baomidou.mybatisplus.extension.repository.CrudRepository;
import com.baomidou.mybatisplus.extension.repository.IRepository;
import com.baomidou.mybatisplus.extension.service.IService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.apache.commons.logging.LogFactory;
import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;
import org.apache.ibatis.cache.decorators.FifoCache;
import org.apache.ibatis.cache.decorators.LruCache;
import org.apache.ibatis.cache.decorators.SoftCache;
import org.apache.ibatis.cache.decorators.WeakCache;
import org.apache.ibatis.cache.impl.PerpetualCache;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.parameter.ParameterHandler;
import org.apache.ibatis.executor.resultset.ResultSetHandler;
import org.apache.ibatis.executor.statement.BaseStatementHandler;
import org.apache.ibatis.executor.statement.RoutingStatementHandler;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.javassist.util.proxy.ProxyFactory;
import org.apache.ibatis.javassist.util.proxy.RuntimeSupport;
import org.apache.ibatis.logging.Log;
import org.apache.ibatis.logging.commons.JakartaCommonsLoggingImpl;
import org.apache.ibatis.logging.jdk14.Jdk14LoggingImpl;
import org.apache.ibatis.logging.log4j2.Log4j2Impl;
import org.apache.ibatis.logging.nologging.NoLoggingImpl;
import org.apache.ibatis.logging.slf4j.Slf4jImpl;
import org.apache.ibatis.logging.stdout.StdOutImpl;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.apache.ibatis.reflection.TypeParameterResolver;
import org.apache.ibatis.reflection.wrapper.BaseWrapper;
import org.apache.ibatis.reflection.wrapper.BeanWrapper;
import org.apache.ibatis.reflection.wrapper.MapWrapper;
import org.apache.ibatis.reflection.wrapper.ObjectWrapper;
import org.apache.ibatis.scripting.defaults.RawLanguageDriver;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.mybatis.spring.mapper.MapperScannerConfigurer;
import org.springframework.aot.hint.ExecutableMode;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.beans.PropertyValue;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotContribution;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotProcessor;
import org.springframework.beans.factory.aot.BeanRegistrationExcludeFilter;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.ConstructorArgumentValues;
import org.springframework.beans.factory.support.MergedBeanDefinitionPostProcessor;
import org.springframework.beans.factory.support.RegisteredBean;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.ResolvableType;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.chrono.ChronoLocalDate;
import java.time.chrono.ChronoLocalDateTime;
import java.time.chrono.ChronoZonedDateTime;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalAmount;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Function;
import java.util.stream.Stream;

@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(MyBatisNativeConfig.MyBaitsRuntimeHintsRegistrar.class)
public class MyBatisNativeConfig {

    @Bean
    MyBatisBeanFactoryInitializationAotProcessor myBatisBeanFactoryInitializationAotProcessor() {
        return new MyBatisBeanFactoryInitializationAotProcessor();
    }

    @Bean
    static MyBatisMapperFactoryBeanPostProcessor myBatisMapperFactoryBeanPostProcessor() {
        return new MyBatisMapperFactoryBeanPostProcessor();
    }

    static class MyBaitsRuntimeHintsRegistrar implements RuntimeHintsRegistrar {

        private static final MemberCategory[] FULL_REFLECTION = new MemberCategory[]{
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.INVOKE_DECLARED_METHODS,
                MemberCategory.ACCESS_PUBLIC_FIELDS,
                MemberCategory.ACCESS_DECLARED_FIELDS
        };

        private static final MemberCategory[] JDK_PUBLIC_REFLECTION = new MemberCategory[]{
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.ACCESS_PUBLIC_FIELDS
        };

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            Stream.of(RawLanguageDriver.class,
                    XMLLanguageDriver.class, MybatisXMLLanguageDriver.class,
                    RuntimeSupport.class,
                    ProxyFactory.class,
                    Slf4jImpl.class,
                    Log.class,
                    JakartaCommonsLoggingImpl.class,
                    Log4j2Impl.class,
                    Jdk14LoggingImpl.class,
                    StdOutImpl.class,
                    NoLoggingImpl.class,
                    SqlSession.class,
                    SqlSessionFactory.class,
                    SqlSessionTemplate.class,
                    PerpetualCache.class,
                    FifoCache.class,
                    LruCache.class,
                    SoftCache.class,
                    WeakCache.class,
                    SqlSessionFactoryBean.class, MybatisSqlSessionFactoryBean.class,
                    ArrayList.class,
                    HashMap.class,
                    TreeSet.class,
                    HashSet.class,
                    SystemMetaObject.class,
                    MetaObject.class,
                    ObjectWrapper.class,
                    MapWrapper.class,
                    BeanWrapper.class,
                    BaseWrapper.class
            ).forEach(x -> hints.reflection().registerType(x, MemberCategory.values()));
            Stream.of(
                    "org/apache/ibatis/builder/xml/*.dtd",
                    "org/apache/ibatis/builder/xml/*.xsd"
            ).forEach(hints.resources()::registerPattern);

            // 【工程约束 / 防误报】MyBatis-Plus LambdaUtils.extract 同时存在两条路径：
            // 1) 反射调用捕获 Lambda 实例上的 writeReplace() 获取 java.lang.invoke.SerializedLambda -> ReflectLambdaMeta；
            // 2) 回退路径通过 ObjectOutputStream 序列化并替换为 com.baomidou.mybatisplus.core.toolkit.support.SerializedLambda -> ShadowLambdaMeta。
            // GraalVM 25 下不仅需要注册序列化元数据，还必须显式赋予构造函数、方法、字段及数组反射权限。
            hints.serialization().registerType(SerializedLambda.class);
            hints.serialization().registerType(SFunction.class);
            hints.serialization().registerType(java.lang.invoke.SerializedLambda.class);
            Stream.of(
                    SFunction.class,
                    SerializedLambda.class,
                    java.lang.invoke.SerializedLambda.class,
                    LambdaUtils.class,
                    ColumnCache.class,
                    LambdaMeta.class,
                    ReflectLambdaMeta.class,
                    ShadowLambdaMeta.class,
                    IdeaProxyLambdaMeta.class,
                    TableInfo.class,
                    TableFieldInfo.class,
                    TableInfoHelper.class
            ).forEach(type -> registerWithArrays(hints, type, FULL_REFLECTION));

            hints.proxies().registerJdkProxy(StatementHandler.class);
            hints.proxies().registerJdkProxy(Executor.class);
            hints.proxies().registerJdkProxy(ResultSetHandler.class);
            hints.proxies().registerJdkProxy(ParameterHandler.class);

            // 注册 MyBatis-Plus Wrapper 动态 SQL 片段、分页模型及拦截器反射与数组元数据
            Stream.of(
                    AbstractWrapper.class,
                    LambdaQueryWrapper.class,
                    LambdaUpdateWrapper.class,
                    UpdateWrapper.class,
                    QueryWrapper.class,
                    MergeSegments.class,
                    AbstractISegmentList.class,
                    NormalSegmentList.class,
                    GroupBySegmentList.class,
                    HavingSegmentList.class,
                    OrderBySegmentList.class,
                    ISqlSegment.class,
                    SharedString.class,
                    Page.class,
                    PageDTO.class,
                    OrderItem.class,
                    IPage.class,
                    MybatisPlusInterceptor.class,
                    PaginationInnerInterceptor.class,
                    BlockAttackInnerInterceptor.class,
                    OptimisticLockerInnerInterceptor.class,
                    AbstractRepository.class,
                    CrudRepository.class,
                    IRepository.class,
                    ServiceImpl.class,
                    IService.class
            ).forEach(type -> registerWithArrays(hints, type, FULL_REFLECTION));

            hints.reflection().registerType(BoundSql.class, FULL_REFLECTION);
            hints.reflection().registerType(RoutingStatementHandler.class, MemberCategory.ACCESS_DECLARED_FIELDS);
            hints.reflection().registerType(BaseStatementHandler.class, MemberCategory.ACCESS_DECLARED_FIELDS);
            hints.reflection().registerType(MybatisParameterHandler.class, MemberCategory.ACCESS_DECLARED_FIELDS);

            hints.reflection().registerType(IEnum.class, MemberCategory.INVOKE_PUBLIC_METHODS);
            // register typeHandler
            hints.reflection().registerType(CompositeEnumTypeHandler.class, FULL_REFLECTION);
            hints.reflection().registerType(FastjsonTypeHandler.class, FULL_REFLECTION);
            hints.reflection().registerType(GsonTypeHandler.class, FULL_REFLECTION);
            hints.reflection().registerType(JacksonTypeHandler.class, FULL_REFLECTION);
            hints.reflection().registerType(MybatisEnumTypeHandler.class, FULL_REFLECTION);

            registerJdkOgnlAndValueTypes(hints);

            // 报错找不到 getSqlSessionFactory
            try {
                hints.reflection().registerMethod(SqlSessionTemplate.class.getMethod("getSqlSessionFactory"), ExecutableMode.INVOKE);
            } catch (NoSuchMethodException e) {
                throw new RuntimeException(e);
            }
        }

        private void registerWithArrays(RuntimeHints hints, Class<?> type, MemberCategory... categories) {
            if (type == null || type.isPrimitive() || type == void.class || type == Void.TYPE) {
                return;
            }
            hints.reflection().registerType(type, categories);
            if (!type.isArray()) {
                Class<?> array1d = type.arrayType();
                hints.reflection().registerType(array1d);
                hints.reflection().registerType(array1d.arrayType());
            }
        }

        /**
         * 【工程约束 / 防误报】GraalVM 25 严格可达性模式下：
         * 1) MyBatis OGNL 反射调用 JDK 集合接口（如 {@code Collection#isEmpty()}）与不可变集合需要显式注册接口和运行时类；
         * 2) Jackson 3 序列化 {@code List.of(...)} / {@code Stream.toList()} / {@code Set.of()} 等包含 {@code E...}
         *    变长参数构造器的集合，以及 Hutool {@code ArrayUtil.newArray} 创建数组时，会调用 {@code Array.newInstance(E.class, 0)}，
         *    因此所有 JDK 集合/标量/时间/数值类型必须同步注册 {@code T[]} 与 {@code T[][]} 数组类型，以及全部 8 种基本类型一维/二维数组；
         * 3) Hutool 5.8 {@code RecordUtil} 在 Java 14+ 下通过反射加载 {@code java.lang.reflect.RecordComponent}，必须一并注册。
         */
        private void registerJdkOgnlAndValueTypes(RuntimeHints hints) {
            // 0. 8 种 Java 基本类型的一维与二维数组
            Stream.of(
                    boolean[].class, byte[].class, short[].class, char[].class,
                    int[].class, long[].class, float[].class, double[].class,
                    boolean[][].class, byte[][].class, short[][].class, char[][].class,
                    int[][].class, long[][].class, float[][].class, double[][].class
            ).forEach(arrType -> hints.reflection().registerType(arrType));

            // 1. JDK 集合与迭代核心接口 + 常用集合实现类（同步注册 T[] / T[][]）
            Stream.of(
                    Iterable.class,
                    Iterator.class,
                    ListIterator.class,
                    Collection.class,
                    List.class,
                    Set.class,
                    SortedSet.class,
                    NavigableSet.class,
                    Queue.class,
                    Deque.class,
                    Map.class,
                    Map.Entry.class,
                    SortedMap.class,
                    NavigableMap.class,
                    RandomAccess.class,
                    AbstractCollection.class,
                    AbstractList.class,
                    AbstractSequentialList.class,
                    AbstractSet.class,
                    AbstractQueue.class,
                    AbstractMap.class,
                    ArrayList.class,
                    LinkedList.class,
                    ArrayDeque.class,
                    PriorityQueue.class,
                    Vector.class,
                    HashSet.class,
                    LinkedHashSet.class,
                    TreeSet.class,
                    EnumSet.class,
                    HashMap.class,
                    LinkedHashMap.class,
                    TreeMap.class,
                    IdentityHashMap.class,
                    WeakHashMap.class,
                    EnumMap.class,
                    Properties.class,
                    Hashtable.class,
                    ConcurrentMap.class,
                    ConcurrentHashMap.class,
                    CopyOnWriteArrayList.class,
                    CopyOnWriteArraySet.class
            ).forEach(type -> registerWithArrays(hints, type, JDK_PUBLIC_REFLECTION));

            // 2. JDK 内部包级私有不可变集合与包装集合（通过运行时实例动态取 getClass()，无需编译期 --add-opens）
            Set<Class<?>> runtimeCollectionClasses = new LinkedHashSet<>(Arrays.asList(
                    Arrays.asList(1).getClass(),
                    List.of().getClass(),
                    List.of(1).getClass(),
                    List.of(1, 2).getClass(),
                    List.of(1, 2, 3).getClass(),
                    Stream.of(1).toList().getClass(),
                    List.of(1, 2, 3).subList(0, 1).getClass(),
                    Set.of().getClass(),
                    Set.of(1).getClass(),
                    Set.of(1, 2).getClass(),
                    Set.of(1, 2, 3).getClass(),
                    Map.of().getClass(),
                    Map.of(1, 1).getClass(),
                    Map.of(1, 1, 2, 2).getClass(),
                    Map.entry(1, 1).getClass(),
                    Collections.emptyList().getClass(),
                    Collections.emptySet().getClass(),
                    Collections.emptySortedSet().getClass(),
                    Collections.emptyNavigableSet().getClass(),
                    Collections.emptyMap().getClass(),
                    Collections.emptySortedMap().getClass(),
                    Collections.emptyNavigableMap().getClass(),
                    Collections.emptyIterator().getClass(),
                    Collections.emptyListIterator().getClass(),
                    Collections.singletonList(1).getClass(),
                    Collections.singleton(1).getClass(),
                    Collections.singletonMap(1, 1).getClass(),
                    Collections.unmodifiableCollection(new ArrayList<>()).getClass(),
                    Collections.unmodifiableList(new ArrayList<>()).getClass(),
                    Collections.unmodifiableList(new LinkedList<>()).getClass(),
                    Collections.unmodifiableSet(new HashSet<>()).getClass(),
                    Collections.unmodifiableSortedSet(new TreeSet<>()).getClass(),
                    Collections.unmodifiableNavigableSet(new TreeSet<>()).getClass(),
                    Collections.unmodifiableMap(new HashMap<>()).getClass(),
                    Collections.unmodifiableSortedMap(new TreeMap<>()).getClass(),
                    Collections.unmodifiableNavigableMap(new TreeMap<>()).getClass(),
                    Collections.synchronizedCollection(new ArrayList<>()).getClass(),
                    Collections.synchronizedList(new ArrayList<>()).getClass(),
                    Collections.synchronizedSet(new HashSet<>()).getClass(),
                    Collections.synchronizedMap(new HashMap<>()).getClass(),
                    new HashMap<>(Map.of(1, 1)).keySet().getClass(),
                    new HashMap<>(Map.of(1, 1)).values().getClass(),
                    new HashMap<>(Map.of(1, 1)).entrySet().getClass(),
                    new LinkedHashMap<>(Map.of(1, 1)).keySet().getClass(),
                    new LinkedHashMap<>(Map.of(1, 1)).values().getClass(),
                    new LinkedHashMap<>(Map.of(1, 1)).entrySet().getClass()
            ));
            for (Class<?> runtimeClass : runtimeCollectionClasses) {
                hints.reflection().registerType(runtimeClass,
                        MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                        MemberCategory.INVOKE_PUBLIC_METHODS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_PUBLIC_FIELDS);
            }

            // 3. JDK 常用标量、Record、字符串、数值、日期时间、IO/网络与异常类型（同步注册 T[] / T[][]）
            Stream.of(
                    Object.class,
                    Class.class,
                    Record.class,
                    RecordComponent.class,
                    Void.class,
                    Comparable.class,
                    CharSequence.class,
                    String.class,
                    StringBuilder.class,
                    StringBuffer.class,
                    Enum.class,
                    Number.class,
                    Boolean.class,
                    Byte.class,
                    Short.class,
                    Integer.class,
                    Long.class,
                    Float.class,
                    Double.class,
                    Character.class,
                    BigDecimal.class,
                    BigInteger.class,
                    RoundingMode.class,
                    MathContext.class,
                    Optional.class,
                    OptionalInt.class,
                    OptionalLong.class,
                    OptionalDouble.class,
                    UUID.class,
                    Locale.class,
                    Currency.class,
                    TimeZone.class,
                    Date.class,
                    Calendar.class,
                    GregorianCalendar.class,
                    java.sql.Date.class,
                    java.sql.Time.class,
                    java.sql.Timestamp.class,
                    Temporal.class,
                    TemporalAccessor.class,
                    TemporalAmount.class,
                    ChronoLocalDate.class,
                    ChronoLocalDateTime.class,
                    ChronoZonedDateTime.class,
                    LocalDate.class,
                    LocalTime.class,
                    LocalDateTime.class,
                    Year.class,
                    Month.class,
                    YearMonth.class,
                    MonthDay.class,
                    DayOfWeek.class,
                    Instant.class,
                    Duration.class,
                    Period.class,
                    ZoneId.class,
                    ZoneOffset.class,
                    ZonedDateTime.class,
                    OffsetDateTime.class,
                    OffsetTime.class,
                    File.class,
                    Path.class,
                    URI.class,
                    URL.class,
                    InetAddress.class,
                    InetSocketAddress.class,
                    Throwable.class,
                    Exception.class,
                    RuntimeException.class,
                    StackTraceElement.class
            ).forEach(type -> registerWithArrays(hints, type, JDK_PUBLIC_REFLECTION));
        }
    }

    static class MyBatisBeanFactoryInitializationAotProcessor
            implements BeanFactoryInitializationAotProcessor, BeanRegistrationExcludeFilter {

        private final Set<Class<?>> excludeClasses = new HashSet<>();

        MyBatisBeanFactoryInitializationAotProcessor() {
            excludeClasses.add(MapperScannerConfigurer.class);
        }

        @Override
        public boolean isExcludedFromAotProcessing(RegisteredBean registeredBean) {
            return excludeClasses.contains(registeredBean.getBeanClass());
        }

        @Override
        public BeanFactoryInitializationAotContribution processAheadOfTime(ConfigurableListableBeanFactory beanFactory) {
            String[] beanNames = beanFactory.getBeanNamesForType(MapperFactoryBean.class);
            if (beanNames.length == 0) {
                return null;
            }
            return (context, code) -> {
                RuntimeHints hints = context.getRuntimeHints();
                for (String beanName : beanNames) {
                    BeanDefinition beanDefinition = beanFactory.getBeanDefinition(beanName.substring(1));
                    PropertyValue mapperInterface = beanDefinition.getPropertyValues().getPropertyValue("mapperInterface");
                    if (mapperInterface != null && mapperInterface.getValue() != null) {
                        Class<?> mapperInterfaceType = (Class<?>) mapperInterface.getValue();
                        if (mapperInterfaceType != null) {
                            registerReflectionTypeIfNecessary(mapperInterfaceType, hints);
                            hints.proxies().registerJdkProxy(mapperInterfaceType);
                            hints.resources()
                                    .registerPattern(mapperInterfaceType.getName().replace('.', '/').concat(".xml"));
                            registerMapperRelationships(mapperInterfaceType, hints);
                        }
                    }
                }
            };
        }

        private void registerMapperRelationships(Class<?> mapperInterfaceType, RuntimeHints hints) {
            Method[] methods = ReflectionUtils.getAllDeclaredMethods(mapperInterfaceType);
            for (Method method : methods) {
                if (method.getDeclaringClass() != Object.class) {
                    ReflectionUtils.makeAccessible(method);
                    registerSqlProviderTypes(method, hints, SelectProvider.class, SelectProvider::value, SelectProvider::type);
                    registerSqlProviderTypes(method, hints, InsertProvider.class, InsertProvider::value, InsertProvider::type);
                    registerSqlProviderTypes(method, hints, UpdateProvider.class, UpdateProvider::value, UpdateProvider::type);
                    registerSqlProviderTypes(method, hints, DeleteProvider.class, DeleteProvider::value, DeleteProvider::type);
                    MyBatisMapperTypeUtils.resolveReturnClasses(mapperInterfaceType, method)
                            .forEach(x -> registerReflectionTypeIfNecessary(x, hints));
                    MyBatisMapperTypeUtils.resolveParameterClasses(mapperInterfaceType, method)
                            .forEach(x -> registerReflectionTypeIfNecessary(x, hints));
                }
            }
        }

        @SafeVarargs
        private <T extends Annotation> void registerSqlProviderTypes(
                Method method, RuntimeHints hints, Class<T> annotationType, Function<T, Class<?>>... providerTypeResolvers) {
            for (T annotation : method.getAnnotationsByType(annotationType)) {
                for (Function<T, Class<?>> providerTypeResolver : providerTypeResolvers) {
                    registerReflectionTypeIfNecessary(providerTypeResolver.apply(annotation), hints);
                }
            }
        }

        private void registerReflectionTypeIfNecessary(Class<?> type, RuntimeHints hints) {
            if (type != null && !type.isPrimitive() && type != void.class && !type.getName().startsWith("java")) {
                hints.reflection().registerType(type, MemberCategory.values());
                if (!type.isArray()) {
                    hints.reflection().registerType(type.arrayType());
                }
            }
        }

    }

    static class MyBatisMapperTypeUtils {
        private MyBatisMapperTypeUtils() {
            // NOP
        }

        static Set<Class<?>> resolveReturnClasses(Class<?> mapperInterface, Method method) {
            Type resolvedReturnType = TypeParameterResolver.resolveReturnType(method, mapperInterface);
            Set<Class<?>> result = new LinkedHashSet<>();
            collectClasses(resolvedReturnType, method.getReturnType(), result);
            return result;
        }

        static Set<Class<?>> resolveParameterClasses(Class<?> mapperInterface, Method method) {
            Set<Class<?>> result = new LinkedHashSet<>();
            for (Type paramType : TypeParameterResolver.resolveParamTypes(method, mapperInterface)) {
                collectClasses(paramType, paramType instanceof Class ? (Class<?>) paramType : Object.class, result);
            }
            return result;
        }

        private static void collectClasses(Type src, Class<?> fallback, Set<Class<?>> collector) {
            if (src instanceof Class<?> clazz) {
                collector.add(clazz.isArray() ? clazz.getComponentType() : clazz);
                return;
            }
            if (src instanceof ParameterizedType parameterizedType) {
                if (parameterizedType.getRawType() instanceof Class<?> rawClass) {
                    collector.add(rawClass);
                }
                for (Type actualType : parameterizedType.getActualTypeArguments()) {
                    collectClasses(actualType, null, collector);
                }
                return;
            }
            if (src instanceof WildcardType wildcardType) {
                for (Type upperBound : wildcardType.getUpperBounds()) {
                    collectClasses(upperBound, null, collector);
                }
                return;
            }
            if (fallback != null) {
                collector.add(fallback);
            }
        }

    }

    static class MyBatisMapperFactoryBeanPostProcessor implements MergedBeanDefinitionPostProcessor, BeanFactoryAware {

        private static final org.apache.commons.logging.Log LOG = LogFactory.getLog(
                MyBatisMapperFactoryBeanPostProcessor.class);

        private static final String MAPPER_FACTORY_BEAN = "org.mybatis.spring.mapper.MapperFactoryBean";

        private ConfigurableBeanFactory beanFactory;

        @Override
        public void setBeanFactory(BeanFactory beanFactory) {
            this.beanFactory = (ConfigurableBeanFactory) beanFactory;
        }

        @Override
        public void postProcessMergedBeanDefinition(RootBeanDefinition beanDefinition, Class<?> beanType, String beanName) {
            if (ClassUtils.isPresent(MAPPER_FACTORY_BEAN, this.beanFactory.getBeanClassLoader())) {
                resolveMapperFactoryBeanTypeIfNecessary(beanDefinition);
            }
        }

        private void resolveMapperFactoryBeanTypeIfNecessary(RootBeanDefinition beanDefinition) {
            if (!beanDefinition.hasBeanClass() || !MapperFactoryBean.class.isAssignableFrom(beanDefinition.getBeanClass())) {
                return;
            }
            if (beanDefinition.getResolvableType().hasUnresolvableGenerics()) {
                Class<?> mapperInterface = getMapperInterface(beanDefinition);
                if (mapperInterface != null) {
                    // Exposes a generic type information to context for prevent early initializing
                    ConstructorArgumentValues constructorArgumentValues = new ConstructorArgumentValues();
                    constructorArgumentValues.addGenericArgumentValue(mapperInterface);
                    beanDefinition.setConstructorArgumentValues(constructorArgumentValues);
                    beanDefinition.setTargetType(ResolvableType.forClassWithGenerics(beanDefinition.getBeanClass(), mapperInterface));
                }
            }
        }

        private Class<?> getMapperInterface(RootBeanDefinition beanDefinition) {
            try {
                return (Class<?>) beanDefinition.getPropertyValues().get("mapperInterface");
            } catch (Exception e) {
                LOG.debug("Fail getting mapper interface type.", e);
                return null;
            }
        }

    }
}
