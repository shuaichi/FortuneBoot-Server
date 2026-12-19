-- FortuneBoot V1.9.2 存单确认/到账时间精确到秒（MySQL）
-- 把 date 列改为 datetime 以支持秒；MySQL 会自动把 YYYY-MM-DD 补成 YYYY-MM-DD 00:00:00。
ALTER TABLE fortune_deposit_installment
    MODIFY COLUMN confirm_date datetime NULL COMMENT '确认时间（到秒）';

ALTER TABLE fortune_deposit_extra
    MODIFY COLUMN received_date datetime NULL COMMENT '到账时间（到秒）';
