-- FortuneBoot V1.9.2 存单确认/到账时间精确到秒（SQLite）
-- confirm_date / received_date 在 SQLite 是 TEXT，老数据只有 YYYY-MM-DD，补成 YYYY-MM-DD 00:00:00。
-- 空值不动（长度非10）。
UPDATE fortune_deposit_installment
SET confirm_date = confirm_date || ' 00:00:00'
WHERE confirm_date IS NOT NULL AND length(confirm_date) = 10;

UPDATE fortune_deposit_extra
SET received_date = received_date || ' 00:00:00'
WHERE received_date IS NOT NULL AND length(received_date) = 10;
