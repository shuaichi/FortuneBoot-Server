package com.fortuneboot.audit;

import com.alibaba.druid.pool.DruidDataSource;
import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.sql.ast.statement.SQLAlterTableAddColumn;
import com.alibaba.druid.sql.ast.statement.SQLAlterTableItem;
import com.alibaba.druid.sql.ast.statement.SQLAlterTableStatement;
import com.alibaba.druid.sql.ast.statement.SQLColumnDefinition;
import com.alibaba.druid.sql.ast.statement.SQLCreateTableStatement;
import com.alibaba.druid.sql.ast.statement.SQLTableElement;
import com.alibaba.druid.wall.Violation;
import com.alibaba.druid.wall.WallCheckResult;
import com.alibaba.druid.wall.WallConfig;
import com.alibaba.druid.wall.spi.MySqlWallProvider;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.plugins.pagination.dialects.MySqlDialect;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.extension.toolkit.SqlHelper;
import com.fortuneboot.integrationTest.MybatisPlusActiveRecordContextSyncListener;
import com.fortuneboot.common.core.page.AbstractLambdaPageQuery;
import com.fortuneboot.common.core.page.AbstractQuery;
import com.fortuneboot.domain.entity.fortune.FortuneBillEntity;
import com.fortuneboot.domain.query.fortune.FortuneBillQuery;
import com.fortuneboot.domain.query.system.AllocatedRoleQuery;
import com.fortuneboot.domain.query.system.NoticeQuery;
import com.fortuneboot.domain.query.system.SearchUserQuery;
import com.fortuneboot.domain.query.system.UnallocatedRoleQuery;
import com.fortuneboot.domain.vo.fortune.include.BillTrendsQuery;
import com.fortuneboot.infrastructure.config.natives.ResourcesNativeConfig;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.Configuration;
import org.flywaydb.core.internal.parser.ParsingContext;
import org.flywaydb.core.internal.resource.classpath.ClassPathResource;
import org.flywaydb.core.internal.sqlscript.SqlStatement;
import org.flywaydb.core.internal.sqlscript.SqlStatementIterator;
import org.flywaydb.database.mysql.MySQLParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReader;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MySQL 生产模式 Druid WallFilter SQL 防火墙、双库 Mapper 无 SQL 注释、累积 DDL 表结构与 GraalVM 资源全量门禁测试。
 */
class FortuneMysqlDruidWallAndMapperGateTest {

    private static final String[] MYSQL_MIGRATIONS = {
            "V1.0.0__init_schema.sql",
            "V1.0.1__init_data.sql",
            "V1.1.0__goods_keeper_and_indexes.sql",
            "V1.1.6__display_config.sql",
            "V1.2.0__recurring_bill.sql",
            "V1.3.0__finance_order.sql",
            "V1.4.0__admin_flag.sql",
            "V1.5.0__login_token.sql",
            "V1.6.0__member.sql",
            "V1.7.0__balance_snapshot.sql",
            "V1.7.1__repair_bill_extra_category.sql",
            "V1.7.2__account_icon.sql",
            "V1.7.3__category_tag_member_payee_icon.sql",
            "V1.8.0__finance_order_ledger.sql",
            "V1.9.0__upgrade_v1_9_0.sql",
            "V1.9.1__upgrade_v1_9_1.sql",
            "V1.9.2__upgrade_v1_9_2.sql",
            "V1.9.3__upgrade_v1_9_3.sql"
    };

    private record SavedTableBinding(Class<?> entityType, org.apache.ibatis.session.Configuration config, String namespace) {
    }

