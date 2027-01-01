ALTER TABLE fortune_bill
    ADD COLUMN refund_of_bill_id BIGINT DEFAULT NULL COMMENT '关联原支出单ID' AFTER deposit_bill_role,
    ADD COLUMN refunded_amount DECIMAL(18, 4) NOT NULL DEFAULT 0.0000 COMMENT '累计有效已退原币金额' AFTER refund_of_bill_id;

CREATE INDEX idx_fortune_bill_refund_of ON fortune_bill (book_id, refund_of_bill_id, recycle_bin, deleted);
