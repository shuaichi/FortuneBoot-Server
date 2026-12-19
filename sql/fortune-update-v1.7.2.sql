-- FortuneBoot v1.7.2 更新脚本：账户自定义图标字段
ALTER TABLE `fortune_account`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '账户图标（Iconify 图标名，如 ep:wallet）' AFTER `account_name`;