    @Test
    @DisplayName("全量 MySQL Flyway 脚本、MyBatis 双库 Mapper 与动态 Query 均通过 Druid WallFilter (commentAllow=false) 且表列 1:1 对齐")
    void allMysqlStatementsAndMappersPassDruidWallAndSchemaGate() throws Exception {
        List<SavedTableBinding> savedBindings = snapshotTableInfoBindings();
        SqlSessionFactory savedSqlHelperFactory = SqlHelper.FACTORY;
        try {
            DruidDataSource dummyDs = new DruidDataSource();
            dummyDs.setUrl("jdbc:mysql://localhost:3306/fortune_boot?useUnicode=true&characterEncoding=utf8");
            dummyDs.setDriverClassName("com.mysql.cj.jdbc.Driver");

            WallConfig wallConfig = new WallConfig(MySqlWallProvider.DEFAULT_CONFIG_DIR);
            wallConfig.setMultiStatementAllow(false);
            wallConfig.init();
            assertThat(wallConfig.isCommentAllow()).isFalse();
            assertThat(wallConfig.getPermitFunctions()).isNotEmpty();
            assertThat(wallConfig.getDenyFunctions()).isNotEmpty();
            MySqlWallProvider provider = new MySqlWallProvider(wallConfig);

            List<String> violationsReport = new ArrayList<>();
            Map<String, Set<String>> mysqlSchemaColumns = new HashMap<>();

            // 1. 审计全部 15 个 MySQL Flyway 迁移脚本并构建 AST 累积表列字典
            Configuration flywayCfg = Flyway.configure();
            MySQLParser mySQLParser = new MySQLParser(flywayCfg, new ParsingContext());
            for (String file : MYSQL_MIGRATIONS) {
                ClassPathResource cpr = new ClassPathResource(
                        null,
                        "db/migration/mysql/" + file,
                        Thread.currentThread().getContextClassLoader(),
                        StandardCharsets.UTF_8);
                try (SqlStatementIterator it = mySQLParser.parse(cpr)) {
                    while (it.hasNext()) {
                        SqlStatement stmt = it.next();
                        String sql = stmt.getSql();
                        checkSql(provider, "FLYWAY:" + file + ":L" + stmt.getLineNumber(), sql, violationsReport);
                        collectMysqlDdlColumns(sql, mysqlSchemaColumns);
                    }
                }
            }

            // 2. 审计连接池探活与 Flyway 版本探测原生 SQL
            checkSql(provider, "RAW:validationQuery", "SELECT 1 FROM DUAL", violationsReport);
            checkSql(provider, "RAW:hasV192DepositMenuProbe",
                    "SELECT menu_id FROM sys_menu WHERE deleted = 0 AND status = 1 AND is_button = 0 AND router_name = 'FortuneDeposit' AND path = '/fortune/deposit/index' ORDER BY menu_id ASC LIMIT 1", violationsReport);
            checkSql(provider, "RAW:hasV192DepositButtonProbe",
                    "SELECT COUNT(DISTINCT permission) FROM sys_menu WHERE deleted = 0 AND status = 1 AND is_button = 1 AND parent_id = ? AND permission IN ('fortune:deposit:query', 'fortune:deposit:add', 'fortune:deposit:edit', 'fortune:deposit:remove', 'fortune:deposit:confirm', 'fortune:deposit:withdraw', 'fortune:deposit:export')", violationsReport);
            checkSql(provider, "RAW:hasV192MissingRoleGrantProbe",
                    "SELECT COUNT(1) FROM sys_role r WHERE r.deleted = 0 AND (r.role_key IN ('admin', 'common') OR r.is_admin = 1 OR r.role_id IN (1, 2) OR EXISTS (SELECT 1 FROM sys_role_menu rm_acc INNER JOIN sys_menu m_acc ON m_acc.menu_id = rm_acc.menu_id WHERE rm_acc.role_id = r.role_id AND m_acc.deleted = 0 AND (m_acc.router_name = 'FortuneAccount' OR m_acc.path = '/fortune/account/index' OR m_acc.menu_name = '账户管理'))) AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm_dep WHERE rm_dep.role_id = r.role_id AND rm_dep.menu_id = ?)", violationsReport);

            // 3. 构建 MySQL 模式 SqlSessionFactory 并校验全量 MappedStatement + 分页改写
            SqlSessionFactory mysqlFactory = buildSqlSessionFactory(dummyDs, "mysql");
            org.apache.ibatis.session.Configuration mysqlCfg = mysqlFactory.getConfiguration();
            Map<String, Class<?>> mapperEntityMap = resolveMapperEntityTypes();

            PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
            MySqlDialect mySqlDialect = new MySqlDialect();
            List<Map<String, Object>> paramScenarios = buildParamScenarios();

            for (MappedStatement ms : collectUniqueStatements(mysqlCfg, "mysql")) {
                for (int idx = 0; idx < paramScenarios.size(); idx++) {
                    Object paramObj = adaptParameterForStatement(ms, mapperEntityMap, paramScenarios.get(idx));
                    BoundSql boundSql = ms.getBoundSql(paramObj);
                    String sql = boundSql.getSql();
                    if (sql != null && !sql.isBlank()) {
                        assertNoSqlComments("MYSQL:" + ms.getId(), sql, violationsReport);
                        checkSql(provider, "MYBATIS[s" + idx + "]:" + ms.getId(), sql, violationsReport);

                        String upper = sql.trim().toUpperCase(Locale.ROOT);
                        if (upper.startsWith("SELECT") || upper.startsWith("WITH")) {
                            String countSql = pagination.autoCountSql(new Page<>(1, 10), sql);
                            if (countSql != null && !countSql.isBlank()) {
                                checkSql(provider, "MP_COUNT[s" + idx + "]:" + ms.getId(), countSql, violationsReport);
                            }
                            String pageSql = mySqlDialect.buildPaginationSql(sql, 0L, 20L).getDialectSql();
                            checkSql(provider, "MP_PAGE[s" + idx + "]:" + ms.getId(), pageSql, violationsReport);
                        }
                    }
                }
            }

            // 4. 校验全部动态 Query 包装器（含系统角色/用户/通知多表 JOIN 查询与账单键集游标分页）
            checkAllDynamicQueries(provider, mysqlCfg, mySqlDialect, violationsReport);

            // 5. 校验 SQLite 模式全部 MappedStatement 同样不含任何残留 SQL 行/块注释
            SqlSessionFactory sqliteFactory = buildSqlSessionFactory(dummyDs, "sqlite");
            for (MappedStatement ms : collectUniqueStatements(sqliteFactory.getConfiguration(), "sqlite")) {
                Object paramObj = adaptParameterForStatement(ms, mapperEntityMap, paramScenarios.get(0));
                String sql = ms.getBoundSql(paramObj).getSql();
                if (sql != null && !sql.isBlank()) {
                    assertNoSqlComments("SQLITE:" + ms.getId(), sql, violationsReport);
                }
            }

            // 6. 校验全部 MyBatis-Plus 实体持久化列均存在于 MySQL 累积迁移 DDL 中
            for (TableInfo tableInfo : TableInfoHelper.getTableInfos()) {
                if (tableInfo == null || tableInfo.getTableName() == null) {
                    continue;
                }
                String tableName = cleanIdentifier(tableInfo.getTableName());
                Set<String> ddlCols = mysqlSchemaColumns.get(tableName);
                assertThat(ddlCols)
                        .as("MySQL 迁移脚本应包含实体 %s 对应的表 %s", tableInfo.getEntityType().getSimpleName(), tableName)
                        .isNotNull();
                if (tableInfo.getKeyColumn() != null && !tableInfo.getKeyColumn().isBlank()) {
                    assertThat(ddlCols)
                            .as("表 %s 应包含主键列 %s", tableName, tableInfo.getKeyColumn())
                            .contains(cleanIdentifier(tableInfo.getKeyColumn()));
                }
                for (TableFieldInfo fieldInfo : tableInfo.getFieldList()) {
                    assertThat(ddlCols)
                            .as("表 %s 应包含实体 %s 的列 %s", tableName, tableInfo.getEntityType().getSimpleName(), fieldInfo.getColumn())
                            .contains(cleanIdentifier(fieldInfo.getColumn()));
                }
            }

            assertThat(violationsReport)
                    .as("全量 MySQL SQL 防火墙与双库注释审计应零违规")
                    .isEmpty();
        } finally {
            restoreTableInfoBindings(savedBindings, savedSqlHelperFactory);
        }
    }

