-- FortuneBoot V1.8.2.1 增量迁移（SQLite）：M0-S5 升级迁移隔离区（缺汇率流水 & 无法解析历史时间文本）
CREATE TABLE IF NOT EXISTS fortune_migration_quarantine
(
    quarantine_id INTEGER PRIMARY KEY AUTOINCREMENT,
    source_table  TEXT    NOT NULL,
    record_pk     INTEGER NOT NULL,
    book_id       INTEGER NULL,
    column_name   TEXT    NOT NULL,
    raw_value     TEXT    NULL,
    reason_code   TEXT    NOT NULL,
    resolved      INTEGER NOT NULL DEFAULT 0,
    create_time   TEXT    NOT NULL DEFAULT (datetime('now', 'localtime')),
    update_time   TEXT    NOT NULL DEFAULT (datetime('now', 'localtime'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_fortune_migration_quarantine_target
    ON fortune_migration_quarantine (source_table, record_pk, column_name, reason_code);

CREATE INDEX IF NOT EXISTS idx_fortune_migration_quarantine_book_open
    ON fortune_migration_quarantine (book_id, resolved, reason_code);
