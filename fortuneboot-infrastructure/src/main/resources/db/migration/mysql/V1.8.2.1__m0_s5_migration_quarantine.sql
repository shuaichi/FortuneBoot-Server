-- FortuneBoot V1.8.2.1 增量迁移（MySQL）：M0-S5 升级迁移隔离区（缺汇率流水 & 无法解析历史时间文本）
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='M0-S5 升级迁移数据隔离表';