    @Test
    @DisplayName("GraalVM Native Hints 已注册 Druid WallFilter/Parser 规则资源与 MySQL JDBC 配置消息包")
    void graalVmResourceHintsCoverDruidWallAndMysqlDriverResources() {
        RuntimeHints hints = new RuntimeHints();
        new ResourcesNativeConfig.FortuneBootResourceHints().registerHints(hints, Thread.currentThread().getContextClassLoader());

        assertThat(RuntimeHintsPredicates.resource().forResource("META-INF/druid/wall/mysql/permit-function.txt")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("META-INF/druid/wall/mysql/deny-function.txt")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("META-INF/druid/parser/mysql/keywords")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("META-INF/druid-filter.properties")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("com/mysql/cj/util/TimeZoneMapping.properties")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forBundle("com.mysql.cj.LocalizedErrorMessages")).accepts(hints);
    }

    private SqlSessionFactory buildSqlSessionFactory(DruidDataSource ds, String databaseId) throws Exception {
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(ds);
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        factoryBean.setMapperLocations(resolver.getResources("classpath*:mapper/**/*.xml"));

        MybatisConfiguration mybatisConfig = new MybatisConfiguration();
        mybatisConfig.setDatabaseId(databaseId);
        mybatisConfig.setMapUnderscoreToCamelCase(true);

        CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
        for (Resource res : resolver.getResources("classpath*:com/fortuneboot/dao/**/*.class")) {
            MetadataReader reader = readerFactory.getMetadataReader(res);
            if (reader.getClassMetadata().isInterface()) {
                mybatisConfig.addMapper(Class.forName(reader.getClassMetadata().getClassName()));
            }
        }
        factoryBean.setConfiguration(mybatisConfig);
        SqlSessionFactory factory = factoryBean.getObject();
        assertThat(factory).isNotNull();
        return factory;
    }

