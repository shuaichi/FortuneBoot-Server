-- FortuneBoot V1.9.0 存单（MySQL）

-- 1. 存单主表
create table if not exists fortune_deposit
(
    deposit_id           bigint auto_increment comment '主键'
        primary key,
    book_id              bigint                   not null comment '账本id',
    group_id             bigint                   not null comment '分组id',
    deposit_name         varchar(50)              null comment '存单名称',
    request_id           varchar(64)              null comment '请求幂等ID',
    account_id           bigint                   null comment '存单账户id',
    bank_account_id      bigint                   null comment '银行卡账户id',
    principal            decimal(20, 4) default 0.0000 not null comment '本金',
    annual_rate          decimal(8, 4)  default 0.0000 not null comment '年利率（百分数）',
    start_date           date                     null comment '起存日',
    maturity_date        date                     null comment '到期日',
    term_months          int                      null comment '期限（月）',
    interest_type        tinyint                  null comment '付息方式 1到期一次还本付息 2按期付息',
    pay_frequency        tinyint                  null comment '付息频率 1按月 2按季 3按年',
    pay_day              tinyint                  null comment '付息日 1~31',
    status               tinyint  default 1       not null comment '状态 1存续中 2已到期结清 3已提前支取',
    installment_count    int      default 0       not null comment '期数',
    total_interest       decimal(20, 4) default 0.0000 not null comment '全期总利息',
    currency_code        varchar(16)              null comment '币种',
    early_withdraw_date  date                     null comment '提前支取日',
    early_withdraw_rate  decimal(8, 4)            null comment '提前支取活期年利率（百分数）',
    early_interest       decimal(20, 4)           null comment '提前支取应得利息',
    recovered_interest   decimal(20, 4)           null comment '提前支取冲回金额',
    remark               varchar(200)             null comment '备注',
    creator_id           bigint                   null comment '创建者ID',
    updater_id           bigint                   null comment '更新者ID',
    update_time          datetime                 null comment '更新时间',
    create_time          datetime                 null comment '创建时间',
    deleted              tinyint(1) default 0     not null comment '逻辑删除',
    constraint idx_deposit_book_status index (book_id, status),
    constraint uk_deposit_request unique (book_id, request_id)
)
    comment '存单主表';

-- 2. 付息计划表（一期一行，建单时一次落库）
create table if not exists fortune_deposit_installment
(
    installment_id     bigint auto_increment comment '主键'
        primary key,
    deposit_id         bigint                   not null comment '存单id',
    book_id            bigint                   not null comment '账本id',
    seq                int                      not null comment '期次',
    period_start       date                     null comment '计息区间起日',
    due_date           date                     null comment '本期付息日',
    days               int                      null comment '本期天数',
    interest_amount    decimal(20, 4) default 0.0000 not null comment '本期利息',
    principal_amount   decimal(20, 4) default 0.0000 not null comment '本期本金（仅最后一期>0）',
    status             tinyint  default 1       not null comment '状态 1待收 2已确认 3已作废',
    confirm_date       date                     null comment '确认日',
    interest_bill_id   bigint                   null comment '利息流水id',
    principal_bill_id  bigint                   null comment '本金流水id',
    creator_id         bigint                   null comment '创建者ID',
    updater_id         bigint                   null comment '更新者ID',
    update_time        datetime                 null comment '更新时间',
    create_time        datetime                 null comment '创建时间',
    deleted            tinyint(1) default 0     not null comment '逻辑删除',
    constraint idx_deposit_installment_deposit_seq index (deposit_id, seq),
    constraint idx_deposit_installment_status_due index (status, due_date)
)
    comment '存单付息计划表';

-- 3. 额外利息表
create table if not exists fortune_deposit_extra
(
    extra_id       bigint auto_increment comment '主键'
        primary key,
    deposit_id     bigint                   not null comment '存单id',
    book_id        bigint                   not null comment '账本id',
    amount         decimal(20, 4) default 0.0000 not null comment '金额',
    received_date  date                     null comment '到账日',
    account_id     bigint                   null comment '到账账户id',
    bill_id        bigint                   null comment '流水id',
    remark         varchar(200)             null comment '备注',
    creator_id     bigint                   null comment '创建者ID',
    updater_id     bigint                   null comment '更新者ID',
    update_time    datetime                 null comment '更新时间',
    create_time    datetime                 null comment '创建时间',
    deleted        tinyint(1) default 0     not null comment '逻辑删除'
)
    comment '存单额外利息表';

-- 4. fortune_bill 追加存单来源列 + 索引
ALTER TABLE fortune_bill
    ADD COLUMN deposit_id bigint null comment '存单id' after order_id;

create index idx_fortune_bill_deposit on fortune_bill (deposit_id);
