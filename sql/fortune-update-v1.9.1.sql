CREATE TABLE IF NOT EXISTS sys_user_avatar (
    file_name    VARCHAR(255) NOT NULL PRIMARY KEY COMMENT '头像唯一文件名',
    user_id      BIGINT       NULL COMMENT '上传用户ID',
    content_type VARCHAR(64)  NOT NULL COMMENT '安全光栅图片MIME类型',
    file_size    BIGINT       NOT NULL COMMENT '文件字节大小',
    sha256       VARCHAR(64)  NOT NULL COMMENT '内容SHA-256摘要(ETag)',
    file_data    LONGBLOB     NOT NULL COMMENT '头像二进制数据',
    create_time  DATETIME     NULL COMMENT '创建时间',
    INDEX idx_sys_user_avatar_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户头像独立二进制存储表';

INSERT IGNORE INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                               creator_id, updater_id, update_time, create_time, remark, deleted)
VALUES ('头像存储-存储介质模式', 'sys.avatar.storageMode', '["DATABASE","LOCAL_DISK"]', 'DATABASE', 1,
        1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '头像存储介质(DATABASE数据库BLOB,LOCAL_DISK容器安全目录)', 0);

INSERT IGNORE INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                               creator_id, updater_id, update_time, create_time, remark, deleted)
VALUES ('头像存储-磁盘相对子目录', 'sys.avatar.diskSubDir', '', 'attachment/avatar', 1,
        1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '基于FILE_BASE_DIR的头像相对子目录(默认attachment/avatar)', 0);