    private List<MappedStatement> collectUniqueStatements(org.apache.ibatis.session.Configuration cfg, String databaseId) {
        Set<String> seenIds = new HashSet<>();
        List<MappedStatement> statements = new ArrayList<>();
        for (Object obj : new ArrayList<>(cfg.getMappedStatements())) {
            if (obj instanceof MappedStatement ms && seenIds.add(ms.getId())) {
                if (ms.getDatabaseId() == null || databaseId.equalsIgnoreCase(ms.getDatabaseId())) {
                    statements.add(ms);
                }
            }
        }
        statements.sort(Comparator.comparing(MappedStatement::getId));
        return statements;
    }

    private Map<String, Class<?>> resolveMapperEntityTypes() throws Exception {
        Map<String, Class<?>> map = new HashMap<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
        for (Resource res : resolver.getResources("classpath*:com/fortuneboot/dao/**/*.class")) {
            MetadataReader reader = readerFactory.getMetadataReader(res);
            if (!reader.getClassMetadata().isInterface()) {
                continue;
            }
            Class<?> mapperClass = Class.forName(reader.getClassMetadata().getClassName());
            for (Type genericInterface : mapperClass.getGenericInterfaces()) {
                if (genericInterface instanceof ParameterizedType pt && pt.getActualTypeArguments().length == 1) {
                    Type arg = pt.getActualTypeArguments()[0];
                    if (arg instanceof Class<?> entityClass) {
                        map.put(mapperClass.getName(), entityClass);
                    }
                }
            }
        }
        return map;
    }

