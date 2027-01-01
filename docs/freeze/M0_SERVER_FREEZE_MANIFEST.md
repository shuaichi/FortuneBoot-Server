# FortuneBoot-Server v1.9.3 服务端不可变封版清单（兼容 M0 v1.8.2-freeze / v1.9.0 / v1.9.1 / v1.9.2 基线）

本文档为好记（FortuneBoot）v3.0 冻结规范 **M0 阶段服务端封版权威清单**，由自动化门禁测试 `FortuneM0P4ServerTlsAndFreezeGateTest` 在每次构建期针对真实 Spring Web 上下文、DTO 字节码反射元数据与容器配置文件执行逐项一致性校验。任何未获架构解冻批准的端点增删改、`@Size` 校验回退或明文密钥入库均会导致门禁硬阻断。

## 一、主干快进与 Git 祖先链证明

- **封版分支**：`feat/v1.8.2-m0-freeze`
- **正式封版附注标签**：`v1.8.2-freeze`（唯一指向 M0 服务端封版与全量 CI 测试隔离加固收官提交）
- **历史取证锚点**：`839f0b2a11a8d509fa1516c2acd023b9e7d15312`
- **对齐主干安全加固基线**：`952d1dde2acebeeed309bb2a87d61bcbc5a88c63`
  - 祖先链核验：`git merge-base --is-ancestor 839f0b2a11a8d509fa1516c2acd023b9e7d15312 952d1dde2acebeeed309bb2a87d61bcbc5a88c63` 为真（返回码 `0`）。
- **M0 四组原子演进链**：
  1. **`M0-P1`**：`6494e9fefbfe812610aa458bb2438892990adf5f` — 闭合 `G-M0-02`（`M0-S1` 版本统一 `1.8.2`、`M0-S2` 匿名 `/getConfig` 口令 RSA 能力位与 `serverTimezone`、`M0-S3` `[RSA-KEY-AUDIT]` 启动期 X.509 公钥指纹审计、`M0-S6` `FortuneBillQuery.billIds` 500 上限与 `FortuneAccountAdjustCommand.title` 50 上限）。
  2. **`M0-P2`**：`2526be4d6e5c7ae9237b88612f4f6ebb4e9cd292` — 完成 `M0-S5`（Flyway `V1.8.2.1` `fortune_migration_quarantine` 隔离表、双库备份与 SQLite `VACUUM INTO` + `PRAGMA` 校验器、全仓 59 处跨币种统计 `EXISTS` 防静默降级守卫、策略对齐多币种回填与 `T1~T8` 时间归一化）。
  3. **`M0-P3`**：`e85594c66a135b48d641d4d050875dd148ef0ed9` — 闭合 `G-M0-03`（Flyway `V1.8.2.2`、`M0-S4` 写侧 `tradeTime` 区分策略、十类写路径 `fortune_book.bill_revision` 同事务原子 `+1`、单一快照四象限双排序键集分页、`M0-S7` 双部 SHA-256 幂等收据、`28016` 冲突码、三态响应头 `ACTIVE | RECYCLED | DELETED` 与两步式 `LIMIT 1000` 90 天 TTL 清理）。
  4. **`M0-P4A`**：`e21655b1cf44a9687ab0551b6290fd0c7d6d147c` — 闭合服务端 `G-M0-01` 与 `G-M0-04`（`M0-S8` 容器零域名开箱自签 TLS `8443`、`0600` 私钥双层强校验、完整 64 位 `SHA-256(cert.der)` 指纹与 `fortuneboot-pin://` 终端配对二维码、257 端点不可变封版清单）。
  5. **`M0-CI-Fix`**：由附注标签 **`v1.8.2-freeze`** 唯一指向 — 根治全量 `mvn test` 跨测试上下文静态引用（`CacheService` / `SpringUtil` / `TableInfoHelper`）、内存汇率模板污染与共享库默认 `pageSize=10` 分页截断问题，确保正序与逆序全量构建 100% 零错误通过。

## 二、全仓 257 个生效 HTTP 端点不可变清单与 SHA-256 摘要

### 2.1 端点统计与摘要

