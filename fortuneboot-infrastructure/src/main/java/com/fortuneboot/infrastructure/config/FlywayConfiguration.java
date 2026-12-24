package com.fortuneboot.infrastructure.config;

import com.baomidou.mybatisplus.annotation.DbType;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.ResourceProvider;
import org.flywaydb.core.api.resource.LoadableResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Flyway 数据库迁移配置
 * <p>
 * 根据 db.type 自动选择对应的迁移脚本目录：
 * - mysql: db/migration/mysql (V1.0.0 基线 + V1.1.0~V1.8.2.2 增量链)
 * - sqlite: db/migration/sqlite (V1.5.0 基线 + V1.5.1~V1.8.2.2 增量链)
 * <p>
 * 对于已有的无 flyway_schema_history 存量数据库，
 * 通过累积式表/列结构特征检测当前版本并设置 baseline，防止漏执行中间版本迁移导致缺列。
 *
 * @author fortuneboot
 */
@Configuration
public class FlywayConfiguration {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfiguration.class);

    /**
     * 【工程约束 / 防误报】GraalVM native image 下无法通过目录枚举发现 SQL 文件，
     * 因此必须显式维护每个数据库类型对应的迁移脚本清单，并与 db/migration/{sqlite,mysql} 目录保持 1:1 严格对齐。
     * 严禁修改任何已发布历史脚本内容以免破坏存量升级库 Flyway checksum。
     */
    static final Map<String, String[]> MIGRATION_FILES = Map.of(
            DbType.SQLITE.getDb(), new String[]{
                    "V1.5.0__init_schema.sql",
                    "V1.5.1__init_data.sql",
                    "V1.6.0__member.sql",
                    "V1.7.0__balance_snapshot.sql",
                    "V1.7.1__repair_bill_extra_category.sql",
                    "V1.7.2__account_icon.sql",
                    "V1.7.3__category_tag_member_payee_icon.sql",
                    "V1.8.0__finance_order_ledger.sql",
                    "V1.8.1__bill_book_converted_amount.sql",
                    "V1.8.2__grant_common_role_order_and_member_menus.sql",
                    "V1.8.2.1__m0_s5_migration_quarantine.sql",
                    "V1.8.2.2__m0_s4_s7_revision_pagination_and_idempotency.sql"
            },
            DbType.MYSQL.getDb(), new String[]{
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
                    "V1.8.1__fix_bigint_and_bill_book_converted_amount.sql",
                    "V1.8.2__grant_common_role_order_and_member_menus.sql",
                    "V1.8.2.1__m0_s5_migration_quarantine.sql",
                    "V1.8.2.2__m0_s4_s7_revision_pagination_and_idempotency.sql"
            }
    );

    @Bean
    public Flyway flyway(DataSource dataSource,
                         @Value("${db.type:sqlite}") String dbType,
                         @Value("${fortuneboot.flyway.out-of-order:true}") boolean outOfOrder) {
        String normalizedDbType = "mysql".equalsIgnoreCase(dbType) ? DbType.MYSQL.getDb() : DbType.SQLITE.getDb();
        String locationPath = "db/migration/" + normalizedDbType;
        log.info(">>> Flyway 迁移脚本目录: classpath:{}", locationPath);

        String baselineVersion = detectBaselineVersion(dataSource, normalizedDbType);
        log.info(">>> Flyway baseline 版本: {}", baselineVersion);

        // 使用 Spring ResourcePatternResolver 显式枚举 SQL 文件
        // 解决 GraalVM native image 下 Flyway ClassPathScanner 无法枚举目录的问题
        ResourceProvider resourceProvider = buildSpringResourceProvider(locationPath, normalizedDbType);

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .resourceProvider(resourceProvider)
                .baselineOnMigrate(true)
                .baselineVersion(baselineVersion)
                .validateOnMigrate(true)
                .outOfOrder(outOfOrder)
                .table("flyway_schema_history")
                .load();

        flyway.migrate();
        log.info(">>> Flyway 数据库迁移完成");
        return flyway;
    }

    /**
     * 构建 Flyway 自定义 ResourceProvider，兼容 JVM 和 GraalVM native image。
     */
    private ResourceProvider buildSpringResourceProvider(String locationPath, String normalizedDbType) {
        List<LoadableResource> loadableResources = new ArrayList<>();

        // 策略 1: 尝试通过 Spring ResourcePatternResolver 自动发现（JVM 模式下有效）
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath:" + locationPath + "/*.sql");
            for (Resource resource : resources) {
                if (resource.exists()) {
                    log.info(">>>   [自动发现] {}", resource.getFilename());
                    loadableResources.add(new SpringLoadableResource(locationPath, resource));
                }
            }
        } catch (IOException e) {
            log.debug(">>> ResourcePatternResolver 枚举失败 (native image 下预期行为): {}", e.getMessage());
        }

        // 策略 2: 自动发现失败，使用显式文件列表逐个加载（native image 降级）
        if (loadableResources.isEmpty()) {
            log.info(">>> 使用显式文件列表加载 SQL 迁移脚本 (native image 兼容模式)");
            String[] files = MIGRATION_FILES.get(normalizedDbType);
            if (files != null) {
                for (String filename : files) {
                    ClassPathResource cpr = new ClassPathResource(locationPath + "/" + filename);
                    if (cpr.exists()) {
                        log.info(">>>   [显式加载] {}", filename);
                        loadableResources.add(new SpringLoadableResource(locationPath, cpr));
                    } else {
                        log.warn(">>>   [未找到] {}，跳过", filename);
                    }
                }
            } else {
                log.error(">>> 未知的数据库类型: {}，无法加载迁移脚本", normalizedDbType);
            }
        }

        log.info(">>> 共加载 {} 个 SQL 迁移文件", loadableResources.size());

        return new ResourceProvider() {
            @Override
            public LoadableResource getResource(String name) {
                return loadableResources.stream()
                        .filter(r -> r.getFilename().equals(name)
                                || r.getAbsolutePath().equals(name)
                                || r.getRelativePath().equals(name))
                        .findFirst()
                        .orElse(null);
            }

            @Override
            public Collection<LoadableResource> getResources(String prefix, String[] suffixes) {
                return loadableResources.stream()
                        .filter(r -> {
                            String filename = r.getFilename();
                            if (!filename.startsWith(prefix)) {
                                return false;
                            }
                            for (String suffix : suffixes) {
                                if (filename.endsWith(suffix)) {
                                    return true;
                                }
                            }
                            return false;
                        })
                        .map(r -> (LoadableResource) r)
                        .toList();
            }
        };
    }

    /**
     * 将 Spring Resource 适配为 Flyway LoadableResource
     */
    private static class SpringLoadableResource extends LoadableResource {
        private final String locationPath;
        private final Resource resource;

        SpringLoadableResource(String locationPath, Resource resource) {
            this.locationPath = locationPath;
            this.resource = resource;
        }

        @Override
        public Reader read() {
            try {
                return new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new RuntimeException("无法读取迁移脚本: " + getFilename(), e);
            }
        }

        @Override
        public String getAbsolutePath() {
            return locationPath + "/" + getFilename();
        }

        @Override
        public String getRelativePath() {
            return getAbsolutePath();
        }

        @Override
        public String getAbsolutePathOnDisk() {
            return "";
        }

        @Override
        public String getFilename() {
            return resource.getFilename();
        }
    }

    /**
     * 智能检测数据库当前版本，确定 baseline 版本号（采用累积结构特征校验，防止手工跳跃执行高版本脚本后漏掉中间表/列）。
     */
    String detectBaselineVersion(DataSource dataSource, String dbType) {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();

            // 已有 flyway_schema_history → Flyway 自行管理，不需要 baseline
            if (hasTable(metaData, catalog, "flyway_schema_history")) {
                log.info(">>> 检测到 flyway_schema_history，由 Flyway 自行管理版本");
                return "0";
            }

            // 无业务表 → 全新数据库
            if (!hasTable(metaData, catalog, "sys_user")) {
                log.info(">>> 全新数据库，从初始迁移脚本开始迁移");
                return "0";
            }

            boolean v160 = hasV160Markers(metaData, catalog);
            boolean v170 = v160 && hasV170Markers(metaData, catalog);
            boolean v172 = v170 && hasV172Markers(metaData, catalog);
            boolean v173 = v172 && hasV173Markers(metaData, catalog);
            boolean v180 = v173 && hasV180Markers(metaData, catalog);
            boolean v181 = v180 && hasV181Markers(metaData, catalog);
            boolean v1821 = v181 && hasV1821Markers(metaData, catalog);
            boolean v1822 = v1821 && hasV1822Markers(metaData, catalog);

            // SQLite 已有数据库：按累积特征从高版本往低版本检测
            if (DbType.SQLITE.getDb().equals(dbType)) {
                if (v1822) {
                    log.info(">>> SQLite 检测到 V1.8.2.2 累积完整结构特征，当前版本 >= V1.8.2.2");
                    return "1.8.2.2";
                }
                if (v1821) {
                    log.info(">>> SQLite 检测到 V1.8.2.1 累积完整结构特征，当前版本 >= V1.8.2.1");
                    return "1.8.2.1";
                }
                if (v181) {
                    log.info(">>> SQLite 检测到 V1.8.1 累积完整结构特征，当前版本 >= V1.8.1");
                    return "1.8.1";
                }
                if (v180) {
                    log.info(">>> SQLite 检测到 V1.8.0 累积完整结构特征，当前版本 >= V1.8.0");
                    return "1.8.0";
                }
                if (v173) {
                    log.info(">>> SQLite 检测到 V1.7.3 累积完整结构特征，当前版本 >= V1.7.3");
                    return "1.7.3";
                }
                if (v172) {
                    log.info(">>> SQLite 检测到 V1.7.2 累积完整结构特征，当前版本 >= V1.7.2");
                    return "1.7.2";
                }
                if (v170 && hasTable(metaData, catalog, "fortune_bill_extra_category_repair_audit")) {
                    log.info(">>> SQLite 检测到 V1.7.1 累积完整结构特征，当前版本 >= V1.7.1");
                    return "1.7.1";
                }
                if (v170) {
                    log.info(">>> SQLite 检测到 V1.7.0 累积完整结构特征，当前版本 >= V1.7.0");
                    return "1.7.0";
                }
                if (v160) {
                    log.info(">>> SQLite 检测到 fortune_member 表，当前版本 >= V1.6.0");
                    return "1.6.0";
                }
                log.info(">>> SQLite 已有基础数据库，baseline 到 V1.5.1");
                return "1.5.1";
            }

            // MySQL 已有数据库：按从 V1.1.0 起的累积结构特征从高版本往低版本检测
            boolean v110 = hasTable(metaData, catalog, "fortune_goods_keeper");
            boolean v120 = v110 && hasTable(metaData, catalog, "fortune_recurring_bill_rule");
            boolean v130 = v120 && hasTable(metaData, catalog, "fortune_finance_order");
            boolean v140 = v130 && hasColumn(metaData, catalog, "sys_role", "is_admin");
            boolean v150 = v140 && hasTable(metaData, catalog, "sys_login_token");
            boolean mysqlV160 = v150 && v160;
            boolean mysqlV170 = mysqlV160 && v170;
            boolean mysqlV172 = mysqlV170 && v172;
            boolean mysqlV173 = mysqlV172 && v173;
            boolean mysqlV180 = mysqlV173 && v180;
            boolean mysqlV181 = mysqlV180 && v181;
            boolean mysqlV1821 = mysqlV181 && v1821;
            boolean mysqlV1822 = mysqlV1821 && v1822;

            if (mysqlV1822) {
                log.info(">>> MySQL 检测到 V1.8.2.2 累积完整结构特征，当前版本 >= V1.8.2.2");
                return "1.8.2.2";
            }
            if (mysqlV1821) {
                log.info(">>> MySQL 检测到 V1.8.2.1 累积完整结构特征，当前版本 >= V1.8.2.1");
                return "1.8.2.1";
            }
            if (mysqlV181) {
                log.info(">>> MySQL 检测到 V1.8.1 累积完整结构特征，当前版本 >= V1.8.1");
                return "1.8.1";
            }
            if (mysqlV180) {
                log.info(">>> MySQL 检测到 V1.8.0 累积完整结构特征，当前版本 >= V1.8.0");
                return "1.8.0";
            }
            if (mysqlV173) {
                log.info(">>> MySQL 检测到 V1.7.3 累积完整结构特征，当前版本 >= V1.7.3");
                return "1.7.3";
            }
            if (mysqlV172) {
                log.info(">>> MySQL 检测到 V1.7.2 累积完整结构特征，当前版本 >= V1.7.2");
                return "1.7.2";
            }
            if (mysqlV170 && hasTable(metaData, catalog, "fortune_bill_extra_category_repair_audit")) {
                log.info(">>> MySQL 检测到 V1.7.1 累积完整结构特征，当前版本 >= V1.7.1");
                return "1.7.1";
            }
            if (mysqlV170) {
                log.info(">>> MySQL 检测到 V1.7.0 累积完整结构特征，当前版本 >= V1.7.0");
                return "1.7.0";
            }
            if (mysqlV160) {
                log.info(">>> MySQL 检测到 V1.6.0 累积完整结构特征，当前版本 >= V1.6.0");
                return "1.6.0";
            }
            if (v150) {
                log.info(">>> MySQL 检测到 V1.5.0 累积完整结构特征，当前版本 >= V1.5.0");
                return "1.5.0";
            }
            if (v140) {
                log.info(">>> MySQL 检测到 V1.4.0 累积完整结构特征，当前版本 >= V1.4.0");
                return "1.4.0";
            }
            if (v130) {
                log.info(">>> MySQL 检测到 V1.3.0 累积完整结构特征，当前版本 >= V1.3.0");
                return "1.3.0";
            }
            if (v120) {
                log.info(">>> MySQL 检测到 V1.2.0 累积完整结构特征，当前版本 >= V1.2.0");
                return "1.2.0";
            }
            if (v110) {
                log.info(">>> MySQL 检测到 fortune_goods_keeper 表，当前版本 >= V1.1.0");
                return "1.1.0";
            }

            // 有 sys_user 但无后续版本特征 → V1.0.1 基线数据已存在
            log.info(">>> 检测到基础业务表，当前版本 = V1.0.1");
            return "1.0.1";

        } catch (Exception e) {
            log.warn(">>> 检测数据库版本时发生异常，将从头开始迁移: {}", e.getMessage());
            return "0";
        }
    }

    private boolean hasV160Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "fortune_member")
                && hasTable(metaData, catalog, "fortune_member_relation");
    }

    private boolean hasV170Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "fortune_balance_snapshot");
    }

    private boolean hasV172Markers(DatabaseMetaData metaData, String catalog) {
        return hasColumn(metaData, catalog, "fortune_account", "icon");
    }

    private boolean hasV173Markers(DatabaseMetaData metaData, String catalog) {
        return hasColumn(metaData, catalog, "fortune_category", "icon")
                && hasColumn(metaData, catalog, "fortune_tag", "icon")
                && hasColumn(metaData, catalog, "fortune_member", "icon")
                && hasColumn(metaData, catalog, "fortune_payee", "icon");
    }

    private boolean hasV180Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "fortune_finance_order_request")
                && hasTable(metaData, catalog, "fortune_finance_order_audit")
                && hasColumn(metaData, catalog, "fortune_bill", "order_ledger_version")
                && hasColumn(metaData, catalog, "fortune_finance_order", "reconciliation_status");
    }

    private boolean hasV181Markers(DatabaseMetaData metaData, String catalog) {
        return hasColumn(metaData, catalog, "fortune_bill", "book_converted_amount")
                && hasColumn(metaData, catalog, "fortune_file", "goods_keeper_id");
    }

    private boolean hasV1821Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "fortune_migration_quarantine");
    }

    private boolean hasV1822Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "fortune_bill_request")
                && hasColumn(metaData, catalog, "fortune_book", "bill_revision");
    }

    /**
     * 检测指定表是否存在（限定当前 catalog，防止 MySQL 8.4 跨 schema 误判）
     */
    private boolean hasTable(DatabaseMetaData metaData, String catalog, String tableName) {
        try (ResultSet rs = metaData.getTables(catalog, null, tableName, new String[]{"TABLE"})) {
            return rs.next();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 检测指定表的指定列是否存在（限定当前 catalog）
     */
    private boolean hasColumn(DatabaseMetaData metaData, String catalog, String tableName, String columnName) {
        try (ResultSet rs = metaData.getColumns(catalog, null, tableName, columnName)) {
            return rs.next();
        } catch (Exception e) {
            return false;
        }
    }
}
