-- FortuneBoot V1.9.0 统一增量迁移脚本（MySQL 8.0+）
-- 说明：合并收敛 2026 年 12 月全部架构加固、多币种账本折算、迁移隔离区、幂等分页、账单关联归物及固定存款（存单）全生命周期升级。

-- ============================================================
-- 1. 历史列宽修复、账本本位币折算列与归物附件解耦
-- ============================================================
ALTER TABLE fortune_bill
    MODIFY COLUMN to_account_id BIGINT NULL COMMENT '转账到的账户';

ALTER TABLE fortune_group
    MODIFY COLUMN default_book_id BIGINT NOT NULL DEFAULT 0 COMMENT '默认操作账本';

ALTER TABLE fortune_bill
    ADD COLUMN book_converted_amount DECIMAL(20, 4) NULL COMMENT '折算为账本默认币种的金额' AFTER converted_amount;

UPDATE fortune_bill
SET book_converted_amount = COALESCE(converted_amount, amount)
WHERE book_converted_amount IS NULL
  AND (bill_type IS NULL OR bill_type <> 3);

UPDATE fortune_bill
SET book_converted_amount = CASE
    WHEN (SELECT a_from.currency_code FROM fortune_account a_from WHERE a_from.account_id = fortune_bill.account_id)
         = (SELECT bk.default_currency FROM fortune_book bk WHERE bk.book_id = fortune_bill.book_id)
        THEN amount
    WHEN (SELECT a_to.currency_code FROM fortune_account a_to WHERE a_to.account_id = fortune_bill.to_account_id)
         = (SELECT bk.default_currency FROM fortune_book bk WHERE bk.book_id = fortune_bill.book_id)
        THEN converted_amount
    ELSE NULL
END
WHERE book_converted_amount IS NULL
  AND bill_type = 3;

ALTER TABLE fortune_file
    MODIFY COLUMN bill_id BIGINT NULL COMMENT '账单流水ID',
    ADD COLUMN goods_keeper_id BIGINT NULL COMMENT '归物ID' AFTER bill_id,
    ADD INDEX idx_fortune_file_goods_keeper (goods_keeper_id);

ALTER TABLE fortune_goods_keeper
    MODIFY COLUMN remark VARCHAR(512) NULL COMMENT '备注';

-- ============================================================
-- 2. 补齐普通角色（role_id = 2）成员管理(80)与单据管理(90)菜单授权
-- 【工程约束 / 防误报】：不回改已发布历史脚本以免破坏存量实例 Flyway Checksum；INSERT IGNORE + EXISTS 保证幂等
-- ============================================================
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT 2, m.menu_id
FROM sys_menu m
WHERE m.menu_id IN (80, 90)
  AND m.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.role_id = 2 AND r.deleted = 0);