- **控制器范围**：`com.fortuneboot.rest.*` 下全部 **26** 个控制器（含 `SpaForwardController`），经 Spring `RequestMappingHandlerMapping` 实测提取共 **256** 条生效 HTTP 映射（已过滤 Spring Boot 内置 `BasicErrorController` 与 SpringDoc 文档内置资源端点）。
- **安全过滤器端点**：`SecurityConfig` 注册 **1** 条 `POST /logout` 登出端点。
- **生效 HTTP 端点总数**：`256 + 1 = 257` 条（M0 全程零新增、零删除、零签名漂移）。
- **规范化文本规则**：每行格式为 `<HTTP_METHOD> <PATH>`，按 UTF-8 字典序升序排列，行间以单个 `\n`（LF）连接，首尾无多余空行。
- Endpoints-Canonical-SHA256: `5089ff5d3f720ae21b124f85e092b6153d98def693a92d8d6c0b889552e44b6d`

### 2.2 分控制器映射计数明细

| 序号 | 模块包 | 控制器 / 配置类 | 生效端点条数 |
| ---: | :--- | :--- | ---: |
| 1 | `com.fortuneboot.rest.common` | `FileRest` | 3 |
| 2 | `com.fortuneboot.rest.common` | `LoginRest` | 12 |
| 3 | `com.fortuneboot.rest.common` | `SpaForwardController` | 2 |
| 4 | `com.fortuneboot.rest.fortune` | `FortuneAccountRest` | 20 |
| 5 | `com.fortuneboot.rest.fortune` | `FortuneBillRest` | 14 |
| 6 | `com.fortuneboot.rest.fortune` | `FortuneBookRest` | 12 |
| 7 | `com.fortuneboot.rest.fortune` | `FortuneCategoryRest` | 11 |
| 8 | `com.fortuneboot.rest.fortune` | `FortuneCurrencyRest` | 2 |
| 8a | `com.fortuneboot.rest.fortune` | `FortuneDepositRest` | 17 |
| 9 | `com.fortuneboot.rest.fortune` | `FortuneFileRest` | 1 |
| 10 | `com.fortuneboot.rest.fortune` | `FortuneFinanceOrderRest` | 8 |
| 11 | `com.fortuneboot.rest.fortune` | `FortuneFinanceOrderV2Rest` | 15 |
| 12 | `com.fortuneboot.rest.fortune` | `FortuneGoodsKeeperRest` | 10 |
| 13 | `com.fortuneboot.rest.fortune` | `FortuneGroupRest` | 17 |
| 14 | `com.fortuneboot.rest.fortune` | `FortuneIncludeRest` | 30 |
| 15 | `com.fortuneboot.rest.fortune` | `FortuneMemberRest` | 9 |
| 16 | `com.fortuneboot.rest.fortune` | `FortunePayeeRest` | 13 |
| 17 | `com.fortuneboot.rest.fortune` | `FortuneRecurringBillRest` | 9 |
| 18 | `com.fortuneboot.rest.fortune` | `FortuneTagRest` | 17 |
| 19 | `com.fortuneboot.rest.system` | `MonitorRest` | 3 |
| 19a | `com.fortuneboot.rest.system` | `AvatarAccessRest` | 1 |
| 20 | `com.fortuneboot.rest.system` | `SysConfigRest` | 10 |
| 21 | `com.fortuneboot.rest.system` | `SysLogsRest` | 6 |
| 22 | `com.fortuneboot.rest.system` | `SysMenuRest` | 6 |
| 23 | `com.fortuneboot.rest.system` | `SysNoticeRest` | 6 |
| 24 | `com.fortuneboot.rest.system` | `SysProfileRest` | 6 |
| 25 | `com.fortuneboot.rest.system` | `SysRoleRest` | 12 |
| 26 | `com.fortuneboot.rest.system` | `SysUserRest` | 10 |
| 27 | `com.fortuneboot.config` | `SecurityConfig` (`POST /logout`) | 1 |
| **合计** | — | **28 个控制器 + SecurityConfig** | **283** |

