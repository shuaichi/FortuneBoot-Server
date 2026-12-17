-- 修复 fortune_bill.to_account_id 为 TINYINT 导致账户 ID > 127 时转账报错或被截断的问题
ALTER TABLE fortune_bill MODIFY COLUMN to_account_id BIGINT NULL COMMENT '转账到的账户';