-- ============================================================
-- 3. 升级迁移数据隔离表（缺汇率流水 & 无法解析历史时间文本）
-- ============================================================
CREATE TABLE IF NOT EXISTS fortune_migration_quarantine
(
    quarantine_id BIGINT       NOT NULL AUTO_INCREMENT COMMENT '隔离记录主键',
    source_table  VARCHAR(64)  NOT NULL COMMENT '源表名（如 fortune_bill）',
    record_pk     BIGINT       NOT NULL COMMENT '源表主键ID',
    book_id       BIGINT       NULL COMMENT '归属账本ID（若有）',
    column_name   VARCHAR(64)  NOT NULL COMMENT '字段名（如 book_converted_amount / trade_time）',
    raw_value     VARCHAR(512) NULL COMMENT '隔离前原始值快照',
    reason_code   VARCHAR(64)  NOT NULL COMMENT '隔离原因码（MISSING_FX_RATE / UNPARSEABLE_DATETIME）',
    resolved      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否已修复解除（0未解决 1已解决）',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (quarantine_id),
    UNIQUE KEY uk_fortune_migration_quarantine_target (source_table, record_pk, column_name, reason_code),
    KEY idx_fortune_migration_quarantine_book_open (book_id, resolved, reason_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='升级迁移数据隔离表';

-- ============================================================
-- 4. 账本单调修订水位 bill_revision、双排序键集分页索引与普通流水九列幂等收据表
-- ============================================================
ALTER TABLE fortune_book
    ADD COLUMN bill_revision BIGINT NOT NULL DEFAULT 0 COMMENT '账本流水单调修订水位号';

UPDATE fortune_bill
SET trade_time = COALESCE(create_time, update_time)
WHERE trade_time IS NULL
  AND (create_time IS NOT NULL OR update_time IS NOT NULL);

ALTER TABLE fortune_bill
    ADD INDEX idx_fortune_bill_book_time_id (book_id, trade_time, bill_id),
    ADD INDEX idx_fortune_bill_book_amount_id (book_id, book_converted_amount, bill_id);

CREATE TABLE IF NOT EXISTS fortune_bill_request
(
    id             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '幂等收据主键',
    book_id        BIGINT      NOT NULL COMMENT '账本ID',
    user_id        BIGINT      NOT NULL COMMENT '操作用户ID',
    request_id     VARCHAR(64) NOT NULL COMMENT '客户端请求幂等ID',
    action_type    VARCHAR(16) NOT NULL COMMENT '动作类型（ADD / MODIFY）',
    payload_sha256 CHAR(64)    NOT NULL COMMENT 'data JSON 与有序附件复合 SHA-256 摘要',
    bill_id        BIGINT      NOT NULL COMMENT '关联账单流水ID',
    created_at     DATETIME    NOT NULL COMMENT '创建时间',
    expires_at     DATETIME    NOT NULL COMMENT '过期时间（+90 天）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_fortune_bill_request_key (book_id, user_id, request_id),
    KEY idx_fortune_bill_request_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='普通流水请求幂等收据表';

-- ============================================================
-- 5. 账单关联归物外键与无状态实时聚合覆盖索引
-- ============================================================
ALTER TABLE fortune_bill
    ADD COLUMN goods_keeper_id BIGINT NULL COMMENT '关联归物ID（仅普通收支流水可关联）' AFTER order_ledger_version;

CREATE INDEX idx_fortune_bill_book_keeper
    ON fortune_bill (book_id, goods_keeper_id, deleted, recycle_bin, confirm);

-- ============================================================
-- 6. 固定存款（存单）全生命周期总账-子账本表结构与派生流水角色列
-- ============================================================
CREATE TABLE IF NOT EXISTS fortune_deposit
(
    deposit_id               BIGINT AUTO_INCREMENT COMMENT '主键'
        PRIMARY KEY,
    book_id                  BIGINT                          NOT NULL COMMENT '账本ID',
    group_id                 BIGINT                          NOT NULL COMMENT '分组ID',
    deposit_name             VARCHAR(50)                     NULL COMMENT '存单名称',
    request_id               VARCHAR(64)                     NULL COMMENT '请求幂等ID',
    request_hash             VARCHAR(64)                     NULL COMMENT '请求载荷规范化SHA-256摘要',
    account_id               BIGINT                          NULL COMMENT '按(groupId, currencyCode)共享的固定存款托管总账账户ID',
    bank_account_id          BIGINT                          NULL COMMENT '关联活期储蓄卡账户ID',
    payee_id                 BIGINT                          NULL COMMENT '发卡机构/银行（复用交易对象ID）',
    interest_category_id     BIGINT                          NULL COMMENT '绑定利息收入分类ID（默认自动关联理财收益）',
    funding_mode             TINYINT        DEFAULT 1        NOT NULL COMMENT '入账方式：1=从储蓄卡划转新购 2=历史存量存单初始化补录',
    day_count_type           TINYINT        DEFAULT 1        NOT NULL COMMENT '计息基准：1=对年对月(30/360) 2=Actual/365 3=Actual/360',
    principal                DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本金',
    annual_rate              DECIMAL(8, 4)  DEFAULT 0.0000   NOT NULL COMMENT '年利率（百分数，支持4位小数）',
    start_date               DATE                            NULL COMMENT '起存日',
    maturity_date            DATE                            NULL COMMENT '到期日',
    term_months              INT                             NULL COMMENT '期限（月）',
    interest_type            TINYINT                         NULL COMMENT '付息方式：1=到期一次还本付息 2=按期付息到期还本',
    pay_frequency            TINYINT                         NULL COMMENT '付息频率：1=按月 2=按季 3=按半年 4=按年',
    pay_day                  TINYINT                         NULL COMMENT '付息日（1~31）',
    status                   TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=存续中 2=已到期结清 3=已提前支取',
    installment_count        INT            DEFAULT 0        NOT NULL COMMENT '总期数',
    total_interest           DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '计划全期总利息',
    currency_code            VARCHAR(16)                     NULL COMMENT '币种编码（跟随关联储蓄卡币种）',
    principal_in_bill_id     BIGINT                          NULL COMMENT '建单本金入账派生流水ID（PRINCIPAL_TRANSFER_IN 或 PRINCIPAL_INIT）',
    early_withdraw_date      DATE                            NULL COMMENT '提前支取日',
    early_withdraw_rate      DECIMAL(8, 4)                   NULL COMMENT '提前支取活期年利率（百分数）',
    early_interest           DECIMAL(20, 4)                  NULL COMMENT '提前支取按活期重算应得利息',
    recovered_interest       DECIMAL(20, 4)                  NULL COMMENT '提前支取扣回已发利息金额',
    early_principal_bill_id  BIGINT                          NULL COMMENT '提前支取本金回卡流水ID',
    early_interest_bill_id   BIGINT                          NULL COMMENT '提前支取利息结算/冲回流水ID',
    remark                   VARCHAR(200)                    NULL COMMENT '备注',
    creator_id               BIGINT                          NULL COMMENT '创建者ID',
    updater_id               BIGINT                          NULL COMMENT '更新者ID',
    update_time              DATETIME                        NULL COMMENT '更新时间',
    create_time              DATETIME                        NULL COMMENT '创建时间',
    deleted                  TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX idx_deposit_book_status (book_id, status),
    INDEX idx_deposit_group_status (group_id, status),
    UNIQUE KEY uk_deposit_request (book_id, request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='固定存款（存单）主表';

CREATE TABLE IF NOT EXISTS fortune_deposit_installment
(
    installment_id     BIGINT AUTO_INCREMENT COMMENT '主键'
        PRIMARY KEY,
    deposit_id         BIGINT                          NOT NULL COMMENT '存单ID',
    book_id            BIGINT                          NOT NULL COMMENT '账本ID',
    seq                INT                             NOT NULL COMMENT '期次序号（1..N）',
    period_start       DATE                            NULL COMMENT '计息区间起日',
    due_date           DATE                            NULL COMMENT '本期应付息/到期日',
    days               INT                             NULL COMMENT '本期自然天数',
    interest_amount    DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本期计划利息',
    principal_amount   DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本期应还本金（仅最后一期>0）',
    status             TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=待确认 2=已确认 3=已作废 4=既往已结(存量补录历史期次)',
    confirm_date       DATETIME                        NULL COMMENT '确认到账时间（秒级）',
    interest_bill_id   BIGINT                          NULL COMMENT '派生利息收入流水ID',
    principal_bill_id  BIGINT                          NULL COMMENT '派生到期还本转账流水ID',
    creator_id         BIGINT                          NULL COMMENT '创建者ID',
    updater_id         BIGINT                          NULL COMMENT '更新者ID',
    update_time        DATETIME                        NULL COMMENT '更新时间',
    create_time        DATETIME                        NULL COMMENT '创建时间',
    deleted            TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX idx_deposit_installment_deposit_seq (deposit_id, seq),
    INDEX idx_deposit_installment_book_status_due (book_id, status, due_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单分期付息计划表';

CREATE TABLE IF NOT EXISTS fortune_deposit_extra
(
    extra_id       BIGINT AUTO_INCREMENT COMMENT '主键'
        PRIMARY KEY,
    deposit_id     BIGINT                          NOT NULL COMMENT '存单ID',
    book_id        BIGINT                          NOT NULL COMMENT '账本ID',
    amount         DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '额外利息金额',
    received_date  DATETIME                        NULL COMMENT '到账时间（秒级）',
    account_id     BIGINT                          NULL COMMENT '到账活期账户ID',
    bill_id        BIGINT                          NULL COMMENT '派生额外利息流水ID',
    remark         VARCHAR(200)                    NULL COMMENT '备注',
    creator_id     BIGINT                          NULL COMMENT '创建者ID',
    updater_id     BIGINT                          NULL COMMENT '更新者ID',
    update_time    DATETIME                        NULL COMMENT '更新时间',
    create_time    DATETIME                        NULL COMMENT '创建时间',
    deleted        TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX idx_deposit_extra_deposit (deposit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单额外利息/加息贴息表';

ALTER TABLE fortune_bill
    ADD COLUMN deposit_id BIGINT NULL COMMENT '关联存单ID' AFTER goods_keeper_id,
    ADD COLUMN deposit_bill_role VARCHAR(32) NULL COMMENT '存单派生流水角色（DepositBillRoleEnum）' AFTER deposit_id;

CREATE INDEX idx_fortune_bill_deposit ON fortune_bill (deposit_id);
CREATE INDEX idx_fortune_bill_book_deposit ON fortune_bill (book_id, deposit_id, deleted);

-- ============================================================
-- 7. 存单管理（menu_id = 98）前端路由菜单注入与默认角色授权
-- ============================================================
INSERT IGNORE INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                             permission, meta_info, status, remark, creator_id, create_time, updater_id,
                             update_time, deleted)
VALUES (98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
        '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}',
        1, '', 1, '2026-12-28 00:00:00', 1, '2026-12-28 00:00:00', 0);

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, 98
FROM sys_role r
WHERE r.role_id IN (1, 2)
  AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_menu m WHERE m.menu_id = 98 AND m.deleted = 0);

-- ============================================================
-- 8. 用户头像双模动态存储独立二进制表与默认系统参数（DATABASE / attachment/avatar）
-- ============================================================
CREATE TABLE IF NOT EXISTS sys_user_avatar (
    file_name    VARCHAR(255) NOT NULL PRIMARY KEY COMMENT '头像唯一文件名',
    user_id      BIGINT       NULL COMMENT '上传用户ID',
    content_type VARCHAR(64)  NOT NULL COMMENT '安全光栅图片MIME类型',
    file_size    BIGINT       NOT NULL COMMENT '文件字节大小',
    sha256       VARCHAR(64)  NOT NULL COMMENT '内容SHA-256摘要(ETag)',
    file_data    LONGBLOB     NOT NULL COMMENT '头像二进制数据',
    create_time  DATETIME     NULL COMMENT '创建时间',
    INDEX idx_sys_user_avatar_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户头像独立二进制存储表';

INSERT IGNORE INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                               creator_id, updater_id, update_time, create_time, remark, deleted)
VALUES ('头像存储-存储介质模式', 'sys.avatar.storageMode', '["DATABASE","LOCAL_DISK"]', 'DATABASE', 1,
        1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '头像存储介质(DATABASE数据库BLOB,LOCAL_DISK容器安全目录)', 0);

INSERT IGNORE INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                               creator_id, updater_id, update_time, create_time, remark, deleted)
VALUES ('头像存储-磁盘相对子目录', 'sys.avatar.diskSubDir', '', 'attachment/avatar', 1,
        1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '基于FILE_BASE_DIR的头像相对子目录(默认attachment/avatar)', 0);