### 2.3 全量 257 条字典序生效 HTTP 端点清单

```endpoints
DELETE /fortune/account/{groupId}/{accountId}/remove
DELETE /fortune/bill/{bookId}/{billId}/remove
DELETE /fortune/book/base/{bookId}/remove
DELETE /fortune/category/{bookId}/{categoryId}/remove
DELETE /fortune/finance/order/{bookId}/{orderId}/remove
DELETE /fortune/goods/keeper/{bookId}/{keeperId}/remove
DELETE /fortune/group/{groupId}/remove
DELETE /fortune/group/{relationId}/removeGroupUser
DELETE /fortune/member/{bookId}/{memberId}/remove
DELETE /fortune/payee/{bookId}/{payeeId}/remove
DELETE /fortune/recurring/bill/{bookId}/{ruleId}/removeRule
DELETE /fortune/tag/{bookId}/{tagId}/remove
DELETE /logs/loginLogs
DELETE /logs/operationLogs
DELETE /monitor/onlineUser/{tokenId}
DELETE /system/config/{configId}
DELETE /system/configs/cache
DELETE /system/menus/{menuId}
DELETE /system/notices
DELETE /system/role/users/{userIds}/grant/bulk
DELETE /system/role/{roleId}
DELETE /system/user/profile
DELETE /system/users/{userIds}
GET /
GET /**/{path:[^.]*}
GET /captchaImage
GET /file/download
GET /fortune/account/getPage
GET /fortune/account/{groupId}/getEnableList
GET /fortune/bill/excel
GET /fortune/bill/file/{billId}/getByBillId
GET /fortune/bill/getPage
GET /fortune/bill/import/excel
GET /fortune/bill/{bookId}/excelTemplate
GET /fortune/bill/{bookId}/{billId}/refunds
GET /fortune/book/base/getPage
GET /fortune/book/base/{bookId}/getBookById
GET /fortune/book/base/{groupId}/getByGroupId
GET /fortune/book/base/{groupId}/getEnableList
GET /fortune/category/getList
GET /fortune/category/getListPage
GET /fortune/category/getPage
GET /fortune/category/{bookId}/getEnableList
GET /fortune/currency
GET /fortune/deposit/exportHuman
GET /fortune/deposit/exportMachine
GET /fortune/deposit/getPage
GET /fortune/deposit/overview
GET /fortune/deposit/reminders
GET /fortune/deposit/shareSnapshot
GET /fortune/deposit/{bookId}/{depositId}
GET /fortune/finance/order/getPage
GET /fortune/finance/order/v2/page
GET /fortune/finance/order/v2/{bookId}/options
GET /fortune/finance/order/v2/{bookId}/reconciliation
GET /fortune/finance/order/v2/{bookId}/reconciliation/export
GET /fortune/finance/order/v2/{bookId}/summary
GET /fortune/finance/order/v2/{bookId}/{orderId}
GET /fortune/finance/order/v2/{bookId}/{orderId}/audit
GET /fortune/finance/order/v2/{bookId}/{orderId}/entries
GET /fortune/finance/order/{bookId}/getUsingFinanceOrderList
GET /fortune/goods/keeper/file/{keeperId}/getByGoodsKeeperId
GET /fortune/goods/keeper/getPage
GET /fortune/goods/keeper/{bookId}/getGoodsKeeperStatistics
GET /fortune/goods/keeper/{bookId}/options
GET /fortune/goods/keeper/{bookId}/{goodsKeeperId}/bills
GET /fortune/goods/keeper/{bookId}/{keeperId}/files
GET /fortune/group/getBookTemplate
GET /fortune/group/getCurrencyTemplate
GET /fortune/group/getDefaultGroupId
GET /fortune/group/getEnableList
GET /fortune/group/getPage
GET /fortune/group/getRoleTypes
GET /fortune/group/{groupId}/getByGroupId
GET /fortune/group/{groupId}/getGroupUser
GET /fortune/group/{id}/getBookTemplateRemarkById
GET /fortune/include/dashboard
GET /fortune/include/exportReport
GET /fortune/include/getAccountBalanceTrend
GET /fortune/include/getAccountInclude
GET /fortune/include/getBillCompare
GET /fortune/include/getBillRank
GET /fortune/include/getBillStatistics
GET /fortune/include/getBillTypeDistribution
GET /fortune/include/getCalendarHeatmap
GET /fortune/include/getCategoryExpense
GET /fortune/include/getCategoryIncome
GET /fortune/include/getDateInclude
GET /fortune/include/getDisplayConfig
GET /fortune/include/getExpenseTrends
GET /fortune/include/getIncludePolicy
GET /fortune/include/getIncomeExpenseCalendar
GET /fortune/include/getIncomeTrends
GET /fortune/include/getMemberInclude
GET /fortune/include/getPayeeExpense
GET /fortune/include/getPayeeIncome
GET /fortune/include/getTagExpense
GET /fortune/include/getTagIncome
GET /fortune/include/{bookId}/getFinanceProfit
GET /fortune/include/{bookId}/getLoanOverview
GET /fortune/include/{groupId}/getAssetsByAccountType
GET /fortune/include/{groupId}/getCreditCardOverview
GET /fortune/include/{groupId}/getFortuneAssetsLiabilities
GET /fortune/include/{groupId}/getTotalAssets
GET /fortune/include/{groupId}/getTotalLiabilities
GET /fortune/include/{groupId}/netAssetsTrend
GET /fortune/member/getPage
GET /fortune/member/{bookId}/getEnableList
GET /fortune/payee/getPage
GET /fortune/payee/{bookId}/getEnableList
GET /fortune/recurring/bill/getRecoveryStrategy
GET /fortune/recurring/bill/getRulePage
GET /fortune/recurring/bill/{bookId}/{ruleId}/getLogByRuleId
GET /fortune/tag/getList
GET /fortune/tag/getListPage
GET /fortune/tag/getPage
GET /fortune/tag/{bookId}/getEnableList
GET /getAllowRegisterRoles
GET /getApiVersion
GET /getConfig
GET /getIcp
GET /getLoginUserInfo
GET /getRouters
GET /getRsaPublicKey
GET /logs/loginLogs
GET /logs/loginLogs/excel
GET /logs/operationLogs
GET /logs/operationLogs/excel
GET /monitor/onlineUsers
GET /monitor/serverInfo
GET /profile/avatar/{fileName}
GET /system/config/avatarStorage
GET /system/config/getSystemConfigOptions
GET /system/config/{configId}
GET /system/configs
GET /system/menus
GET /system/menus/dropdown
GET /system/menus/{menuId}
GET /system/notices
GET /system/notices/database/slave
GET /system/notices/{noticeId}
GET /system/role/list
GET /system/role/{roleId}
GET /system/role/{roleId}/allocated/list
GET /system/role/{roleId}/unallocated/list
GET /system/user/profile
GET /system/user/profile/appPairingInfo
GET /system/users
GET /system/users/excel
GET /system/users/excelTemplate
GET /system/users/{userId}
GET /{path:[^.]*}
PATCH /fortune/account/balanceAdjust
PATCH /fortune/account/{groupId}/{accountId}/canExpense
PATCH /fortune/account/{groupId}/{accountId}/canIncome
PATCH /fortune/account/{groupId}/{accountId}/canTransferIn
PATCH /fortune/account/{groupId}/{accountId}/canTransferOut
PATCH /fortune/account/{groupId}/{accountId}/cannotExpense
PATCH /fortune/account/{groupId}/{accountId}/cannotIncome
PATCH /fortune/account/{groupId}/{accountId}/cannotTransferIn
PATCH /fortune/account/{groupId}/{accountId}/cannotTransferOut
PATCH /fortune/account/{groupId}/{accountId}/disable
PATCH /fortune/account/{groupId}/{accountId}/enable
PATCH /fortune/account/{groupId}/{accountId}/excludeAccount
PATCH /fortune/account/{groupId}/{accountId}/includeAccount
PATCH /fortune/account/{groupId}/{accountId}/moveToRecycleBin
PATCH /fortune/account/{groupId}/{accountId}/putBack
PATCH /fortune/bill/{bookId}/{billId}/confirm
PATCH /fortune/bill/{bookId}/{billId}/exclude
PATCH /fortune/bill/{bookId}/{billId}/include
PATCH /fortune/bill/{bookId}/{billId}/unConfirm
PATCH /fortune/book/base/{bookId}/disable
PATCH /fortune/book/base/{bookId}/enable
PATCH /fortune/book/base/{bookId}/moveToRecycleBin
PATCH /fortune/book/base/{bookId}/putBack
PATCH /fortune/book/base/{bookId}/setDefaultBook
PATCH /fortune/category/{bookId}/{categoryId}/disable
PATCH /fortune/category/{bookId}/{categoryId}/enable
PATCH /fortune/category/{bookId}/{categoryId}/moveToRecycleBin
PATCH /fortune/category/{bookId}/{categoryId}/putBack
PATCH /fortune/finance/order/{bookId}/{orderId}/close
PATCH /fortune/finance/order/{bookId}/{orderId}/reopen
PATCH /fortune/finance/order/{bookId}/{orderId}/using
PATCH /fortune/goods/keeper/{bookId}/{goodsKeeperId}/incrementUsage
PATCH /fortune/group/{groupId}/disable
PATCH /fortune/group/{groupId}/enable
PATCH /fortune/group/{groupId}/setDefaultGroup
PATCH /fortune/member/{bookId}/{memberId}/disable
PATCH /fortune/member/{bookId}/{memberId}/enable
PATCH /fortune/member/{bookId}/{memberId}/moveToRecycleBin
PATCH /fortune/member/{bookId}/{memberId}/putBack
PATCH /fortune/payee/{bookId}/{payeeId}/canExpense
PATCH /fortune/payee/{bookId}/{payeeId}/canIncome
PATCH /fortune/payee/{bookId}/{payeeId}/cannotExpense
PATCH /fortune/payee/{bookId}/{payeeId}/cannotIncome
PATCH /fortune/payee/{bookId}/{payeeId}/disable
PATCH /fortune/payee/{bookId}/{payeeId}/enable
PATCH /fortune/payee/{bookId}/{payeeId}/moveToRecycleBin
PATCH /fortune/payee/{bookId}/{payeeId}/putBack
PATCH /fortune/recurring/bill/{bookId}/{ruleId}/disableRule
PATCH /fortune/recurring/bill/{bookId}/{ruleId}/enableRule
PATCH /fortune/tag/{bookId}/{tagId}/canExpense
PATCH /fortune/tag/{bookId}/{tagId}/canIncome
PATCH /fortune/tag/{bookId}/{tagId}/canTransfer
PATCH /fortune/tag/{bookId}/{tagId}/cannotExpense
PATCH /fortune/tag/{bookId}/{tagId}/cannotIncome
PATCH /fortune/tag/{bookId}/{tagId}/cannotTransfer
PATCH /fortune/tag/{bookId}/{tagId}/disable
PATCH /fortune/tag/{bookId}/{tagId}/enable
PATCH /fortune/tag/{bookId}/{tagId}/moveToRecycleBin
PATCH /fortune/tag/{bookId}/{tagId}/putBack
POST /file/upload
POST /file/uploads
POST /fortune/account/add
POST /fortune/bill/add
POST /fortune/bill/refund
POST /fortune/bill/{bookId}/import
POST /fortune/book/base/add
POST /fortune/category/add
POST /fortune/currency/refresh
POST /fortune/deposit/add
POST /fortune/deposit/addExtraInterest
POST /fortune/deposit/confirmInstallment
POST /fortune/deposit/earlyWithdraw
POST /fortune/deposit/modify
POST /fortune/deposit/previewEarlyWithdraw
POST /fortune/deposit/previewSchedule
POST /fortune/deposit/removeExtraInterest
POST /fortune/deposit/removeInstallmentConfirm
POST /fortune/deposit/void
POST /fortune/finance/order/add
POST /fortune/finance/order/v2/create
POST /fortune/finance/order/v2/{bookId}/{orderId}/entries
POST /fortune/finance/order/v2/{bookId}/{orderId}/entries/{billId}/{action}
POST /fortune/finance/order/v2/{bookId}/{orderId}/reconciliation/confirm
POST /fortune/finance/order/v2/{bookId}/{orderId}/{action}
POST /fortune/goods/keeper/add
POST /fortune/group/add
POST /fortune/group/inviteUser
POST /fortune/member/add
POST /fortune/payee/add
POST /fortune/recurring/bill/addRule
POST /fortune/recurring/bill/checkCronExpression
POST /fortune/tag/add
POST /login
POST /logout
POST /register
POST /system/config/addSystemConfig
POST /system/config/avatarStorage/migrate
POST /system/menus
POST /system/notices
POST /system/role
POST /system/role/export
POST /system/role/{roleId}/users/{userIds}/grant/bulk
POST /system/user/profile/avatar
POST /system/users
POST /system/users/excel
POST /{userName}/checkRepeat
PUT /fortune/account/modify
PUT /fortune/bill/modify
PUT /fortune/book/base/modify
PUT /fortune/category/modify
PUT /fortune/finance/order/modify
PUT /fortune/finance/order/v2/modify
PUT /fortune/finance/order/v2/{bookId}/{orderId}/entries/{billId}
PUT /fortune/goods/keeper/modify
PUT /fortune/group/modify
PUT /fortune/member/modify
PUT /fortune/payee/modify
PUT /fortune/recurring/bill/modifyRule
PUT /fortune/tag/modify
PUT /system/config/avatarStorage
PUT /system/config/{configId}
PUT /system/menus/{menuId}
PUT /system/notices/{noticeId}
PUT /system/role
PUT /system/role/{roleId}/dataScope
PUT /system/role/{roleId}/status
PUT /system/user/profile
PUT /system/user/profile/password
PUT /system/users/{userId}
PUT /system/users/{userId}/password
PUT /system/users/{userId}/status
```

