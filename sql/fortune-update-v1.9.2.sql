-- FortuneBoot v1.9.2 手动升级脚本（MySQL）：存单确认/到账时间精确到秒
-- Flyway 已自动执行则无需手动跑本脚本。
ALTER TABLE fortune_deposit_installment
    MODIFY COLUMN confirm_date datetime NULL COMMENT '确认时间（到秒）';

ALTER TABLE fortune_deposit_extra
    MODIFY COLUMN received_date datetime NULL COMMENT '到账时间（到秒）';
