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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Flyway 数据库迁移配置
 *
 * @author fortuneboot
 */
@Configuration
public class FlywayConfiguration {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfiguration.class);

    static final String V192_DEPOSIT_MENU_PROBE_SQL =
            "SELECT menu_id FROM sys_menu "
                    + "WHERE deleted = 0 AND status = 1 AND is_button = 0 "
                    + "AND router_name = 'FortuneDeposit' AND path = '/fortune/deposit/index' "
                    + "ORDER BY menu_id ASC LIMIT 1";

    static final String V192_DEPOSIT_BUTTON_PROBE_SQL =
            "SELECT COUNT(DISTINCT permission) FROM sys_menu "
                    + "WHERE deleted = 0 AND status = 1 AND is_button = 1 AND parent_id = ? "
                    + "AND permission IN ("
                    + "'fortune:deposit:query', 'fortune:deposit:add', 'fortune:deposit:edit', "
                    + "'fortune:deposit:remove', 'fortune:deposit:confirm', 'fortune:deposit:withdraw', "
                    + "'fortune:deposit:export')";

    static final String V192_MISSING_ROLE_GRANT_PROBE_SQL =
            "SELECT COUNT(1) FROM sys_role r "
                    + "WHERE r.deleted = 0 "
                    + "AND (r.role_key IN ('admin', 'common') OR r.is_admin = 1 OR r.role_id IN (1, 2) "
                    + "OR EXISTS ("
                    + "SELECT 1 FROM sys_role_menu rm_acc "
                    + "INNER JOIN sys_menu m_acc ON m_acc.menu_id = rm_acc.menu_id "
                    + "WHERE rm_acc.role_id = r.role_id AND m_acc.deleted = 0 "
                    + "AND (m_acc.router_name = 'FortuneAccount' OR m_acc.path = '/fortune/account/index' OR m_acc.menu_name = '账户管理')"
                    + ")) "
                    + "AND NOT EXISTS ("
                    + "SELECT 1 FROM sys_role_menu rm_dep WHERE rm_dep.role_id = r.role_id AND rm_dep.menu_id = ?"
                    + ")";

    /**
     * 【工程约束 / 防误报】GraalVM native image 下无法通过目录枚举发现 SQL 文件，
     * 因此必须显式维护每个数据库类型对应的迁移脚本清单，并与 db/migration/{sqlite,mysql} 目录保持 1:1 严格对齐。
     * 严禁修改任何已发布（<= V1.9.2）历史脚本内容（哪怕多一个空格或换行）以免破坏存量升级库 Flyway CRC32 checksum；
     * v1.9.3 关联退款字段与复合索引独立拆分至 V1.9.3__upgrade_v1_9_3.sql。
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
                    "V1.9.0__upgrade_v1_9_0.sql",
                    "V1.9.1__upgrade_v1_9_1.sql",
                    "V1.9.2__upgrade_v1_9_2.sql",
                    "V1.9.3__upgrade_v1_9_3.sql"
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
                    "V1.9.0__upgrade_v1_9_0.sql",
                    "V1.9.1__upgrade_v1_9_1.sql",
                    "V1.9.2__upgrade_v1_9_2.sql",
                    "V1.9.3__upgrade_v1_9_3.sql"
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

    private ResourceProvider buildSpringResourceProvider(String locationPath, String normalizedDbType) {
        List<LoadableResource> loadableResources = new ArrayList<>();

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

    private static class SpringLoadableResource extends LoadableResource {
        private final String locationPath;
        private final Resource resource;

        SpringLoadableResource(String locationPath, Resource resource) {
            this.locationPath = locationPath;
            resource.getFilename();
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

    String detectBaselineVersion(DataSource dataSource, String dbType) {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();

            if (hasTable(metaData, catalog, "flyway_schema_history")) {
                log.info(">>> 检测到 flyway_schema_history，由 Flyway 自行管理版本");
                return "0";
            }

            if (!hasTable(metaData, catalog, "sys_user")) {
                log.info(">>> 全新数据库，从初始迁移脚本开始迁移");
                return "0";
            }

            /*
             * 【工程约束 / 防误报】针对无 flyway_schema_history 的手工建库基线探测：
             * 1. hasV190Markers 仅校验 v1.9.0 表与字段结构（不以 menu_id=98 硬绑定，防止存量手工库因菜单主键占用缺菜单时误降级回跑 V1.9.0 DDL）；
             * 2. 若已具备 sys_user_avatar（v1.9.1），但尚未完整挂载「存单管理」菜单、7 项子按钮权限或角色授权，必须判定为 "1.9.1"，
             *    从而驱动 Flyway 自动补执行 V1.9.2__upgrade_v1_9_2.sql；
             * 3. 若已具备 V1.9.2 存单菜单授权但尚无 fortune_bill.refund_of_bill_id 列，必须判定为 "1.9.2"，
             *    从而驱动 Flyway 自动补执行 V1.9.3__upgrade_v1_9_3.sql。
             */
            boolean v160 = hasV160Markers(metaData, catalog);
            boolean v170 = v160 && hasV170Markers(metaData, catalog);
            boolean v172 = v170 && hasV172Markers(metaData, catalog);
            boolean v173 = v172 && hasV173Markers(metaData, catalog);
            boolean v180 = v173 && hasV180Markers(metaData, catalog);
            boolean v190 = v180 && hasV190Markers(metaData, catalog);
            boolean v191 = v190 && hasV191Markers(metaData, catalog);
            boolean v192 = v191 && hasV192Markers(conn);
            boolean v193 = v192 && hasV193Markers(metaData, catalog);

            if (DbType.SQLITE.getDb().equals(dbType)) {
                if (v193) {
                    log.info(">>> SQLite 检测到 V1.9.3 累积完整结构特征，当前版本 >= V1.9.3");
                    return "1.9.3";
                }
                if (v192) {
                    log.info(">>> SQLite 检测到 V1.9.2 累积完整结构与菜单授权特征（待执行 V1.9.3 关联退款列扩展），当前版本 = V1.9.2");
                    return "1.9.2";
                }
                if (v191) {
                    log.info(">>> SQLite 检测到 V1.9.1 累积完整结构特征（待补齐 V1.9.2 菜单授权），当前版本 = V1.9.1");
                    return "1.9.1";
                }
                if (v190) {
                    log.info(">>> SQLite 检测到 V1.9.0 累积完整结构特征，当前版本 >= V1.9.0");
                    return "1.9.0";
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
            boolean mysqlV190 = mysqlV180 && v190;
            boolean mysqlV191 = mysqlV190 && v191;
            boolean mysqlV192 = mysqlV191 && v192;
            boolean mysqlV193 = mysqlV192 && v193;

            if (mysqlV193) {
                log.info(">>> MySQL 检测到 V1.9.3 累积完整结构特征，当前版本 >= V1.9.3");
                return "1.9.3";
            }
            if (mysqlV192) {
                log.info(">>> MySQL 检测到 V1.9.2 累积完整结构与菜单授权特征（待执行 V1.9.3 关联退款列扩展），当前版本 = V1.9.2");
                return "1.9.2";
            }
            if (mysqlV191) {
                log.info(">>> MySQL 检测到 V1.9.1 累积完整结构特征（待补齐 V1.9.2 菜单授权），当前版本 = V1.9.1");
                return "1.9.1";
            }
            if (mysqlV190) {
                log.info(">>> MySQL 检测到 V1.9.0 累积完整结构特征，当前版本 >= V1.9.0");
                return "1.9.0";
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

    private boolean hasV190Markers(DatabaseMetaData metaData, String catalog) {
        return hasColumn(metaData, catalog, "fortune_bill", "book_converted_amount")
                && hasColumn(metaData, catalog, "fortune_file", "goods_keeper_id")
                && hasTable(metaData, catalog, "fortune_migration_quarantine")
                && hasTable(metaData, catalog, "fortune_bill_request")
                && hasColumn(metaData, catalog, "fortune_book", "bill_revision")
                && hasColumn(metaData, catalog, "fortune_bill", "goods_keeper_id")
                && hasTable(metaData, catalog, "fortune_deposit")
                && hasTable(metaData, catalog, "fortune_deposit_installment")
                && hasTable(metaData, catalog, "fortune_deposit_extra")
                && hasColumn(metaData, catalog, "fortune_bill", "deposit_id")
                && hasColumn(metaData, catalog, "fortune_bill", "deposit_bill_role");
    }

    private boolean hasV191Markers(DatabaseMetaData metaData, String catalog) {
        return hasTable(metaData, catalog, "sys_user_avatar");
    }

    private boolean hasV192Markers(Connection conn) {
        Long depositMenuId = null;
        try (PreparedStatement menuStmt = conn.prepareStatement(V192_DEPOSIT_MENU_PROBE_SQL);
             ResultSet menuRs = menuStmt.executeQuery()) {
            if (menuRs.next()) {
                depositMenuId = menuRs.getLong(1);
            }
        } catch (Exception e) {
            return false;
        }
        if (depositMenuId == null) {
            return false;
        }
        try (PreparedStatement btnStmt = conn.prepareStatement(V192_DEPOSIT_BUTTON_PROBE_SQL)) {
            btnStmt.setLong(1, depositMenuId);
            try (ResultSet btnRs = btnStmt.executeQuery()) {
                if (!btnRs.next() || btnRs.getInt(1) < 7) {
                    return false;
                }
            }
        } catch (Exception e) {
            return false;
        }
        try (PreparedStatement grantStmt = conn.prepareStatement(V192_MISSING_ROLE_GRANT_PROBE_SQL)) {
            grantStmt.setLong(1, depositMenuId);
            try (ResultSet grantRs = grantStmt.executeQuery()) {
                return grantRs.next() && grantRs.getInt(1) == 0;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private boolean hasV193Markers(DatabaseMetaData metaData, String catalog) {
        return hasColumn(metaData, catalog, "fortune_bill", "refund_of_bill_id")
                && hasColumn(metaData, catalog, "fortune_bill", "refunded_amount");
    }

    private boolean hasTable(DatabaseMetaData metaData, String catalog, String tableName) {
        try (ResultSet rs = metaData.getTables(catalog, null, tableName, new String[]{"TABLE"})) {
            return rs.next();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean hasColumn(DatabaseMetaData metaData, String catalog, String tableName, String columnName) {
        try (ResultSet rs = metaData.getColumns(catalog, null, tableName, columnName)) {
            return rs.next();
        } catch (Exception e) {
            return false;
        }
    }
}
