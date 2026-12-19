-- FortuneBoot V1.9.0 存单（SQLite）

-- 1. 存单主表
create table if not exists fortune_deposit
(
    deposit_id           INTEGER PRIMARY KEY AUTOINCREMENT,
    book_id              INTEGER NOT NULL,
    group_id             INTEGER NOT NULL,
    deposit_name         TEXT,
    request_id           TEXT,
    account_id           INTEGER,
    bank_account_id      INTEGER,
    principal            DECIMAL(20, 4) DEFAULT 0.0000 NOT NULL,
    annual_rate          DECIMAL(8, 4)  DEFAULT 0.0000 NOT NULL,
    start_date           TEXT,
    maturity_date        TEXT,
    term_months          INTEGER,
    interest_type        INTEGER,
    pay_frequency        INTEGER,
    pay_day              INTEGER,
    status               INTEGER DEFAULT 1 NOT NULL,
    installment_count    INTEGER DEFAULT 0 NOT NULL,
    total_interest       DECIMAL(20, 4) DEFAULT 0.0000 NOT NULL,
    currency_code        TEXT,
    early_withdraw_date  TEXT,
    early_withdraw_rate  DECIMAL(8, 4),
    early_interest       DECIMAL(20, 4),
    recovered_interest   DECIMAL(20, 4),
    remark               TEXT,
    creator_id           INTEGER,
    updater_id           INTEGER,
    update_time          TEXT,
    create_time          TEXT,
    deleted              INTEGER DEFAULT 0 NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_deposit_book_status ON fortune_deposit (book_id, status);
CREATE UNIQUE INDEX IF NOT EXISTS uk_deposit_request ON fortune_deposit (book_id, request_id);

-- 2. 付息计划表（一期一行，建单时一次落库）
create table if not exists fortune_deposit_installment
(
    installment_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id         INTEGER NOT NULL,
    book_id            INTEGER NOT NULL,
    seq                INTEGER NOT NULL,
    period_start       TEXT,
    due_date           TEXT,
    days               INTEGER,
    interest_amount    DECIMAL(20, 4) DEFAULT 0.0000 NOT NULL,
    principal_amount   DECIMAL(20, 4) DEFAULT 0.0000 NOT NULL,
    status             INTEGER DEFAULT 1 NOT NULL,
    confirm_date       TEXT,
    interest_bill_id   INTEGER,
    principal_bill_id  INTEGER,
    creator_id         INTEGER,
    updater_id         INTEGER,
    update_time        TEXT,
    create_time        TEXT,
    deleted            INTEGER DEFAULT 0 NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_deposit_installment_deposit_seq ON fortune_deposit_installment (deposit_id, seq);
CREATE INDEX IF NOT EXISTS idx_deposit_installment_status_due ON fortune_deposit_installment (status, due_date);

-- 3. 额外利息表
create table if not exists fortune_deposit_extra
(
    extra_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id     INTEGER NOT NULL,
    book_id        INTEGER NOT NULL,
    amount         DECIMAL(20, 4) DEFAULT 0.0000 NOT NULL,
    received_date  TEXT,
    account_id     INTEGER,
    bill_id        INTEGER,
    remark         TEXT,
    creator_id     INTEGER,
    updater_id     INTEGER,
    update_time    TEXT,
    create_time    TEXT,
    deleted        INTEGER DEFAULT 0 NOT NULL
);

-- 4. fortune_bill 追加存单来源列 + 索引
ALTER TABLE fortune_bill ADD COLUMN deposit_id INTEGER;

CREATE INDEX IF NOT EXISTS idx_fortune_bill_deposit ON fortune_bill (deposit_id);
