-- FortuneBoot V1.9.0 统一增量迁移脚本（SQLite）
-- 说明：合并收敛 2026 年 12 月全部架构加固、多币种账本折算、迁移隔离区、幂等分页、账单关联归物及固定存款（存单）全生命周期升级。

-- ============================================================
-- 1. 账本本位币折算列与归物附件表重建解耦（保留全部历史附件与自增序列）
-- ============================================================
ALTER TABLE fortune_bill ADD COLUMN book_converted_amount REAL;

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

CREATE TABLE fortune_file_v190_new
(
    file_id         INTEGER PRIMARY KEY AUTOINCREMENT,
    bill_id         INTEGER,
    goods_keeper_id INTEGER,
    content_type    TEXT,
    file_data       BLOB,
    size            INTEGER,
    original_name   TEXT,
    creator_id      INTEGER,
    updater_id      INTEGER,
    update_time     TEXT,
    create_time     TEXT,
    deleted         INTEGER DEFAULT 0 NOT NULL
);

INSERT INTO fortune_file_v190_new (file_id, bill_id, content_type, file_data, size, original_name, creator_id, updater_id, update_time, create_time, deleted)
SELECT file_id, bill_id, content_type, file_data, size, original_name, creator_id, updater_id, update_time, create_time, deleted
FROM fortune_file;

DROP TABLE fortune_file;
ALTER TABLE fortune_file_v190_new RENAME TO fortune_file;

CREATE INDEX idx_fortune_file_bill ON fortune_file (bill_id);
CREATE INDEX idx_fortune_file_goods_keeper ON fortune_file (goods_keeper_id);
CREATE INDEX idx_fortune_file_deleted ON fortune_file (deleted);

