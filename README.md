<div align="center">

# 🌟 FortuneBoot-Server（好记）v1.9.3

**基于领域驱动设计（DDD）与 GraalVM Native Image 构建的开源自托管个人/家庭财务记账后端引擎**

<p align="center">
  <img src="https://img.shields.io/badge/Release-v1.9.3-16a34a.svg" alt="Release v1.9.3">
  <img src="https://img.shields.io/badge/JDK-25%2B-22c55e.svg" alt="JDK 25+">
  <img src="https://img.shields.io/badge/Spring%20Boot-4.0.5-2563eb.svg" alt="Spring Boot 4.0.5">
  <img src="https://img.shields.io/badge/GraalVM-Native_Image_25-ea580c.svg" alt="GraalVM Native Image">
  <img src="https://img.shields.io/badge/Database-SQLite_%7C_MySQL_8.0%2B-0891b2.svg" alt="SQLite & MySQL">
  <img src="https://img.shields.io/badge/License-MIT-3b82f6.svg" alt="MIT License">
  <img src="https://img.shields.io/badge/Author-%E5%BC%9B%E7%A5%9E%E9%99%8D%E4%B8%B4-ff69b4.svg" alt="Author">
  <img src="https://img.shields.io/badge/Copyright-@shuaichi-%23ff3f59.svg" alt="Copyright">
</p>

