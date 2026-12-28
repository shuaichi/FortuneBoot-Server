-- FortuneBoot V1.9.0 固定存款（存单）全生命周期管理（SQLite）

CREATE TABLE IF NOT EXISTS fortune_deposit
(
    deposit_id               INTEGER PRIMARY KEY AUTOINCREMENT,
    book_id                  INTEGER         NOT NULL,
    group_id                 INTEGER         NOT NULL,
    deposit_name             TEXT            NULL,
    request_id               TEXT            NULL,
    request_hash             TEXT            NULL,
    account_id               INTEGER         NULL,
    bank_account_id          INTEGER         NULL,
    payee_id                 INTEGER         NULL,
    interest_category_id     INTEGER         NULL,
    funding_mode             INTEGER         NOT NULL DEFAULT 1,
    day_count_type           INTEGER         NOT NULL DEFAULT 1,
    principal                REAL            NOT NULL DEFAULT 0.0000,
    annual_rate              REAL            NOT NULL DEFAULT 0.0000,
    start_date               TEXT            NULL,
    maturity_date            TEXT            NULL,
    term_months              INTEGER         NULL,
    interest_type            INTEGER         NULL,
    pay_frequency            INTEGER         NULL,
    pay_day                  INTEGER         NULL,
    status                   INTEGER         NOT NULL DEFAULT 1,
    installment_count        INTEGER         NOT NULL DEFAULT 0,
    total_interest           REAL            NOT NULL DEFAULT 0.0000,
    currency_code            TEXT            NULL,
    principal_in_bill_id     INTEGER         NULL,
    early_withdraw_date      TEXT            NULL,
    early_withdraw_rate      REAL            NULL,
    early_interest           REAL            NULL,
    recovered_interest       REAL            NULL,
    early_principal_bill_id  INTEGER         NULL,
    early_interest_bill_id   INTEGER         NULL,
    remark                   TEXT            NULL,
    creator_id               INTEGER         NULL,
    updater_id               INTEGER         NULL,
    update_time              TEXT            NULL,
    create_time              TEXT            NULL,
    deleted                  INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_book_status ON fortune_deposit (book_id, status);
CREATE INDEX IF NOT EXISTS idx_deposit_group_status ON fortune_deposit (group_id, status);
CREATE UNIQUE INDEX IF NOT EXISTS uk_deposit_request ON fortune_deposit (book_id, request_id);

CREATE TABLE IF NOT EXISTS fortune_deposit_installment
(
    installment_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id         INTEGER         NOT NULL,
    book_id            INTEGER         NOT NULL,
    seq                INTEGER         NOT NULL,
    period_start       TEXT            NULL,
    due_date           TEXT            NULL,
    days               INTEGER         NULL,
    interest_amount    REAL            NOT NULL DEFAULT 0.0000,
    principal_amount   REAL            NOT NULL DEFAULT 0.0000,
    status             INTEGER         NOT NULL DEFAULT 1,
    confirm_date       TEXT            NULL,
    interest_bill_id   INTEGER         NULL,
    principal_bill_id  INTEGER         NULL,
    creator_id         INTEGER         NULL,
    updater_id         INTEGER         NULL,
    update_time        TEXT            NULL,
    create_time        TEXT            NULL,
    deleted            INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_installment_deposit_seq ON fortune_deposit_installment (deposit_id, seq);
CREATE INDEX IF NOT EXISTS idx_deposit_installment_book_status_due ON fortune_deposit_installment (book_id, status, due_date);

CREATE TABLE IF NOT EXISTS fortune_deposit_extra
(
    extra_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    deposit_id     INTEGER         NOT NULL,
    book_id        INTEGER         NOT NULL,
    amount         REAL            NOT NULL DEFAULT 0.0000,
    received_date  TEXT            NULL,
    account_id     INTEGER         NULL,
    bill_id        INTEGER         NULL,
    remark         TEXT            NULL,
    creator_id     INTEGER         NULL,
    updater_id     INTEGER         NULL,
    update_time    TEXT            NULL,
    create_time    TEXT            NULL,
    deleted        INTEGER         NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_deposit_extra_deposit ON fortune_deposit_extra (deposit_id);

ALTER TABLE fortune_bill ADD COLUMN deposit_id INTEGER NULL;
ALTER TABLE fortune_bill ADD COLUMN deposit_bill_role TEXT NULL;

CREATE INDEX IF NOT EXISTS idx_fortune_bill_deposit ON fortune_bill (deposit_id);
CREATE INDEX IF NOT EXISTS idx_fortune_bill_book_deposit ON fortune_bill (book_id, deposit_id, deleted);
