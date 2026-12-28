-- FortuneBoot 手动增量升级脚本（v1.8.3 -> v1.9.1：固定存款存单管理与菜单授权，适用于 MySQL 8.0+）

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
    pay_frequency            TINYINT                         NULL COMMENT '付息频率：1=按月 2=按季 3=按年',
    pay_day                  TINYINT                         NULL COMMENT '付息日（1~31）',
    status                   TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=存续中 2=已到期结清 3=已提前支取',
    installment_count        INT            DEFAULT 0        NOT NULL COMMENT '总期数',
    total_interest           DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '计划全期总利息',
    currency_code            VARCHAR(16)                     NULL COMMENT '币种编码',
    principal_in_bill_id     BIGINT                          NULL COMMENT '建单本金入账派生流水ID',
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
) COMMENT ='固定存款（存单）主表';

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
    status             TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=待确认 2=已确认 3=已作废 4=既往已结',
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
) COMMENT ='存单分期付息计划表';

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
) COMMENT ='存单额外利息/加息贴息表';

ALTER TABLE fortune_bill
    ADD COLUMN deposit_id BIGINT NULL COMMENT '关联存单ID' AFTER goods_keeper_id,
    ADD COLUMN deposit_bill_role VARCHAR(32) NULL COMMENT '存单派生流水角色（DepositBillRoleEnum）' AFTER deposit_id;

CREATE INDEX idx_fortune_bill_deposit ON fortune_bill (deposit_id);
CREATE INDEX idx_fortune_bill_book_deposit ON fortune_bill (book_id, deposit_id, deleted);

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
