CREATE TABLE IF NOT EXISTS sys_user_avatar (
    file_name    TEXT    NOT NULL PRIMARY KEY,
    user_id      INTEGER NULL,
    content_type TEXT    NOT NULL,
    file_size    INTEGER NOT NULL,
    sha256       TEXT    NOT NULL,
    file_data    BLOB    NOT NULL,
    create_time  TEXT    NULL
);

CREATE INDEX IF NOT EXISTS idx_sys_user_avatar_user ON sys_user_avatar (user_id);

INSERT INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                        creator_id, updater_id, update_time, create_time, remark, deleted)
SELECT '头像存储-存储介质模式', 'sys.avatar.storageMode', '["DATABASE","LOCAL_DISK"]', 'DATABASE', 1,
       1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '头像存储介质(DATABASE数据库BLOB,LOCAL_DISK容器安全目录)', 0
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'sys.avatar.storageMode');

INSERT INTO sys_config (config_name, config_key, config_options, config_value, is_allow_change,
                        creator_id, updater_id, update_time, create_time, remark, deleted)
SELECT '头像存储-磁盘相对子目录', 'sys.avatar.diskSubDir', '', 'attachment/avatar', 1,
       1, 1, '2026-12-29 00:00:00', '2026-12-29 00:00:00', '基于FILE_BASE_DIR的头像相对子目录(默认attachment/avatar)', 0
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'sys.avatar.diskSubDir');