    private void collectMysqlDdlColumns(String sql, Map<String, Set<String>> schemaColumns) {
        List<SQLStatement> astList = SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.mysql);
        for (SQLStatement ast : astList) {
            if (ast instanceof SQLCreateTableStatement createStmt) {
                String tableName = cleanIdentifier(createStmt.getTableName());
                Set<String> cols = schemaColumns.computeIfAbsent(tableName, k -> new HashSet<>());
                for (SQLTableElement el : createStmt.getTableElementList()) {
                    if (el instanceof SQLColumnDefinition colDef) {
                        cols.add(cleanIdentifier(colDef.getColumnName()));
                    }
                }
            } else if (ast instanceof SQLAlterTableStatement alterStmt) {
                String tableName = cleanIdentifier(alterStmt.getTableName());
                Set<String> cols = schemaColumns.computeIfAbsent(tableName, k -> new HashSet<>());
                for (SQLAlterTableItem item : alterStmt.getItems()) {
                    if (item instanceof SQLAlterTableAddColumn addCol) {
                        for (SQLColumnDefinition colDef : addCol.getColumns()) {
                            cols.add(cleanIdentifier(colDef.getColumnName()));
                        }
                    }
                }
            }
        }
    }

    private String cleanIdentifier(String raw) {
        return raw.replace("`", "").replace("\"", "").trim().toLowerCase(Locale.ROOT);
    }

    private void assertNoSqlComments(String tag, String sql, List<String> violationsReport) {
        String withoutStrings = sql.replaceAll("'([^']|'')*'", "''");
        if (withoutStrings.contains("--") || withoutStrings.contains("/*") || withoutStrings.contains("*/")) {
            violationsReport.add(tag + " | RAW_SQL_COMMENT_FORBIDDEN | SQL=" + compact(sql));
        }
    }

    private void checkSql(MySqlWallProvider provider, String tag, String sql, List<String> violationsReport) {
        WallCheckResult res = provider.check(sql);
        if (res.isSyntaxError()) {
            violationsReport.add(tag + " | SYNTAX_ERROR | SQL=" + compact(sql));
        }
        if (res.getViolations() != null && !res.getViolations().isEmpty()) {
            for (Violation v : res.getViolations()) {
                violationsReport.add(tag + " | code=" + v.getErrorCode() + " | msg=" + v.getMessage() + " | SQL=" + compact(sql));
            }
        }
    }

    private String compact(String sql) {
        String oneLine = sql.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 240 ? oneLine.substring(0, 240) + "..." : oneLine;
    }

    private Object adaptParameterForStatement(MappedStatement ms,
                                              Map<String, Class<?>> mapperEntityMap,
                                              Map<String, Object> baseScenario) throws Exception {
        String id = ms.getId();
        int lastDot = id.lastIndexOf('.');
        String mapperName = lastDot > 0 ? id.substring(0, lastDot) : "";
        Class<?> entityClass = mapperEntityMap.get(mapperName);

        if (id.endsWith(".insert")) {
            if (entityClass != null) {
                Object entity = entityClass.getDeclaredConstructor().newInstance();
                populateSimpleFields(entity);
                return entity;
            }
        }
        if (id.endsWith(".updateById") || id.endsWith(".update")) {
            Map<String, Object> m = new HashMap<>(baseScenario);
            if (entityClass != null) {
                Object entity = entityClass.getDeclaredConstructor().newInstance();
                populateSimpleFields(entity);
                m.put(Constants.ENTITY, entity);
                m.put("et", entity);
            }
            return m;
        }
        if (id.endsWith(".deleteById") || id.endsWith(".selectById")) {
            return 1L;
        }
        if (id.endsWith(".selectBatchIds") || id.endsWith(".deleteBatchIds")
                || id.endsWith(".selectByIds") || id.endsWith(".deleteByIds")) {
            Map<String, Object> m = new HashMap<>();
            m.put(Constants.COLL, List.of(1L, 2L));
            m.put("coll", List.of(1L, 2L));
            return m;
        }
        return new HashMap<>(baseScenario);
    }

    private void populateSimpleFields(Object obj) {
        Class<?> c = obj.getClass();
        while (c != null && c != Object.class) {
            for (var f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())
                        || java.lang.reflect.Modifier.isTransient(f.getModifiers())) {
                    continue;
                }
                f.setAccessible(true);
                try {
                    Class<?> t = f.getType();
                    String name = f.getName();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.equals("ordercolumn") || lower.equals("timerangecolumn")
                            || lower.contains("direction") || lower.contains("mode") || lower.contains("cursor")) {
                        continue;
                    }
                    if ((lower.contains("time") || lower.contains("date")) && t == String.class) {
                        f.set(obj, "2026-12-28");
                    } else if (t == Long.class || t == long.class) f.set(obj, 1L);
                    else if (t == Integer.class || t == int.class) f.set(obj, 1);
                    else if (t == Boolean.class || t == boolean.class) f.set(obj, Boolean.TRUE);
                    else if (t == String.class) f.set(obj, "test");
                    else if (t == BigDecimal.class) f.set(obj, BigDecimal.TEN);
                    else if (t == LocalDate.class) f.set(obj, LocalDate.of(2026, 12, 28));
                    else if (t == LocalDateTime.class) f.set(obj, LocalDateTime.of(2026, 12, 28, 12, 0, 0));
                    else if (t == Date.class) f.set(obj, new Date());
                } catch (Exception ignored) {
                }
            }
            c = c.getSuperclass();
        }
    }

    private List<Map<String, Object>> buildParamScenarios() {
        List<Map<String, Object>> list = new ArrayList<>();

        for (int gran = 1; gran <= 5; gran++) {
            Map<String, Object> m = new HashMap<>();
            m.put("accountId", 1L);
            m.put("bookId", 1L);
            m.put("groupId", 1L);
            m.put("billId", 1L);
            m.put("orderId", 1L);
            m.put("depositId", 1L);
            m.put("installmentId", 1L);
            m.put("goodsKeeperId", 1L);
            m.put("ruleId", 1L);
            m.put("userId", 1L);
            m.put("roleId", 1L);
            m.put("payeeId", 1L);
            m.put("counterpartyId", 1L);
            m.put("requestId", "req-1");
            m.put("amount", BigDecimal.TEN);
            m.put("limit", 100);
            m.put("periodType", gran);
            m.put("billType", 1);
            m.put("expectedVersion", 1L);
            m.put("expectedStatus", 1);
            m.put("targetStatus", 2);
            m.put("readyStatus", "READY");
            m.put("expenseClaimType", 1);
            m.put("loanOutType", 2);
            m.put("loanInType", 3);
            m.put("today", LocalDate.of(2026, 12, 28));
            m.put("withdrawDate", LocalDate.of(2026, 12, 28));
            m.put("snapshotDate", LocalDate.of(2026, 12, 28));
            m.put("startDate", LocalDate.of(2026, 1, 1));
            m.put("endDate", LocalDate.of(2026, 12, 28));
            m.put("now", LocalDateTime.of(2026, 12, 28, 12, 0));
            m.put("executionTime", LocalDateTime.of(2026, 12, 28, 12, 0));
            m.put("confirmDate", LocalDateTime.of(2026, 12, 28, 12, 0));
            m.put("demandRate", new BigDecimal("0.2000"));
            m.put("earlyInterest", new BigDecimal("1.23"));
            m.put("recoveredInterest", new BigDecimal("0.50"));
            m.put("interestBillId", 10L);
            m.put("principalBillId", 11L);

            boolean emptyCollections = (gran == 5);
            List<Long> longList = emptyCollections ? Collections.emptyList() : List.of(1L, 2L);
            List<Integer> intList = emptyCollections ? Collections.emptyList() : List.of(1, 2);
            m.put("ids", List.of(1L, 2L));
            m.put("keeperIds", List.of(1L, 2L));
            m.put("accountIds", longList);
            m.put("groupIds", longList);
            m.put("excludedGroupIds", longList);
            m.put("orderIds", longList);
            m.put("bookIds", longList);
            m.put("billTypes", intList);

            BillTrendsQuery btq = new BillTrendsQuery();
            btq.setBookId(1L);
            btq.setBillType(1);
            btq.setTimeGranularity(gran);
            btq.setTimePoint(LocalDateTime.of(2026, 12, 28, 12, 0));
            m.put("billTrendsQuery", btq);

            m.put("query", buildPolymorphicQuery(gran, emptyCollections));

            QueryWrapper<Object> qw = new QueryWrapper<>();
            if (!emptyCollections) {
                qw.eq("deleted", 0);
            }
            m.put(Constants.WRAPPER, qw);
            m.put("ew", qw);
            m.put("param1", 1L);

            list.add(m);
        }
        return list;
    }

    private Object buildPolymorphicQuery(int gran, boolean empty) {
        Map<String, Object> q = new HashMap<>();
        q.put("bookId", 1L);
        q.put("billType", 1);
        q.put("compareType", gran % 2 == 0 ? 2 : 1);
        q.put("granularity", (gran % 3) + 1);
        q.put("topN", 10);
        q.put("year", 2026);
        if (!empty) {
            q.put("startDate", "2026-01-01");
            q.put("endDate", "2026-12-28");
            q.put("title", "lunch");
            q.put("accountIds", List.of(1L, 2L));
            q.put("payeeIds", List.of(1L));
            q.put("categoryIds", List.of(1L));
            q.put("tagIds", List.of(1L));
            q.put("memberIds", List.of(1L));
            q.put("confirm", true);
            q.put("include", true);
        } else {
            q.put("accountIds", Collections.emptyList());
            q.put("payeeIds", Collections.emptyList());
            q.put("categoryIds", Collections.emptyList());
            q.put("tagIds", Collections.emptyList());
            q.put("memberIds", Collections.emptyList());
        }
        return q;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void checkAllDynamicQueries(MySqlWallProvider provider,
                                        org.apache.ibatis.session.Configuration cfg,
                                        MySqlDialect dialect,
                                        List<String> violationsReport) throws Exception {
        // 1. 显式校验空集合 <otherwise> 1 = 0 </otherwise> 物理删除Mapper
        for (String phyDelId : List.of(
                "com.fortuneboot.dao.fortune.FortuneBillExtraMapper.phyDeleteByIds",
                "com.fortuneboot.dao.fortune.FortuneCategoryRelationMapper.phyDeleteByIds",
                "com.fortuneboot.dao.fortune.FortuneFileMapper.phyDeleteByIds",
                "com.fortuneboot.dao.fortune.FortuneMemberRelationMapper.phyDeleteByIds",
                "com.fortuneboot.dao.fortune.FortuneTagRelationMapper.phyDeleteByIds")) {
            MappedStatement ms = cfg.getMappedStatement(phyDelId);
            String sql = ms.getBoundSql(Map.of("ids", Collections.emptyList())).getSql();
            checkSql(provider, "EMPTY_PHY_DEL:" + phyDelId, sql, violationsReport);
        }

        // 2. 账单分页、去重计数、汇总统计（含 OFFSET + KEYSET 双游标）
        List<FortuneBillQuery> billQueries = new ArrayList<>();

        FortuneBillQuery qDefault = new FortuneBillQuery();
        qDefault.setBookId(1L);
        billQueries.add(qDefault);

        FortuneBillQuery qFull = new FortuneBillQuery();
        qFull.setBookId(1L);
        qFull.setAccountId(2);
        qFull.setBillType(1);
        qFull.setBillTypes(List.of(1, 2, 3));
        qFull.setTitle("meal");
        qFull.setTradeTimeStartTime("2026-01-01");
        qFull.setTradeTimeEndTime("2026-12-28");
        qFull.setAmountMin(BigDecimal.ONE);
        qFull.setAmountMax(new BigDecimal("1000"));
        qFull.setCategoryIds(List.of(1, 2));
        qFull.setTagIds(List.of(1));
        qFull.setMemberIds(List.of(1L));
        qFull.setPayeeId(1);
        qFull.setConfirm(true);
        qFull.setInclude(true);
        qFull.setRecycleBin(false);
        qFull.setFileInclude(true);
        qFull.enableImportExportableFilter();
        qFull.setOrderColumn(FortuneBillQuery.ORDER_COLUMN_TRADE_TIME);
        qFull.setOrderDirection("descending");
        qFull.setPaginationMode(FortuneBillQuery.PAGINATION_MODE_KEYSET);
        qFull.setCursorBillId(100L);
        qFull.setCursorTradeTime("2026-12-28 10:00:00");
        billQueries.add(qFull);

        FortuneBillQuery qAmountCursor = new FortuneBillQuery();
        qAmountCursor.setBookId(1L);
        qAmountCursor.setFileInclude(false);
        qAmountCursor.setOrderColumn(FortuneBillQuery.ORDER_COLUMN_CONVERTED_AMOUNT);
        qAmountCursor.setOrderDirection("ascending");
        qAmountCursor.setPaginationMode(FortuneBillQuery.PAGINATION_MODE_KEYSET);
        qAmountCursor.setCursorBillId(50L);
        qAmountCursor.setCursorAmount(new BigDecimal("88.50"));
        billQueries.add(qAmountCursor);

        for (String msId : List.of(
                "com.fortuneboot.dao.fortune.FortuneBillMapper.getPage",
                "com.fortuneboot.dao.fortune.FortuneBillMapper.countDistinctBills",
                "com.fortuneboot.dao.fortune.FortuneBillMapper.getBillStatistics")) {
            MappedStatement ms = cfg.getMappedStatement(msId);
            for (int i = 0; i < billQueries.size(); i++) {
                Wrapper<FortuneBillEntity> qw = billQueries.get(i).toQueryWrapper();
                Map<String, Object> pm = new HashMap<>();
                pm.put(Constants.WRAPPER, qw);
                pm.put("ew", qw);
                pm.put("page", new Page<>(1, 20));
                String sql = ms.getBoundSql(pm).getSql();
                checkSql(provider, "BILL_QUERY[" + i + "]:" + msId, sql, violationsReport);
                String pageSql = dialect.buildPaginationSql(sql, 0, 20).getDialectSql();
                checkSql(provider, "BILL_QUERY_PAGE[" + i + "]:" + msId, pageSql, violationsReport);
            }
        }

        // 3. 系统模块多表 JOIN Query 与真实 Mapper SQL 组合校验
        AllocatedRoleQuery arq = new AllocatedRoleQuery();
        populateSimpleFields(arq);
        checkBoundWrapper(provider, cfg, "com.fortuneboot.dao.system.SysUserMapper.getUserListByRole", arq.toQueryWrapper(), violationsReport);

        UnallocatedRoleQuery urq = new UnallocatedRoleQuery();
        populateSimpleFields(urq);
        checkBoundWrapper(provider, cfg, "com.fortuneboot.dao.system.SysUserMapper.getUserListByRole", urq.toQueryWrapper(), violationsReport);

        SearchUserQuery suq = new SearchUserQuery();
        populateSimpleFields(suq);
        checkBoundWrapper(provider, cfg, "com.fortuneboot.dao.system.SysUserMapper.getUserList", suq.toQueryWrapper(), violationsReport);

        NoticeQuery nq = new NoticeQuery();
        populateSimpleFields(nq);
        checkBoundWrapper(provider, cfg, "com.fortuneboot.dao.system.SysNoticeMapper.getNoticeList", nq.toQueryWrapper(), violationsReport);

        // 4. 扫描其余全部 AbstractQuery / AbstractLambdaPageQuery 子类
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        CachingMetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
        for (Resource res : resolver.getResources("classpath*:com/fortuneboot/domain/query/**/*.class")) {
            MetadataReader reader = readerFactory.getMetadataReader(res);
            if (reader.getClassMetadata().isAbstract() || reader.getClassMetadata().isInterface()) {
                continue;
            }
            Class<?> clazz = Class.forName(reader.getClassMetadata().getClassName());
            if (clazz == FortuneBillQuery.class) {
                continue;
            }
            if (AbstractQuery.class.isAssignableFrom(clazz) || AbstractLambdaPageQuery.class.isAssignableFrom(clazz)) {
                for (boolean populate : List.of(false, true)) {
                    Object aq = clazz.getDeclaredConstructor().newInstance();
                    if (populate) {
                        populateSimpleFields(aq);
                    }
                    Wrapper qw = (Wrapper) clazz.getMethod("toQueryWrapper").invoke(aq);
                    String seg = qw.getCustomSqlSegment();
                    String synthetic = "SELECT * FROM dummy_table " + (seg == null ? "" : seg);
                    checkSql(provider, "QUERY[" + clazz.getSimpleName() + ",pop=" + populate + "]", synthetic, violationsReport);
                }
            }
        }
    }

    private void checkBoundWrapper(MySqlWallProvider provider,
                                   org.apache.ibatis.session.Configuration cfg,
                                   String msId,
                                   Wrapper<?> wrapper,
                                   List<String> violationsReport) {
        MappedStatement ms = cfg.getMappedStatement(msId);
        Map<String, Object> pm = new HashMap<>();
        pm.put(Constants.WRAPPER, wrapper);
        pm.put("ew", wrapper);
        pm.put("page", new Page<>(1, 20));
        String sql = ms.getBoundSql(pm).getSql();
        checkSql(provider, "SYS_JOIN:" + msId, sql, violationsReport);
    }

    private List<SavedTableBinding> snapshotTableInfoBindings() {
        List<SavedTableBinding> list = new ArrayList<>();
        for (TableInfo info : TableInfoHelper.getTableInfos()) {
            if (info != null && info.getEntityType() != null && info.getConfiguration() != null) {
                String ns = info.getCurrentNamespace() != null ? info.getCurrentNamespace() : info.getEntityType().getName();
                list.add(new SavedTableBinding(info.getEntityType(), info.getConfiguration(), ns));
            }
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private void restoreTableInfoBindings(List<SavedTableBinding> savedBindings, SqlSessionFactory savedSqlHelperFactory)
            throws ReflectiveOperationException {
        /*
         * 【工程约束 / 防误报】离线构造 MybatisSqlSessionFactoryBean 会改写全局 TABLE_INFO_CACHE 与 SqlHelper.FACTORY。
         * 恢复时必须显式调用 assistant.setCurrentNamespace(b.namespace())（否则 currentNamespace 为 null 会导致后续
         * ActiveRecord Model.insert() 抛出 null.insert），驱逐非 Entity 直系子类缓存键，并触发监听器游标失效。
         */
        var cacheField = TableInfoHelper.class.getDeclaredField("TABLE_INFO_CACHE");
        cacheField.setAccessible(true);
        var tableInfoCache = (Map<Class<?>, TableInfo>) cacheField.get(null);
        if (savedBindings.isEmpty()) {
            tableInfoCache.clear();
        } else {
            Set<Class<?>> savedEntities = new HashSet<>();
            for (SavedTableBinding b : savedBindings) {
                savedEntities.add(b.entityType());
            }
            tableInfoCache.keySet().removeIf(clazz -> !savedEntities.contains(clazz));
            for (SavedTableBinding b : savedBindings) {
                MapperBuilderAssistant assistant = new MapperBuilderAssistant(b.config(), b.namespace());
                assistant.setCurrentNamespace(b.namespace());
                TableInfoHelper.initTableInfo(assistant, b.entityType());
            }
        }
        SqlHelper.FACTORY = savedSqlHelperFactory;
        MybatisPlusActiveRecordContextSyncListener.invalidateSyncState();
    }
}
