-- FortuneBoot V1.8.2.2 增量迁移（SQLite）：M0-S4 账本单调修订水位、历史空 trade_time 回填、双排序键集索引 + M0-S7 普通流水九列幂等收据表

-- 1. 账本表新增非空 64 位长整型单调修订水位列 bill_revision
ALTER TABLE fortune_book ADD COLUMN bill_revision INTEGER NOT NULL DEFAULT 0;

-- 2. 历史存量 fortune_bill.trade_time IS NULL 安全回填（create_time / update_time 双空记录绝不伪造时间，交由启动期对账服务登记 MISSING_TRADE_TIME 隔离）
UPDATE fortune_bill
SET trade_time = COALESCE(create_time, update_time)
WHERE trade_time IS NULL
  AND (create_time IS NOT NULL OR update_time IS NOT NULL);

-- 3. 主流水双排序同向键集分页复合索引
CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_time_id
    ON fortune_bill (book_id, trade_time, bill_id);

CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_amount_id
    ON fortune_bill (book_id, book_converted_amount, bill_id);

-- 4. 普通流水九列幂等收据表（独立于单据幂等表 fortune_finance_order_request）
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