## 三、`952d1dd` 既有 `@Size` 守卫与 `M0-S6 / M0-S7` 边界保留核验表

以下全部请求 Command / Query / VO 类的 `@Size` 长度与集合容量守卫已在 `v1.8.2-freeze` 中 100% 完整保留并增补 `M0-S6`、`M0-S7` 新契约字段：

| DTO / Query 类名 | 受保护字段名 | `@Size(max)` 上限 | 来源契约 / 基线 |
| :--- | :--- | ---: | :--- |
| `FortuneRecurringBillRuleAddCommand` | `ruleName` / `cronExpression` / `remark` | `100` / `100` / `1024` | `952d1dd` 审计加固基线 |
| `FortuneBillAddCommand` | `title` / `remark` | `50` / `512` | `952d1dd` 审计加固基线 |
| `FortuneBillAddCommand` | `categoryAmountPair` / `tagIdList` / `memberIdList` / `extras` | `100` / `100` / `100` / `100` | `952d1dd` 审计加固基线 |
| `FortuneBillAddCommand` | `requestId` | `64` | `M0-S7` 普通流水幂等键上限 |
| `FortuneBillExtraAddCommand` | `remark` | `255` | `952d1dd` 审计加固基线 |
| `FortuneBillQuery` | `billTypes` / `categoryIds` / `tagIds` / `memberIds` | `500` / `500` / `500` / `500` | `952d1dd` 审计加固基线 |
| `FortuneBillQuery` | `billIds` | `500` | `M0-S6` 批量主键过滤上限 |
| `FortuneAccountAdjustCommand` | `title` / `remark` | `50` / `512` | `M0-S6` (`title`) + `952d1dd` (`remark`) |
| `FortuneAccountAddCommand` | `accountName` / `icon` / `currencyCode` / `remark` | `50` / `64` / `16` / `512` | `952d1dd` 审计加固基线 |
| `FortuneBookAddCommand` | `bookName` / `remark` | `50` / `512` | `952d1dd` 审计加固基线 |
| `FortuneCategoryAddCommand` | `categoryName` / `icon` / `remark` | `50` / `64` / `512` | `952d1dd` 审计加固基线 |
| `FortuneGroupAddCommand` | `groupName` / `remark` | `50` / `512` | `952d1dd` 审计加固基线 |
| `FortuneMemberAddCommand` | `memberName` / `icon` / `remark` | `50` / `64` / `512` | `952d1dd` 审计加固基线 |
| `FortunePayeeAddCommand` | `icon` / `remark` | `64` / `512` | `952d1dd` 审计加固基线 |
| `FortuneTagAddCommand` | `tagName` / `icon` / `remark` | `50` / `64` / `512` | `952d1dd` 审计加固基线 |
| `FortuneGoodsKeeperAddCommand` | `goodsName` / `remark` | `50` / `512` | `952d1dd` 审计加固基线 |
| `FinanceOrderCreateCommand` | `requestId` / `title` / `counterpartyName` / `remark` | `64` / `50` / `64` / `512` | `952d1dd` 单据 V2 契约 |
| `FinanceOrderEntryCommand` | `requestId` | `64` | `952d1dd` 单据 V2 契约 |
| `BillIncludeQuery` | `accountIds` / `billTypes` / `categoryIds` / `tagIds` / `memberIds` | `500` (x5) | `952d1dd` 统计查询集合守卫 |
| `CategoryIncludeQuery` / `PayeeIncludeQuery` / `TagIncludeQuery` | `accountIds` / `categoryIds` / `tagIds` / `memberIds` | `500` (x4) | `952d1dd` 统计查询集合守卫 |
| `AddMenuCommand` | `menuName` / `path` / `perms` | `50` / `200` / `100` | `952d1dd` 系统管理守卫 |
| `AddRoleCommand` | `roleName` / `roleKey` / `menuIds` / `remark` | `30` / `100` / `1000` / `512` | `952d1dd` 系统管理守卫 |
| `ConfigAddCommand` | `configName` / `configKey` / `configValue` / `configOptions` / `remark` | `128` / `128` / `128` / `256` / `512` | `952d1dd` 系统管理守卫 |
| `NoticeAddCommand` / `AddUserCommand` | `noticeTitle` / `remark` | `50` / `512` | `952d1dd` 系统管理守卫 |
| `UpdateProfileCommand` | `nickName` / `phoneNumber` / `email` | `32` / `18` / `128` | `952d1dd` 用户资料守卫 |
| `UpdateUserPasswordCommand` | `newPassword` / `oldPassword` | `1024` / `1024` | `952d1dd` RSA 密文长度守卫 |

