-- FortuneBoot V1.8.3 增量迁移（MySQL）：账单关联归物外键与复合覆盖索引（无状态实时索引聚合模型，不在 fortune_goods_keeper 冗余 accumulated_cost）

ALTER TABLE fortune_bill
    ADD COLUMN goods_keeper_id BIGINT NULL COMMENT '关联归物ID（仅普通收支流水可关联）' AFTER order_ledger_version;

CREATE INDEX idx_fortune_bill_book_keeper
    ON fortune_bill (book_id, goods_keeper_id, deleted, recycle_bin, confirm);
