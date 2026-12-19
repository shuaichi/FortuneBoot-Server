-- FortuneBoot v1.7.3 更新脚本：分类、标签、成员、交易对象自定义图标字段
ALTER TABLE `fortune_category`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '分类图标（Iconify 图标名，如 ep:menu）' AFTER `category_name`;

ALTER TABLE `fortune_tag`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '标签图标（Iconify 图标名，如 ep:collection-tag）' AFTER `tag_name`;

ALTER TABLE `fortune_member`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '成员图标（Iconify 图标名，如 ep:user）' AFTER `member_name`;

ALTER TABLE `fortune_payee`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '交易对象图标（Iconify 图标名，如 ep:shop）' AFTER `payee_name`;
