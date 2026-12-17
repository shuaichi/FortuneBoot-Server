-- 修复 fortune_group.default_book_id 为 TINYINT(1) 导致账本 ID > 127 时设置默认账本报错或被截断的问题
ALTER TABLE fortune_group MODIFY COLUMN default_book_id BIGINT NOT NULL DEFAULT 0 COMMENT '默认操作账本';