## 四、明文密钥零入库与 TLS / RSA 双轨隔离声明

1. **明文私钥与口令零入库**：全仓 `application*.yml`、`Dockerfile`、`Dockerfile.runtime` 与 `docker-entrypoint.sh` 中**零硬编码** PEM 私钥块（`-----BEGIN *PRIVATE KEY-----`）、**零硬编码** `storePassword` / `keyPassword` 口令、**零硬编码**生产 `TOKEN_SECRET` 常量。
2. **实例专属动态生成与 `0600` 强锁**：
   - 业务口令传输 RSA 密钥对与 JWT 密钥在未通过环境变量显式注入时，由 `LocalSecretBootstrap` 在数据卷生成 `0600` 实例专属密钥文件，启动期仅输出公钥 X.509 DER SHA-256 审计日志 `[RSA-KEY-AUDIT]`。
   - 容器传输层自签 TLS 证书与私钥由 `docker-entrypoint.sh` 在宿主机持久化卷 `${DATA_DIR}/tls`（与上传附件目录 `FILE_BASE_DIR` 严格物理隔离）幂等生成 `prime256v1` X.509 v3 SAN 证书并将私钥锁定为 `0600`；`docker-entrypoint.sh` 与 Java 运行期 `FortuneTlsPinningAuditor` 执行双层 `0600` 权限硬校验（检测到 `0644` 等任何含组/其他用户权限位立即阻断启动），并仅输出叶子证书公钥 DER 64 位 SHA-256 指纹 `[TLS-PIN-AUDIT]` 与 `fortuneboot-pin://pair?fp=<64hex>&port=<port>` 配对信息。