[在线体验](https://demo.fortuneboot.com/) · [官方网站](https://www.fortuneboot.com/) · [Web 前端源码](https://github.com/shuaichi/FortuneBoot-Ui) · [移动端 App 下载](https://www.fortuneboot.com/archives/hao-ji-appxia-zai) · [保姆级部署教程](https://github.com/shuaichi/FortuneBoot-Deploy) · [提交 Issue](https://github.com/shuaichi/FortuneBoot-Server/issues)

> 演示环境账号密码：`admin` / `admin123`

</div>

---

## 📖 项目简介与开源生态矩阵

**FortuneBoot（好记）** 是一套完全开源、零云端锁定的个人、家庭与小微团队自托管财务记账管理系统。后端工程 `FortuneBoot-Server` 采用纯粹的 **领域驱动设计（DDD）**、**策略管线模式** 与 **GraalVM 25 原生编译架构**，在提供严谨复式账务一致性与跨币种核算能力的同时，实现了单二进制文件无 JVM、无 Redis、无 Nginx 依赖的极致轻量化运行，非常适合部署于家庭 NAS、轻量云服务器或作为现代 Java 25 + Spring Boot 4 工程样板学习参考。

| 仓库 / 入口 | 角色定位 | 地址 |
| :--- | :--- | :--- |
| **FortuneBoot-Server** | 核心后端服务、Flyway 双库迁移与 GraalVM Native 容器镜像构建 | [github.com/shuaichi/FortuneBoot-Server](https://github.com/shuaichi/FortuneBoot-Server) |
| **FortuneBoot-Ui** | 基于 Vue 3.5 + Vite 8 + Tailwind CSS 4 的现代化 Web 管理工作台 | [github.com/shuaichi/FortuneBoot-Ui](https://github.com/shuaichi/FortuneBoot-Ui) |
| **FortuneBoot-Deploy** | Docker / NAS（群晖、飞牛、极空间、绿联、1Panel、宝塔）部署与迁移指南 | [github.com/shuaichi/FortuneBoot-Deploy](https://github.com/shuaichi/FortuneBoot-Deploy) |
| **FortuneBoot-App** | 支持 iOS / Android 及自签 TLS 指纹扫码配对的原生移动客户端 | [好记 App 官方下载页](https://www.fortuneboot.com/archives/hao-ji-appxia-zai) |

---

## ✨ 核心架构与 v1.9.3 硬核特性

- 🏗️ **纯粹 DDD 分层与策略管线**：严格解耦 `Command / Query / Entity / Model / Repository / Strategy / Adapter`；普通收支、跨币种转账、余额调整、单据分录（V2）与存单派生流水统一走 `BillStrategy` 策略管线与分组悲观锁落账，彻底杜绝贫血模型与跨服务循环依赖。
- 🚀 **GraalVM Native Image 毫秒级冷启动**：全链路消除动态反射与 AWT 图形库依赖，原生二进制镜像在 NAS 与 1C1G 轻量主机上实现毫秒级启动与百兆级内存占用。
- 🪶 **零外部中间件强依赖**：内置 **SQLite 3（WAL 模式）** 与 **MySQL 8.0+ / MariaDB** 双数据库引擎自动切换；登录会话持久化至 `sys_login_token` 表结合 Guava 本地高频缓存，无需额外部署 Redis。
- 🔄 **Flyway 双库智能基线与平滑迁移**：启动期根据表/列累积结构特征自动识别历史版本库并设定 Baseline；`v1.9.0` 将 12 月全部结构升级、多币种纠偏、幂等分页与定存归物脚本收敛至单一 `V1.9.0__upgrade_v1_9_0.sql`，空库与存量库一键无感升级。
- 💱 **全链路多币种折算与防静默降级守卫**：内置全球 170+ 货币汇率模板，每笔流水精确落盘账户入账金额 `converted_amount` 与账本本位币金额 `book_converted_amount`；对缺失外币汇率的历史异常流水建立 `fortune_migration_quarantine` 隔离审计机制，严防跨币种原币裸加污染净资产与统计报表。
- 🔒 **全局分组锁序、乐观修订号键集分页与双部 SHA-256 幂等**：写路径严格遵循「事务外预读 `groupId` → 事务首句 `lockGroup` → 业务 CAS → 账户 `ROUND(balance + delta, 4)` 原子调账」全局锁序；支持 `fortune_book.bill_revision` 一致性快照键集分页（Keyset Pagination）与 `(book_id, request_id)` 90 天双部 SHA-256 幂等回放。
- 🛡️ **零域名自签 TLS 8443 与容器非 Root 自动降权**：容器默认启用 ECDSA P-256 X.509 v3 SAN 自签 HTTPS（`8443` 端口），启动时强校验私钥 `0600` 权限、与静态附件目录物理隔离，并在终端打印 64 位 `SHA-256(cert.der)` 指纹与 `fortuneboot-pin://` 扫码配对二维码，随后通过 `setpriv` 自动降权至 `fortuneboot (10001:10001)` 运行。
- 🏦 **固定存款（存单）总账-子账本模型（v1.9.0 新增）**：按 `(groupId, currencyCode)` 懒加载唯一托管总账账户 `固定存款（{币种}）`（`AccountType=5`，后端全写接口 `33019` 硬只读防护），彻底解决“12/36 存单法”账户爆炸问题；支持 `30/360（对年对月）`、`Actual/365`、`Actual/360` 三大计息基准、「新购划转 / 历史存量补录」双入账模式、到期一键续存、提前支取差额自动正负冲销，以及零 AWT 纯 JSON 家庭分享快照接口。
- 📦 **单据账本 V2 与无状态账单关联归物（v1.8.0 ~ v1.9.0）**：完整覆盖报销单、债权单、债务单生命周期、分录审计与历史单据安全对账回填；支持收支账单直接关联「归物（GoodsKeeper）」，按 `book_converted_amount` 实时无状态聚合全周期持有净成本（`购买原价 + 关联支出 - 关联回血`），内置已售出防双计保护。

---

## 🛠️ 技术栈清单

| 技术组件 | 领域职责 | 版本 |
| :--- | :--- | :--- |
| **JDK** | Java 语言与运行时基座（推荐 GraalVM JDK 25） | `25+` |
| **Spring Boot** | 核心应用框架与原生 AOT 支撑 | `4.0.5` |
| **Spring Security** | 认证鉴权、方法级 `@PreAuthorize` RBAC 与安全过滤器链 | 随 Spring Boot |
| **MyBatis-Plus** | ORM 数据访问、多方言 `databaseId`（`mysql` / `sqlite`）适配 | `3.5.16` |
| **Flyway** | 双数据库版本化自动迁移与存量库智能基线探测 | `12.2.0` |
| **Druid / HikariCP** | 数据库连接池（MySQL 模式启用 Druid，SQLite 模式启用单写连接 HikariCP） | `1.2.28` / 内置 |
| **Quartz** | 周期记账（Cron）、每日资产负债快照与幂等收据 TTL 清理调度 | 随 Spring Boot |
| **GraalVM Native Image** | 原生机器码编译（`native-maven-plugin 0.11.5`） | `25` |
| **SpringDoc OpenAPI** | OpenAPI 3 / Swagger UI 在线接口契约文档 | `3.0.2` |
| **JJWT** | JWT 会话签名与解析（配合数据库令牌续期与踢下线） | `0.13.0` |
| **Guava** | 本地高性能内存缓存模板 | `33.5.0-jre` |
| **Hutool** | 通用工具集与 RSA/对称加解密支撑 | `5.8.44` |
| **Apache POI** | 账单、单据对账与存单台账 Excel 导入导出（含公式注入防护） | `5.5.1` |
| **ip2region** | 离线 IP 归属地定位库 | `3.3.6` |
| **MySQL Connector / SQLite JDBC** | 双数据库底层 JDBC 驱动 | `8.4.0` / `3.51.3.0` |
| **Lombok** | 编译期样板代码精简 | `1.18.44` |

---

## 🧱 DDD 模块架构设计

### 工程目录结构

```text
FortuneBoot-Server
├── fortuneboot-starter         # 应用启动入口、静态前端托管、GraalVM Native 配置与全量集成测试套件
├── fortuneboot-rest            # REST 接口层（common 登录/配置/文件、fortune 记账核心、system 系统管理）
├── fortuneboot-support         # 领域业务层（Application/Domain Service、Model/Factory、Repository、BillStrategy、Adapter、Guard）
├── fortuneboot-dao             # 数据持久层（MyBatis-Plus Mapper 与 MySQL/SQLite 双方言 XML）
├── fortuneboot-domain          # 领域契约层（Entity、Command、Query、VO、DTO、BO）
├── fortuneboot-infrastructure  # 基础设施层（双数据源自动装配、Flyway、Security、TLS 指纹审计、全局异常、限流、XSS 过滤）
├── fortuneboot-common          # 公共核心层（ResponseDTO、PageDTO、业务枚举、错误码、本地密钥引导、工具类）
├── docs/freeze/                # 服务端 API 契约不可变封版清单（SHA-256 端点门禁校验）
├── sql/                        # 全量参考脚本 fortune-all.sql 与手工增量参考脚本（正常启动由 Flyway 自动接管）
├── Dockerfile                  # 三阶段全源码构建镜像（前端构建 -> GraalVM Native 编译 -> Debian 13 Slim 运行时）
├── Dockerfile.runtime          # CI 多架构（amd64/arm64）预编译原生二进制极简运行时镜像
└── docker-entrypoint.sh        # 容器零域名自签 TLS 引导、0600 私钥门禁、配对二维码渲染与 10001 非 Root 降权脚本
```

### 模块依赖拓扑

```mermaid
graph TB
    A["fortuneboot-starter (启动入口与集成测试)"] --> B["fortuneboot-rest (REST 控制器层)"]
    B --> C["fortuneboot-support (领域模型 / 策略管线 / 服务层)"]
    C --> D["fortuneboot-dao (MyBatis-Plus Mapper 层)"]
    C --> G["fortuneboot-common (公共契约与枚举层)"]
    D --> E["fortuneboot-domain (Entity / Command / Query / VO)"]
    E --> F["fortuneboot-infrastructure (安全 / 双数据源 / Flyway / TLS)"]
    F --> G
```

---

## 🎯 核心业务模块全景

### 1. 家庭与个人财务核心域（`fortune`）

| 业务模块 | 核心能力说明 |
| :--- | :--- |
| **分组与多账本协作** | 以「分组（Group）」为资产总账边界，组内支持多账本隔离、4 套内置场景模板及家庭成员邀请协同（管理员 / 编辑 / 访客细粒度角色）。 |
| **全类型账户与每日快照** | 覆盖活期、信用账户、资产账户、贷款账户与系统托管的**固定存款总账账户（`AccountType=5`）**；Quartz 每日自动生成 `fortune_balance_snapshot` 支撑净资产历史曲线。 |
| **高阶账单流水引擎** | 支持支出、收入、跨币种转账、余额调整与单据/存单派生流水；支持单笔多分类分摊、多标签、家庭成员归属、交易对象、多格式附件上传、待确认流水核销及 Excel 事务级导入导出。 |
| **固定存款（存单）管理** | `GL + Sub-Ledger` 架构，支持整存整取 / 定期付息 / 大额存单 / 通知存款、三大计息基准（`30/360`、`Actual/365`、`Actual/360`）、新购划转与历史存量补录、7 天到期提醒、分期派息确认、额外贴息、一键本金/本息转存、提前支取自动正负冲销及家庭财富分享快照。 |
| **单据闭环工作台（V2）** | 覆盖**报销单、债权单、债务单**的创建、分录挂接、待确认核销、结清归档、重开、全链路 JSON 审计日志及历史单据对账安全回填。 |
| **归物（全周期持有成本）** | 记录大宗物品服役周期、按天/按次使用成本；支持普通收支账单直接关联归物（配件、维修、保养、二手回血），实时按账本本位币无状态聚合真实累计净投入，并内置已售出防双计保护。 |
| **周期记账（Cron）** | 基于 Quartz + Cron 表达式自动执行房贷、房租、定投、订阅扣费与工资入账，支持停机错漏恢复策略与执行日志追踪。 |
| **多维统计与安全回收站** | 收入/支出趋势、分类/标签/交易对象/成员占比、资产负债分布；账本、账户、分类、标签、交易对象均配备引用守卫（`ReferenceGuard`）与两阶段回收站防误删保护。 |

### 2. 系统治理与安全支撑域（`system` & `common`）

| 支撑模块 | 核心能力说明 |
| :--- | :--- |
| **零硬编码密钥自举** | 未显式配置 `TOKEN_SECRET` 或 RSA 密钥对时，`LocalSecretBootstrap` 自动在数据目录原子生成并持久化实例专属 `.fortuneboot-secrets.properties`（`0600` 权限），兼顾零配置体验与重启会话持久性。 |
| **密码传输加密与初始口令防护** | `/getConfig` 动态协商 RSA 公钥加密口令传输；`AdminCredentialBootstrap` 支持通过环境变量自定义或首次启动随机化默认 `admin` 密码。 |
| **RBAC、审计与运维监控** | 菜单/按钮级权限、数据权限隔离、操作日志、登录日志、在线用户强退、系统参数动态配置、通知公告及主机/JVM 运行监控。 |

---

## 🚀 本地开发快速开始

### 环境要求

- **JDK**：`25+`（需构建原生二进制时推荐使用 GraalVM JDK 25）
- **Maven**：`3.9+`
- **数据库**：零配置使用内置 **SQLite**（默认），或生产部署使用 **MySQL 8.0+ / MariaDB 10.6+**

### 方式一：SQLite 零配置一键启动（推荐本地开发与功能体验）

仓库默认已配置为 SQLite 模式（`db.type: ${DB_TYPE:sqlite}`），无需安装 MySQL 或 Redis，无需手动执行任何 SQL：

```bash
git clone https://github.com/shuaichi/FortuneBoot-Server.git
cd FortuneBoot-Server
mvn clean package -DskipTests
java -jar fortuneboot-starter/target/fortuneboot-starter-1.9.3-exec.jar
```

启动后，Flyway 会自动在 `./data/fortuneboot.db` 创建完整表结构并写入初始菜单、角色、默认账本与全球货币汇率模板，服务默认监听 `http://localhost:8080`。

### 方式二：MySQL 8.0+ 模式启动

1. 创建 UTF-8 数据库：

```sql
CREATE DATABASE IF NOT EXISTS fortune_boot CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

2. 通过环境变量切换到 MySQL 模式启动（Flyway 自动完成建表或增量升级，**切勿提前手工导入旧版残缺 SQL**）：

```bash
DB_TYPE=mysql \
DB_HOST=127.0.0.1 \
DB_PORT=3306 \
DB_NAME=fortune_boot \
DB_USERNAME=root \
DB_PASSWORD=your_password \
java -jar fortuneboot-starter/target/fortuneboot-starter-1.9.3-exec.jar
```

### 运行全量自动化测试门禁

后端测试套件默认基于隔离的临时 SQLite 实例运行，无需外部数据库依赖即可验证全量 330+ 项单元与真实事务集成测试：

```bash
mvn -B clean test
```

---

## ⚙️ 核心配置与环境变量参考

### 环境变量全表（容器与生产部署推荐）

| 环境变量 | 说明 | 默认值（JAR 本地 / Docker 容器） |
| :--- | :--- | :--- |
| `DB_TYPE` | 数据库引擎（`sqlite` 或 `mysql`） | `sqlite` |
| `DB_PATH` | SQLite 数据库文件路径 | `./data/fortuneboot.db`（容器 `/data/fortuneboot.db`） |
| `DB_HOST` | MySQL 主机地址（`DB_TYPE=mysql` 时生效） | `127.0.0.1` / `localhost` |
| `DB_PORT` | MySQL 端口 | `3306` |
| `DB_NAME` | MySQL 数据库名 | `fortune_boot` |
| `DB_USERNAME` | MySQL 用户名 | `root`（`prod` 环境需显式传入） |
| `DB_PASSWORD` | MySQL 密码 | 需显式传入 |
| `FILE_BASE_DIR` | 账单与归物附件持久化根目录（严禁与 TLS 私钥目录混放） | 本地按 Profile / 容器 `/data/fortuneboot` |
| `SERVER_TIMEZONE` | 服务端业务与定时任务标准时区（同步注入 `/getConfig`） | `Asia/Shanghai` |
| `TLS_ENABLED` | 容器入口是否启用零域名自签 HTTPS（仅 Docker 镜像入口生效） | 容器默认 `true`（反代 HTTP 场景设为 `false`） |
| `SERVER_PORT` | HTTP/HTTPS 监听端口 | JAR 默认 `8080`；容器 TLS 开启时默认 `8443` |
| `TLS_EXTRA_SANS` | 容器首次生成自签证书时追加的局域网 IP / 域名 SAN（逗号分隔） | 空（自动探测容器网卡 IP，可配如 `IP:192.168.1.10,DNS:nas.local`） |
| `FORTUNEBOOT_ADMIN_PASSWORD` | 首次启动自动将默认初始 `admin` 密码重置为该强口令 | 空（保持演示初始口令并打印安全告警） |
| `FORTUNEBOOT_RANDOMIZE_DEFAULT_ADMIN` | 设为 `true` 时首次启动自动为默认 `admin` 生成高强度随机口令 | `false` |
| `FORTUNEBOOT_SECRET_FILE` | 实例持久化密钥文件路径（自动保存 JWT 与 RSA 密钥对） | 自动落于数据目录 `.fortuneboot-secrets.properties` |
| `TOKEN_SECRET` | 自定义固定 JWT 签名密钥（多副本部署必填） | 自动从 `FORTUNEBOOT_SECRET_FILE` 生成或加载 |
| `TOKEN_AUTO_REFRESH_TIME` | 登录令牌自动续期阈值（分钟） | `21600`（15 天） |
| `RSA_PRIVATE_KEY` / `RSA_PUBLIC_KEY` | 自定义固定 2048 位 RSA 密钥对（Base64） | 自动从 `FORTUNEBOOT_SECRET_FILE` 生成或加载 |
| `SWAGGER_ENABLE` | 生产环境是否开启 Swagger / OpenAPI 文档接口 | `dev` 默认开启，`prod` 默认 `false` |
| `DRUID_STAT_VIEW_ENABLED` | MySQL 模式下是否开启 Druid 监控面板 | `prod` 默认 `false` |
| `DRUID_USERNAME` / `DRUID_PASSWORD` | Druid 监控面板登录凭证 | 按需配置 |

---

## 🗄️ 数据库迁移体系（Flyway `V1.0.0 ~ V1.9.3`）

FortuneBoot 完整托管了 MySQL 与 SQLite 双引擎的版本化迁移脚本，**任何新装或跨版本升级用户直接启动新版本服务即可自动完成数据库迁移**：

- **MySQL 迁移链**：`fortuneboot-infrastructure/src/main/resources/db/migration/mysql/`（`V1.0.0` → `V1.9.0` → `V1.9.1` → `V1.9.3__upgrade_v1_9_2.sql`）
- **SQLite 迁移链**：`fortuneboot-infrastructure/src/main/resources/db/migration/sqlite/`（`V1.5.0` → `V1.9.0` → `V1.9.1` → `V1.9.3__upgrade_v1_9_2.sql`）
- **离线 DBA 参考脚本（`sql/` 目录）**：`sql/fortune-all.sql` 为同步至 `v1.9.3` 的 MySQL 全量建表与初始数据参考脚本（零 `--` 单行注释）；`sql/fortune-update-v1.9.0.sql` 为 `v1.8.x -> v1.9.0` 手工升级脚本；`sql/fortune-update-v1.9.1.sql` 为 `v1.9.0 -> v1.9.1` 增量升级脚本；`sql/fortune-update-v1.9.3.sql` 为 `v1.9.1 -> v1.9.3` 存单菜单与存量角色权限补挂脚本。

---

## 📦 容器部署与 GraalVM Native 构建

### 1. Docker 一键运行（预编译多架构 Native 镜像，内置 Web 前端）

官方镜像同时推送至 DockerHub（`shuaichi/fortuneboot`）与阿里云镜像仓库（`registry.cn-hangzhou.aliyuncs.com/chishenjianglin/fortuneboot`），支持 `linux/amd64` 与 `linux/arm64`。

**模式 A：零域名 HTTPS 直连模式（容器默认，原生支持移动端 App 扫码绑定 TLS 指纹）**

```bash
docker run -d \
  --name fortuneboot \
  -p 8443:8443 \
  -v fortuneboot-data:/data \
  -e TLS_EXTRA_SANS="IP:192.168.1.100" \
  shuaichi/fortuneboot:latest
```

启动后浏览器访问 `https://你的IP:8443`；执行 `docker logs fortuneboot` 可直接查看终端打印的 **64 位证书指纹** 与 **App 扫码配对二维码**。

**模式 B：HTTP 反向代理模式（适合前置 Nginx / Caddy / 1Panel / Lucky / Cloudflare Tunnel 卸载 SSL）**

```bash
docker run -d \
  --name fortuneboot \
  -p 8080:8080 \
  -v fortuneboot-data:/data \
  -e TLS_ENABLED=false \
  -e SERVER_PORT=8080 \
  shuaichi/fortuneboot:latest
```

> 更完整的 MySQL `docker-compose.yml`、群晖 / 飞牛 fnOS / 极空间 / 绿联 UGOS Pro 图文教程及数据备份方法，请查阅 **[FortuneBoot-Deploy 部署仓库](https://github.com/shuaichi/FortuneBoot-Deploy)**。

### 2. 本地编译 GraalVM Native 原生可执行文件

```bash
mvn clean install -DskipTests
mvn package -Pnative -DskipTests -pl fortuneboot-starter
./fortuneboot-starter/target/fortuneboot-starter
```

---

## 📅 版本演进日志

| 版本 | 核心里程碑说明 |
| :--- | :--- |
| **v1.9.3** | 🛠️ **存量升级存单菜单自动补挂、后台线程零刷屏与全栈单据命名统一**：新增 `V1.9.3` 双库幂等增量迁移脚本（严守已发版 `V1.9.0` / `V1.9.1` 0 字节漂移与 Druid WallFilter 零注释铁律），防主键冲突补挂「存单管理」菜单、7 项子按钮权限并向所有拥有「账户管理」的存量角色及内置角色自动授权；重构 `CustomMetaObjectHandler` 非抛异常安全上下文判定并保护显式预设审计字段，根治启动与定时任务红色告警刷屏；全平台统一单据三大类型命名为「报销单 / 债权单 / 债务单」。 |
| **v1.9.1** | 🔐 **头像双模存储、存单异日次月起付与 Web-App 一键配对**：独立拆分 `V1.9.1` Flyway 双库增量脚本（严守 `V1.9.0` CRC32 零漂移），新增 `sys_user_avatar` BLOB / 安全磁盘双模动态存储、三级零 404 回退强缓存读取与超管无损迁移；修正周期付息存单异日固定 `payDay` 次月合并起付与 `30/360` 到期尾差封顶找平；新增已登录态 `GET /system/user/profile/appPairingInfo` 与 `FORTUNEBOOT_TLS_CERT_SHA256` 一键扫码配对支持。 |
| **v1.9.0** | 🏦 **定存全生命周期、家庭分享与架构封版升级**：新增固定存款（存单）`GL + Sub-Ledger` 模型（`AccountType=5` 只读托管总账、三大计息基准、新购/存量补录双模式、一键续存、提前支取冲销、零 AWT 家庭分享快照）；新增无状态多币种账单关联归物与已售防双计；整合零域名自签 TLS `8443` 指纹配对与 `10001` 非 Root 降权、`fortune_migration_quarantine` 跨币种汇率防静默降级、`bill_revision` 一致性键集分页及双部 SHA-256 幂等收据，并将 12 月全量 SQL 合一至单一 `V1.9.0` Flyway 迁移。 |
| **v1.8.1** | 历史单据人工对账确认、安全回填报告导出与稳定性优化。 |
| **v1.8.0** | 全面重构单据账本 V2（报销单 / 债权单 / 债务单），引入乐观锁版本号、分录幂等请求表与完整 JSON 审计轨迹。 |
| **v1.7.0 ~ v1.7.3** | 新增每日账户余额历史快照（`fortune_balance_snapshot`）支撑净资产趋势图；新增账单附加费分类修复及账户/分类/标签/成员/交易对象自定义图标体系。 |
| **v1.6.0** | 新增家庭/团队成员维度（`fortune_member`），支持按成员归集与分析收支占比。 |
| **v1.5.0** | 重大轻量化重构：移除 Redis 依赖，登录令牌持久化至 `sys_login_token`；新增 SQLite 双引擎支持与 GraalVM Native Image 构建管线。 |
| **v1.4.0** | 角色与用户体系新增超级管理员标识与细粒度保护。 |
| **v1.3.0** | 初版单据管理功能上线（报销单与借款单挂靠）。 |
| **v1.2.0** | 新增基于 Quartz + Cron 表达式的周期记账规则与错漏补偿引擎。 |
| **v1.1.0** | 独创归物（GoodsKeeper）资产持有周期与日均/次均折旧成本核算。 |
| **v1.0.0** | 首个正式版本发布：多分组、多账本、多币种、树形分类、标签、交易对象、RBAC 权限与核心账单策略。 |

---

## 💡 开发者与贡献指南

- **文件编码**：在 IntelliJ IDEA 中，请确保 `Settings -> Editor -> File Encodings -> Properties Files` 设为 `UTF-8`。
- **代码风格**：提交代码前请导入项目根目录下的 `GoogleStyle.xml` 格式化模板。
- **契约门禁**：新增或修改任何 `@RestController` 端点后，需同步更新 `docs/freeze/M0_SERVER_FREEZE_MANIFEST.md` 并通过 `FortuneM0P4ServerTlsAndFreezeGateTest` 校验，确保 Web 与移动端 App 契约零漂移。
- **接口文档**：开发环境开启 `SWAGGER_ENABLE=true` 时，可通过 `http://localhost:8080/swagger-ui/index.html` 与 `http://localhost:8080/v3/api-docs` 调试接口。

---

## 🤝 社区交流与开源许可

有任何架构探讨、功能建议或 Bug 反馈，欢迎提交 Issue 或 Pull Request！

- **官方 QQ 交流群**：[![加入QQ群](https://img.shields.io/badge/QQ%E7%BE%A4-1009576058-2563eb.svg)](https://qm.qq.com/q/M2zyt7vxyG)
- **开源协议**：本项目基于 [MIT License](LICENSE) 宽松开源，可自由使用、修改与分发。如果觉得好记对您的个人或家庭理财有帮助，欢迎点亮右上角 **Star ⭐️** 支持项目持续迭代！
