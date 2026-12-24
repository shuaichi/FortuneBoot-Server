-- FortuneBoot V1.8.2.2 增量迁移（MySQL）：M0-S4 账本单调修订水位、历史空 trade_time 回填、双排序键集索引 + M0-S7 普通流水九列幂等收据表

-- 1. 账本表新增非空 64 位长整型单调修订水位列 bill_revision
ALTER TABLE fortune_book
    ADD COLUMN bill_revision BIGINT NOT NULL DEFAULT 0 COMMENT '账本流水单调修订水位号';

-- 2. 历史存量 fortune_bill.trade_time IS NULL 安全回填（create_time / update_time 双空记录绝不伪造时间，交由启动期对账服务登记 MISSING_TRADE_TIME 隔离）
UPDATE fortune_bill
SET trade_time = COALESCE(create_time, update_time)
WHERE trade_time IS NULL
  AND (create_time IS NOT NULL OR update_time IS NOT NULL);

-- 3. 主流水双排序同向键集分页复合索引
ALTER TABLE fortune_bill
    ADD INDEX idx_fortune_bill_book_time_id (book_id, trade_time, bill_id),
    ADD INDEX idx_fortune_bill_book_amount_id (book_id, book_converted_amount, bill_id);

-- 4. 普通流水九列幂等收据表（独立于单据幂等表 fortune_finance_order_request）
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
