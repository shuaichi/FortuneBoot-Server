-- FortuneBoot V1.8.1 增量迁移（SQLite）
-- 1. 为 fortune_bill 新增折算为账本默认币种的金额列，避免跨币种转账 converted_amount 污染统计
ALTER TABLE fortune_bill ADD COLUMN book_converted_amount REAL;

-- 2. 回填历史存量流水的 book_converted_amount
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

-- 3. 重建 fortune_file 表以解除 bill_id 的 NOT NULL 限制并新增 goods_keeper_id 列（保留全部历史附件与自增序列）
CREATE TABLE fortune_file_v181_new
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

INSERT INTO fortune_file_v181_new (file_id, bill_id, content_type, file_data, size, original_name, creator_id, updater_id, update_time, create_time, deleted)
SELECT file_id, bill_id, content_type, file_data, size, original_name, creator_id, updater_id, update_time, create_time, deleted
FROM fortune_file;

DROP TABLE fortune_file;
ALTER TABLE fortune_file_v181_new RENAME TO fortune_file;

CREATE INDEX idx_fortune_file_bill ON fortune_file (bill_id);
CREATE INDEX idx_fortune_file_goods_keeper ON fortune_file (goods_keeper_id);
CREATE INDEX idx_fortune_file_deleted ON fortune_file (deleted);
