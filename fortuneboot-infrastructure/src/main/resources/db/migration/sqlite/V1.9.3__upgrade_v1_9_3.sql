ALTER TABLE fortune_bill ADD COLUMN refund_of_bill_id BIGINT DEFAULT NULL;
ALTER TABLE fortune_bill ADD COLUMN refunded_amount DECIMAL(18, 4) NOT NULL DEFAULT 0.0000;

CREATE INDEX IF NOT EXISTS idx_fortune_bill_refund_of ON fortune_bill (book_id, refund_of_bill_id, recycle_bin, deleted);
