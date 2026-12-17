-- 为 fortune_bill 新增折算为账本默认币种的金额列，避免跨币种转账 converted_amount 污染统计
ALTER TABLE fortune_bill ADD COLUMN book_converted_amount REAL;