-- ============================================================
-- 2. 补齐普通角色（role_id = 2）成员管理(80)与单据管理(90)菜单授权
-- ============================================================
INSERT OR IGNORE INTO sys_role_menu (role_id, menu_id)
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
    quarantine_id INTEGER PRIMARY KEY AUTOINCREMENT,
    source_table  TEXT    NOT NULL,
    record_pk     INTEGER NOT NULL,
    book_id       INTEGER NULL,
    column_name   TEXT    NOT NULL,
    raw_value     TEXT    NULL,
    reason_code   TEXT    NOT NULL,
    resolved      INTEGER NOT NULL DEFAULT 0,
    create_time   TEXT    NOT NULL DEFAULT (datetime('now', 'localtime')),
    update_time   TEXT    NOT NULL DEFAULT (datetime('now', 'localtime'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_fortune_migration_quarantine_target
    ON fortune_migration_quarantine (source_table, record_pk, column_name, reason_code);

CREATE INDEX IF NOT EXISTS idx_fortune_migration_quarantine_book_open
    ON fortune_migration_quarantine (book_id, resolved, reason_code);

-- ============================================================
-- 4. 账本单调修订水位 bill_revision、双排序键集分页索引与普通流水九列幂等收据表
-- ============================================================
ALTER TABLE fortune_book ADD COLUMN bill_revision INTEGER NOT NULL DEFAULT 0;

UPDATE fortune_bill
SET trade_time = COALESCE(create_time, update_time)
WHERE trade_time IS NULL
  AND (create_time IS NOT NULL OR update_time IS NOT NULL);

CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_time_id
    ON fortune_bill (book_id, trade_time, bill_id);

CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_amount_id
    ON fortune_bill (book_id, book_converted_amount, bill_id);

CREATE TABLE IF NOT EXISTS fortune_bill_request
(
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    book_id        INTEGER NOT NULL,
    user_id        INTEGER NOT NULL,
    request_id     TEXT    NOT NULL,
    action_type    TEXT    NOT NULL,
    payload_sha256 TEXT    NOT NULL,
    bill_id        INTEGER NOT NULL,
    created_at     TEXT    NOT NULL,
    expires_at     TEXT    NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_fortune_bill_request_key
    ON fortune_bill_request (book_id, user_id, request_id);

CREATE INDEX IF NOT EXISTS idx_fortune_bill_request_expires
    ON fortune_bill_request (expires_at);

-- ============================================================
-- 5. 账单关联归物外键与无状态实时聚合覆盖索引
-- ============================================================
ALTER TABLE fortune_bill ADD COLUMN goods_keeper_id INTEGER;

CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_keeper
    ON fortune_bill (book_id, goods_keeper_id, deleted, recycle_bin, confirm);

-- ============================================================
-- 6. 固定存款（存单）全生命周期总账-子账本表结构与派生流水角色列
-- ============================================================
CREATE TABLE IF NOT EXISTS fortune_deposit
(
    deposit_id               INTEGER PRIMARY KEY AUTOINCREMENT,
    book_id                  INTEGER         NOT NULL,
    group_id                 INTEGER         NOT NULL,
    deposit_name             TEXT            NULL,
    request_id               TEXT            NULL,
    request_hash             TEXT            NULL,
    account_id               INTEGER         NULL,
    bank_account_id          INTEGER         NULL,
    payee_id                 INTEGER         NULL,
    interest_category_id     INTEGER         NULL,
    funding_mode             INTEGER         NOT NULL DEFAULT 1,
    day_count_type           INTEGER         NOT NULL DEFAULT 1,
    principal                REAL            NOT NULL DEFAULT 0.0000,
    annual_rate              REAL            NOT NULL DEFAULT 0.0000,
    start_date               TEXT            NULL,
    maturity_date            TEXT            NULL,
    term_months              INTEGER         NULL,
    interest_type            INTEGER         NULL,
    pay_frequency            INTEGER         NULL,
    pay_day                  INTEGER         NULL,
    status                   INTEGER         NOT NULL DEFAULT 1,
    installment_count        INTEGER         NOT NULL DEFAULT 0,
    total_interest           REAL            NOT NULL DEFAULT 0.0000,
    currency_code            TEXT            NULL,
    principal_in_bill_id     INTEGER         NULL,
    early_withdraw_date      TEXT            NULL,
    early_withdraw_rate      REAL            NULL,
    early_interest           REAL            NULL,
    recovered_interest       REAL            NULL,
    early_principal_bill_id  INTEGER         NULL,
    early_interest_bill_id   INTEGER         NULL,
    remark                   TEXT            NULL,
    creator_id               INTEGER         NULL,
    updater_id               INTEGER         NULL,
    update_time              TEXT            NULL,
    create_time              TEXT            NULL,
    deleted                  INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_book_status ON fortune_deposit (book_id, status);
CREATE INDEX IF NOT EXISTS idx_deposit_group_status ON fortune_deposit (group_id, status);
CREATE UNIQUE INDEX IF NOT EXISTS uk_deposit_request ON fortune_deposit (book_id, request_id);

CREATE TABLE IF NOT EXISTS fortune_deposit_installment
(
    installment_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id         INTEGER         NOT NULL,
    book_id            INTEGER         NOT NULL,
    seq                INTEGER         NOT NULL,
    period_start       TEXT            NULL,
    due_date           TEXT            NULL,
    days               INTEGER         NULL,
    interest_amount    REAL            NOT NULL DEFAULT 0.0000,
    principal_amount   REAL            NOT NULL DEFAULT 0.0000,
    status             INTEGER         NOT NULL DEFAULT 1,
    confirm_date       TEXT            NULL,
    interest_bill_id   INTEGER         NULL,
    principal_bill_id  INTEGER         NULL,
    creator_id         INTEGER         NULL,
    updater_id         INTEGER         NULL,
    update_time        TEXT            NULL,
    create_time        TEXT            NULL,
    deleted            INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_installment_deposit_seq ON fortune_deposit_installment (deposit_id, seq);
CREATE INDEX IF NOT EXISTS idx_deposit_installment_book_status_due ON fortune_deposit_installment (book_id, status, due_date);

CREATE TABLE IF NOT EXISTS fortune_deposit_extra
(
    extra_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id     INTEGER         NOT NULL,
    book_id        INTEGER         NOT NULL,
    amount         REAL            NOT NULL DEFAULT 0.0000,
    received_date  TEXT            NULL,
    account_id     INTEGER         NULL,
    bill_id        INTEGER         NULL,
    remark         TEXT            NULL,
    creator_id     INTEGER         NULL,
    updater_id     INTEGER         NULL,
    update_time    TEXT            NULL,
    create_time    TEXT            NULL,
    deleted        INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_extra_deposit ON fortune_deposit_extra (deposit_id);

ALTER TABLE fortune_bill ADD COLUMN deposit_id INTEGER NULL;
ALTER TABLE fortune_bill ADD COLUMN deposit_bill_role TEXT NULL;

CREATE INDEX IF NOT EXISTS idx_fortune_bill_deposit ON fortune_bill (deposit_id);
CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_deposit ON fortune_bill (book_id, deposit_id, deleted);

-- ============================================================
-- 7. 存单管理（menu_id = 98）前端路由菜单注入与默认角色授权
-- ============================================================
INSERT OR IGNORE INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                                permission, meta_info, status, remark, creator_id, create_time, updater_id,
                                update_time, deleted)
VALUES (98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
        '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}',
        1, '', 1, '2026-12-28 00:00:00', 1, '2026-12-28 00:00:00', 0);

INSERT OR IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, 98
FROM sys_role r
WHERE r.role_id IN (1, 2)
  AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_menu m WHERE m.menu_id = 98 AND m.deleted = 0);

-- ============================================================
-- 8. 用户头像双模动态存储独立二进制表与默认系统参数（DATABASE / attachment/avatar）
-- ============================================================
CREATE TABLE IF NOT EXISTS sys_user_avatar (
    file_name    TEXT    NOT NULL PRIMARY KEY,
    user_id      INTEGER NULL,
    content_type TEXT    NOT NULL,
    file_size    INTEGER NOT NULL,
    sha256       TEXT    NOT NULL,
    file_data    BLOB    NOT NULL,
    create_time  TEXT    NULL
);

CREATE INDEX IF NOT EXISTS idx_sys_user_avatar_user ON sys_user_avatar (user_id);

INSERT INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                        creator_id, updater_id, update_time, create_time, remark, deleted)
SELECT '头像存储-存储介质模式', 'sys.avatar.storageMode', '["DATABASE","LOCAL_DISK"]', 'DATABASE', 1,
       1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '头像存储介质(DATABASE数据库BLOB,LOCAL_DISK容器安全目录)', 0
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'sys.avatar.storageMode');

INSERT INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                        creator_id, updater_id, update_time, create_time, remark, deleted)
SELECT '头像存储-磁盘相对子目录', 'sys.avatar.diskSubDir', '', 'attachment/avatar', 1,
       1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '基于FILE_BASE_DIR的头像相对子目录(默认attachment/avatar)', 0
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'sys.avatar.diskSubDir');
