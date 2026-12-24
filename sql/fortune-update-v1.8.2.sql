-- FortuneBoot v1.8.2 更新脚本：补齐普通角色（role_id = 2）“单据管理(90)”与“成员管理(80)”菜单路由授权
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT 2, m.menu_id
FROM sys_menu m
WHERE m.menu_id IN (80, 90)
  AND m.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.role_id = 2 AND r.deleted = 0);

-- M0-S5（V1.8.2.1）：升级迁移数据隔离表（缺汇率流水 & 无法解析历史时间文本）
CREATE TABLE IF NOT EXISTS fortune_migration_quarantine
(
    quarantine_id BIGINT       NOT NULL AUTO_INCREMENT COMMENT '隔离记录主键',
    source_table  VARCHAR(64)  NOT NULL COMMENT '源表名（如 fortune_bill）',
    record_pk     BIGINT       NOT NULL COMMENT '源表主键ID',
    book_id       BIGINT       NULL COMMENT '归属账本ID（若有）',
    column_name   VARCHAR(64)  NOT NULL COMMENT '字段名（如 book_converted_amount / trade_time）',
    raw_value     VARCHAR(512) NULL COMMENT '隔离前原始值快照',
    reason_code   VARCHAR(64)  NOT NULL COMMENT '隔离原因码（MISSING_FX_RATE / UNPARSEABLE_DATETIME / MISSING_TRADE_TIME）',
    resolved      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否已修复解除（0未解决 1已解决）',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (quarantine_id),
    UNIQUE KEY uk_fortune_migration_quarantine_target (source_table, record_pk, column_name, reason_code),
    KEY idx_fortune_migration_quarantine_book_open (book_id, resolved, reason_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='M0-S5 升级迁移数据隔离表';

-- M0-S4 & M0-S7（V1.8.2.2）：账本单调修订水位 bill_revision、历史空 trade_time 回填、双排序键集索引与普通流水九列幂等收据表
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='M0-S7 普通流水请求幂等收据表';
