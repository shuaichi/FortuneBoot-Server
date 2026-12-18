-- FortuneBoot V1.8.1 增量迁移（基于已发版 V1.8.0 收敛合并）
-- 1. 修复 fortune_bill.to_account_id 与 fortune_group.default_book_id 列宽度为 BIGINT，防止主键 > 127 截断报错
ALTER TABLE fortune_bill
    MODIFY COLUMN to_account_id BIGINT NULL COMMENT '转账到的账户';

ALTER TABLE fortune_group
    MODIFY COLUMN default_book_id BIGINT NOT NULL DEFAULT 0 COMMENT '默认操作账本';

-- 2. 新增折算为账本默认币种的金额列，避免跨币种转账 converted_amount（目标账户币种）污染账本统计
ALTER TABLE fortune_bill
    ADD COLUMN book_converted_amount DECIMAL(20, 4) NULL COMMENT '折算为账本默认币种的金额' AFTER converted_amount;

-- 3. 回填历史存量流水的 book_converted_amount：
-- 3.1 非转账流水：历史 converted_amount 本身即按账本默认币种折算
UPDATE fortune_bill
SET book_converted_amount = COALESCE(converted_amount, amount)
WHERE book_converted_amount IS NULL
  AND (bill_type IS NULL OR bill_type <> 3);

-- 3.2 转账流水：若转出账户币种 = 账本默认币种则取 amount；若转入账户币种 = 账本默认币种则取 converted_amount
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

-- 4. 支持归物（fortune_goods_keeper）附件持久化落库：解除 fortune_file.bill_id 非空强绑定，新增 goods_keeper_id 与索引
ALTER TABLE fortune_file
    MODIFY COLUMN bill_id BIGINT NULL COMMENT '账单流水ID',
    ADD COLUMN goods_keeper_id BIGINT NULL COMMENT '归物ID' AFTER bill_id,
    ADD INDEX idx_fortune_file_goods_keeper (goods_keeper_id);

-- 5. 对齐归物备注列宽与接口 @Size(max = 512) 校验契约
ALTER TABLE fortune_goods_keeper
    MODIFY COLUMN remark VARCHAR(512) NULL COMMENT '备注';
