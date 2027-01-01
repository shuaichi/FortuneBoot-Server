create table if not exists fortune_account
(
    account_id       bigint auto_increment comment '主键'
    primary key,
    card_no          varchar(128)                  null comment '卡号',
    account_name     varchar(64)                   null comment '账户名',
    balance          decimal(20, 4) default 0.0000 not null comment '余额',
    bill_day         date                          null comment '账单日',
    repay_day        date                          null comment '还款日',
    can_expense      tinyint(1)     default 0      null comment '可支出',
    can_income       tinyint(1)     default 0      null comment '可收入',
    can_transfer_out tinyint(1)     default 0      null comment '可转出',
    can_transfer_in  tinyint(1)     default 0      null comment '可转入',
    credit_limit     decimal                       null comment '信用额度',
    currency_code    varchar(16)    default 'CNY'  not null comment '币种',
    enable           tinyint(1)     default 1      not null comment '是否启用',
    include          tinyint(1)     default 1      not null comment '是否计入净资产',
    apr              decimal(8, 4)                 null comment '利率',
    initial_balance  decimal(20, 4) default 0.0000 null comment '期初余额',
    account_type     tinyint                       not null comment '账户类型 1、活期 2、信用 3、资产 4、贷款',
    group_id         bigint                        not null comment '分组id',
    sort             int                           null comment '排序',
    recycle_bin      tinyint(1)     default 0      not null comment '回收站',
    remark           varchar(1024)  default ''     not null comment '备注',
    creator_id       bigint                        null comment '创建者ID',
    updater_id       bigint                        null comment '更新者ID',
    update_time      datetime                      null comment '更新时间',
    create_time      datetime                      null comment '创建时间',
    deleted          tinyint(1)     default 0      not null comment '逻辑删除'
    )
    comment '账户表';

create index idx_fortune_account_balance
    on fortune_account (balance);

create index idx_fortune_account_currency
    on fortune_account (currency_code);

create index idx_fortune_account_deleted
    on fortune_account (deleted);

create index idx_fortune_account_main
    on fortune_account (group_id, recycle_bin, account_type, sort);


create table if not exists fortune_balance_snapshot
(
    snapshot_id       bigint auto_increment comment '主键'
        primary key,
    group_id          bigint                        not null comment '分组ID',
    book_id           bigint                        null comment '账本ID',
    account_id        bigint                        not null comment '账户ID',
    snapshot_date     date                          not null comment '快照日期',
    currency_code     varchar(16)                   null comment '账户币种',
    balance           decimal(15, 2) default 0.00   not null comment '账户余额',
    converted_balance decimal(15, 2) default 0.00   not null comment '转换后余额',
    total_assets      decimal(15, 2) default 0.00   not null comment '总资产',
    total_liabilities decimal(15, 2) default 0.00   not null comment '总负债',
    net_assets        decimal(15, 2) default 0.00   not null comment '净资产',
    creator_id        bigint                        null comment '创建者ID',
    create_time       datetime       default CURRENT_TIMESTAMP null comment '创建时间',
    updater_id        bigint                        null comment '更新者ID',
    update_time       datetime       default CURRENT_TIMESTAMP null on update CURRENT_TIMESTAMP comment '更新时间',
    deleted           tinyint(1)     default 0      not null comment '删除标志',
    unique key uk_snapshot_account (snapshot_date, account_id)
)
    comment '账户余额快照表';

create index idx_account_deleted_date
    on fortune_balance_snapshot (account_id, deleted, snapshot_date);

create index idx_group_deleted_date
    on fortune_balance_snapshot (group_id, deleted, snapshot_date);

create table if not exists fortune_alert
(
    alert_id        bigint auto_increment comment '主键'
    primary key,
    alert_title     varchar(128)         null comment '标题',
    start_date      datetime             null comment '开始提醒日期',
    end_date        datetime             null comment '结束提醒日期',
    interval_type   int                  null comment '间隔类型',
    corn_expression varchar(16)          null comment 'corn表达式',
    times           int                  null comment '次数',
    run_times       int                  null comment '已执行次数',
    user_id         bigint               null comment '用户ID',
    content         varchar(1024)        null comment '提醒内容',
    creator_id      bigint               null comment '创建者ID',
    updater_id      bigint               null comment '更新者ID',
    update_time     datetime             null comment '更新时间',
    create_time     datetime             null comment '创建时间',
    deleted         tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '提醒事项';

create table if not exists fortune_bill
(
    bill_id          bigint auto_increment comment '主键'
    primary key,
    book_id          bigint                   not null comment '账本id',
    title            varchar(128)             null comment '标题',
    trade_time       datetime                 null comment '交易时间',
    account_id       bigint                   null comment '账户id',
    amount           decimal(20, 4)           null comment '金额',
    converted_amount      decimal(20, 4)      null comment '汇率转换后的金额',
    book_converted_amount decimal(20, 4)      null comment '折算为账本默认币种的金额',
    order_id         bigint                   null comment '关联单据id',
    payee_id         bigint                   null comment '交易对象',
    bill_type        tinyint                  null comment '流水类型',
    to_account_id    bigint                   null comment '转账到的账户',
    confirm          tinyint(1)               null comment '是否确认',
    include          tinyint(1)               null comment '是否统计',
    recycle_bin      tinyint(1)    default 0  not null comment '回收站',
    remark           varchar(1024) default '' not null comment '备注',
    creator_id       bigint                   null comment '创建者ID',
    updater_id       bigint                   null comment '更新者ID',
    update_time      datetime                 null comment '更新时间',
    create_time      datetime                 null comment '创建时间',
    deleted          tinyint(1)    default 0  not null comment '逻辑删除'
    )
    comment '账单流水表';

create index idx_fortune_bill_book_amount
    on fortune_bill (book_id, amount);

create index idx_fortune_bill_book_time
    on fortune_bill (book_id, trade_time);

create index idx_fortune_bill_book_time_id
    on fortune_bill (book_id, trade_time, bill_id);

create index idx_fortune_bill_book_amount_id
    on fortune_bill (book_id, book_converted_amount, bill_id);

create index idx_fortune_bill_book_type_account_time
    on fortune_bill (book_id, bill_type, account_id, trade_time);

create index idx_fortune_bill_deleted
    on fortune_bill (deleted);

create index idx_fortune_bill_payee
    on fortune_bill (payee_id);

create index idx_fortune_bill_title
    on fortune_bill (title);

create table if not exists fortune_book
(
    book_id                         bigint auto_increment comment '主键'
    primary key,
    group_id                        bigint                      not null comment '所属组id',
    book_name                       varchar(128)                not null comment '账本名称',
    default_currency                varchar(16)   default 'CNY' not null comment '默认币种',
    default_expense_account_id      bigint                      null comment '默认支出账户ID',
    default_income_account_id       bigint                      null comment '默认收入账户ID',
    default_transfer_out_account_id bigint                      null comment '默认转出账户ID',
    default_transfer_in_account_id  bigint                      null comment '默认转入账户ID',
    sort                            int                         null comment '顺序',
    enable                          tinyint(1)    default 1     not null comment '是否启用',
    recycle_bin                     tinyint(1)    default 0     not null comment '是否启用',
    remark                          varchar(1024) default ''    not null comment '备注',
    creator_id                      bigint                      null comment '创建者ID',
    updater_id                      bigint                      null comment '更新者ID',
    update_time                     datetime                    null comment '更新时间',
    create_time                     datetime                    null comment '创建时间',
    deleted                         tinyint(1)    default 0     not null comment '逻辑删除',
    bill_revision                   bigint        default 0     not null comment '账本流水单调修订水位号'
    )
    comment '账本表';

create index idx_fortune_book_deleted
    on fortune_book (deleted);

create index idx_fortune_book_group_recycle_enable_sort
    on fortune_book (group_id, recycle_bin, enable, sort);

INSERT INTO fortune_book (book_id, group_id, book_name, default_currency, default_expense_account_id, default_income_account_id, default_transfer_out_account_id, default_transfer_in_account_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (1, 1, '默认账本', 'CNY', null, null, null, null, null, 1, 0, '用于个人生活记账。将支出分为维持类，消费类，提升类，社交类4个大类，收入分为主动收入，被动收入，社交收入3个大类。', 1, 1, '2025-09-28 17:45:27', '2025-09-28 17:45:08', 0);

create table if not exists fortune_category
(
    category_id   bigint auto_increment comment '主键'
    primary key,
    category_type tinyint                  not null comment '1、支出分类 2、收入分类',
    category_name varchar(128)             not null comment '分类名称',
    book_id       bigint                   not null comment '所属账本ID',
    parent_id     bigint                   not null comment '父级ID',
    sort          int                      null comment '顺序',
    enable        tinyint(1)    default 1  not null comment '是否启用',
    recycle_bin   tinyint(1)    default 0  not null comment '是否启用',
    remark        varchar(1024) default '' not null comment '备注',
    creator_id    bigint                   null comment '创建者ID',
    updater_id    bigint                   null comment '更新者ID',
    update_time   datetime                 null comment '更新时间',
    create_time   datetime                 null comment '创建时间',
    deleted       tinyint(1)    default 0  not null comment '逻辑删除'
    )
    comment '分类表';

create index idx_fortune_category_book_parent
    on fortune_category (book_id, parent_id);

create index idx_fortune_category_book_recycle_type_enable_sort
    on fortune_category (book_id, recycle_bin, category_type, enable, sort);

create index idx_fortune_category_deleted
    on fortune_category (deleted);

INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (1, 1, '维持类', 1, -1, 100, 1, 0, '维持生活的必须开支，是无法节省的开支。', 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (2, 1, '消费类', 1, -1, 200, 1, 0, '可以节省的开支，比如娱乐，旅游等。', 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (3, 1, '提升类', 1, -1, 300, 1, 0, '提升自己的生存能力，比如买书，保险等消费。', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (4, 1, '社交类', 1, -1, 400, 1, 0, '社交类型的支出，比如请朋友吃饭，送礼等。', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (5, 2, '主动收入', 1, -1, 100, 1, 0, '即劳动收入，指用时间来换取金钱，它最大的特点就是必须花费时间和精力去获得。', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (6, 2, '工资', 1, 5, 100, 1, 0, '', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (7, 2, '兼职', 1, 5, 200, 1, 0, '', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (8, 2, '薅羊毛', 1, 5, 300, 1, 0, '利用各种网络金融产品或红包活动推广下线抽成赚钱，比如外卖优惠券、减免优惠、送话费等。', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (9, 2, '被动收入', 1, -1, 200, 1, 0, '', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (10, 2, '理财', 1, 9, 100, 1, 0, '', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (11, 2, '租金', 1, 9, 200, 1, 0, '', 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_category (category_id, category_type, category_name, book_id, parent_id, sort, enable, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (12, 2, '社交收入', 1, -1, 300, 1, 0, '比如收到的红包。', 1, null, null, '2025-09-28 17:45:12', 0);

create table if not exists fortune_category_relation
(
    category_relation_id bigint auto_increment comment '主键'
    primary key,
    category_id          bigint               not null comment '分类id',
    bill_id              bigint               not null comment '账单流水ID',
    amount               decimal(20, 4)       not null comment '金额',
    creator_id           bigint               null comment '创建者ID',
    updater_id           bigint               null comment '更新者ID',
    update_time          datetime             null comment '更新时间',
    create_time          datetime             null comment '创建时间',
    deleted              tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '交易标签和账单的关系表';

create index idx_fortune_category_relation_bill
    on fortune_category_relation (bill_id);

create index idx_fortune_category_relation_category
    on fortune_category_relation (category_id);

create index idx_fortune_category_relation_deleted
    on fortune_category_relation (deleted);

create table if not exists fortune_currency
(
    currency_id   bigint auto_increment comment '主键'
    primary key,
    currency_name varchar(128)         not null comment '货币名称',
    rate          decimal(20, 8)       not null comment '汇率',
    remark        varchar(1024)        null comment '备注',
    creator_id    bigint               null comment '创建者ID',
    updater_id    bigint               null comment '更新者ID',
    update_time   datetime             null comment '更新时间',
    create_time   datetime             null comment '创建时间',
    deleted       tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '货币表';

create table if not exists fortune_file
(
    file_id         bigint auto_increment comment '主键'
    primary key,
    bill_id         bigint               null comment '账单流水ID',
    goods_keeper_id bigint               null comment '归物ID',
    content_type    varchar(128)         null comment '内容类型',
    file_data     longblob             null comment '文件数据',
    size          bigint               null comment '文件大小',
    original_name varchar(255)         null comment '原始名称',
    creator_id    bigint               null comment '创建者ID',
    updater_id    bigint               null comment '更新者ID',
    update_time   datetime             null comment '更新时间',
    create_time   datetime             null comment '创建时间',
    deleted       tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '账单文件表';

create index idx_fortune_file_bill
    on fortune_file (bill_id);

create index idx_fortune_file_goods_keeper
    on fortune_file (goods_keeper_id);

create index idx_fortune_file_deleted
    on fortune_file (deleted);

create table fortune_finance_order
(
    order_id    bigint auto_increment comment '主键'
        primary key,
    book_id     bigint                        not null comment '账本id',
    title       varchar(128)                  not null comment '单据名称',
    type        smallint                      not null comment '单据类型',
    out_amount  decimal(20, 4) default 0.0000 not null comment '出金额',
    in_amount   decimal(20, 4) default 0.0000 null comment '入金额',
    status      smallint                      not null comment '状态',
    submit_time datetime                      null comment '提交时间',
    close_time  datetime                      null comment '关闭时间',
    remark      varchar(1024)  default ''     not null comment '备注',
    creator_id  bigint                        null comment '创建者ID',
    updater_id  bigint                        null comment '更新者ID',
    update_time datetime                      null comment '更新时间',
    create_time datetime                      null comment '创建时间',
    deleted     tinyint(1)     default 0      not null comment '逻辑删除'
)
    comment '报销单表';

create index idx_fortune_book_group_recycle_enable_sort
    on fortune_finance_order (book_id);

create table if not exists fortune_goods_keeper
(
    goods_keeper_id bigint auto_increment comment '主键'
    primary key,
    goods_name      varchar(128)         not null comment '名称',
    book_id         bigint               not null comment '账本id',
    category_id     bigint               not null comment '分类id',
    tag_id          bigint               null comment '标签id',
    price           decimal(20, 4)       not null comment '购买价格',
    purchase_date   date                 not null comment '购买日期',
    warranty_date   date                 null comment '保修日期',
    use_by_times    tinyint(1) default 0 null comment '按次使用',
    usage_num       bigint               null comment '使用次数',
    status          tinyint    default 1 not null comment '状态',
    retired_date    date                 null comment '退役日期',
    sold_price      decimal(20, 4)       null comment '出二手价格',
    remark          varchar(512)         null comment '备注',
    creator_id      bigint               null comment '创建者ID',
    updater_id      bigint               null comment '更新者ID',
    update_time     datetime             null comment '更新时间',
    create_time     datetime             null comment '创建时间',
    deleted         tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '归物表';

create index idx_fortune_goods_keeper_book
    on fortune_goods_keeper (book_id);

create index idx_fortune_goods_keeper_deleted
    on fortune_goods_keeper (deleted);

create table if not exists fortune_group
(
    group_id         bigint auto_increment comment '主键'
    primary key,
    group_name       varchar(128)              not null comment '分组名称',
    default_currency varchar(16) default 'CNY' not null comment '默认币种',
    enable           tinyint(1)  default 1     not null comment '是否启用',
    default_book_id  bigint      default 0     not null comment '默认操作账本',
    remark           varchar(1024)             null comment '备注',
    creator_id       bigint                    null comment '创建者ID',
    updater_id       bigint                    null comment '更新者ID',
    update_time      datetime                  null comment '更新时间',
    create_time      datetime                  null comment '创建时间',
    deleted          tinyint(1)  default 0     not null comment '逻辑删除'
    )
    comment '分组表';

INSERT INTO fortune_group (group_id, group_name, default_currency, enable, default_book_id, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (1, '默认分组', 'CNY', 1, 1, '超级管理员初始化的默认分组。', 1, 1, '2025-09-28 17:45:12', '2025-09-28 17:45:08', 0);

create table if not exists fortune_payee
(
    payee_id    bigint auto_increment comment '主键'
    primary key,
    book_id     bigint               not null comment '账本id',
    payee_name  varchar(128)         not null comment '交易对象名称',
    can_expense tinyint(1) default 0 not null comment '可支出',
    can_income  tinyint(1) default 0 not null comment '可收入',
    enable      tinyint(1) default 1 not null comment '是否启用',
    recycle_bin tinyint(1) default 0 not null comment '回收站',
    sort        int                  null comment '顺序',
    remark      varchar(1024)        null comment '备注',
    creator_id  bigint               null comment '创建者ID',
    updater_id  bigint               null comment '更新者ID',
    update_time datetime             null comment '更新时间',
    create_time datetime             null comment '创建时间',
    deleted     tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '交易对象表';

create index idx_fortune_payee_book_expense_income
    on fortune_payee (book_id, can_expense, can_income);

create index idx_fortune_payee_book_recycle_enable_sort
    on fortune_payee (book_id, recycle_bin, enable, sort);

create index idx_fortune_payee_deleted
    on fortune_payee (deleted);

create index idx_fortune_payee_name
    on fortune_payee (payee_name);

INSERT INTO fortune_payee (payee_id, book_id, payee_name, can_expense, can_income, enable, recycle_bin, sort, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (1, 1, '美团外卖', 1, 0, 1, 0, 200, null, 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_payee (payee_id, book_id, payee_name, can_expense, can_income, enable, recycle_bin, sort, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (2, 1, '京东商城', 1, 0, 1, 0, 100, null, 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_payee (payee_id, book_id, payee_name, can_expense, can_income, enable, recycle_bin, sort, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (3, 1, '淘宝商城', 1, 0, 1, 0, 400, null, 1, null, null, '2025-09-28 17:45:12', 0);
INSERT INTO fortune_payee (payee_id, book_id, payee_name, can_expense, can_income, enable, recycle_bin, sort, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (4, 1, '拼多多', 1, 0, 1, 0, 300, null, 1, null, null, '2025-09-28 17:45:12', 0);

CREATE TABLE `fortune_member`
(
    `member_id`   bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
    `book_id`     bigint(20) NOT NULL COMMENT '账本ID',
    `member_name` varchar(50) NOT NULL COMMENT '成员名称',
    `sort`        int(11) DEFAULT '0' COMMENT '排序',
    `enable`      tinyint(1) DEFAULT '1' COMMENT '是否启用',
    `remark`      varchar(512) DEFAULT NULL COMMENT '备注',
    `recycle_bin` tinyint(1) DEFAULT '0' COMMENT '回收站',
    `creator_id`  bigint(20) DEFAULT NULL COMMENT '创建者ID',
    `create_time` datetime     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updater_id`  bigint(20) DEFAULT NULL COMMENT '更新者ID',
    `update_time` datetime     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`     tinyint(1) DEFAULT '0' COMMENT '删除标志',
    PRIMARY KEY (`member_id`),
    KEY           `idx_book_id` (`book_id`),
    KEY           `idx_book_deleted_enable_sort` (`book_id`, `deleted`, `enable`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账单成员表';

CREATE TABLE `fortune_member_relation`
(
    `member_relation_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
    `bill_id`            bigint(20) NOT NULL COMMENT '账单ID',
    `member_id`          bigint(20) NOT NULL COMMENT '成员ID',
    `creator_id`         bigint(20) DEFAULT NULL COMMENT '创建者ID',
    `create_time`        datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updater_id`         bigint(20) DEFAULT NULL COMMENT '更新者ID',
    `update_time`        datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`            tinyint(1) DEFAULT '0' COMMENT '删除标志',
    PRIMARY KEY (`member_relation_id`),
    UNIQUE KEY `uk_bill_member` (`bill_id`, `member_id`),
    KEY                  `idx_bill_deleted` (`bill_id`, `deleted`),
    KEY                  `idx_member_deleted` (`member_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账单成员关系表';

create table if not exists fortune_recurring_bill_log
(
    log_id             bigint auto_increment comment '主键'
    primary key,
    rule_id            bigint                   not null comment '周期记账规则id',
    execution_time     datetime                 not null comment '执行时间',
    status             tinyint                  not null comment '执行状态：1-成功 2-失败 3-跳过',
    bill_id            bigint                   not null comment '生成的交易记录ID',
    error_msg          varchar(1024) default '' not null comment '错误信息',
    execution_duration int           default 0  not null comment '执行耗时（毫秒）',
    creator_id         bigint                   null comment '创建者ID',
    updater_id         bigint                   null comment '更新者ID',
    update_time        datetime                 null comment '更新时间',
    create_time        datetime                 null comment '创建时间',
    deleted            tinyint(1)    default 0  not null comment '逻辑删除'
    )
    comment '周期记账执行日志表';

create index idx_execution_time
    on fortune_recurring_bill_log (execution_time);

create index idx_rule_id
    on fortune_recurring_bill_log (rule_id);

create index idx_status
    on fortune_recurring_bill_log (status);

create table if not exists fortune_recurring_bill_rule
(
    rule_id             bigint auto_increment comment '主键'
    primary key,
    book_id             bigint                   not null,
    rule_name           varchar(100)             not null comment '规则名称',
    cron_expression     varchar(100)             not null comment 'Cron表达式',
    enable              tinyint(1)    default 1  not null comment '启用状态',
    bill_request        json                     not null comment '执行的账单参数',
    start_date          date                     null comment '开始日期',
    end_date            date                     null comment '结束日期',
    max_executions      bigint                   null comment '最大执行次数，NULL表示无限制',
    executed_count      bigint        default 0  null comment '已执行次数',
    last_executed_time  datetime                 null comment '上次执行时间',
    next_execution_time datetime                 null comment '下次执行时间',
    last_recovery_check datetime                 null comment '上次恢复检查时间',
    recovery_strategy   int                      null comment '补偿策略1、全部补偿 2、仅补偿最近N次 3、不补偿',
    max_recovery_count  int                      null comment '最大补偿次数',
    remark              varchar(1024) default '' not null comment '备注',
    creator_id          bigint                   null comment '创建者ID',
    updater_id          bigint                   null comment '更新者ID',
    update_time         datetime                 null comment '更新时间',
    create_time         datetime                 null comment '创建时间',
    deleted             tinyint(1)    default 0  not null comment '逻辑删除'
    )
    comment '周期记账规则表';

create index idx_book_id
    on fortune_recurring_bill_rule (book_id);

create table if not exists fortune_tag
(
    tag_id       bigint auto_increment comment '主键'
    primary key,
    tag_name     varchar(128)         not null comment '标签名称',
    book_id      bigint               not null comment '账本ID',
    parent_id    bigint               not null comment '父级ID',
    can_expense  tinyint(1) default 0 not null comment '可支出',
    can_income   tinyint(1) default 0 not null comment '可收入',
    can_transfer tinyint(1) default 0 not null comment '可转账',
    enable       tinyint(1) default 1 not null comment '是否启用',
    sort         int                  null comment '顺序',
    recycle_bin  tinyint(1) default 0 not null comment '回收站',
    remark       varchar(1024)        null comment '备注',
    creator_id   bigint               null comment '创建者ID',
    updater_id   bigint               null comment '更新者ID',
    update_time  datetime             null comment '更新时间',
    create_time  datetime             null comment '创建时间',
    deleted      tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '交易标签表';

create index idx_fortune_tag_book_expense_income_transfer_enable
    on fortune_tag (book_id, can_expense, can_income, can_transfer, enable);

create index idx_fortune_tag_book_parent
    on fortune_tag (book_id, parent_id);

create index idx_fortune_tag_book_recycle_sort
    on fortune_tag (book_id, recycle_bin, sort);

create index idx_fortune_tag_deleted
    on fortune_tag (deleted);

create index idx_fortune_tag_name
    on fortune_tag (tag_name);

INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (1, '饮食', 1, -1, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (2, '居住', 1, -1, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (3, '衣着', 1, -1, 1, 0, 0, 1, 300, 0, '维护个人形象方面的支出，比如美容，美甲，衣服，首饰等。', 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (4, '出行', 1, -1, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (5, '数码', 1, -1, 1, 0, 0, 1, 500, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (6, '养车', 1, -1, 1, 0, 0, 1, 600, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (7, '医疗', 1, -1, 1, 0, 0, 1, 700, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (8, '教育', 1, -1, 1, 0, 0, 1, 800, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (9, '娱乐', 1, -1, 1, 0, 0, 1, 900, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (10, '日用', 1, -1, 1, 0, 0, 1, 1000, 0, '日用消耗品。', 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (11, '早餐', 1, 1, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:08', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (12, '午餐', 1, 1, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (13, '晚餐', 1, 1, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (14, '零食', 1, 1, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (15, '买菜', 1, 1, 1, 0, 0, 1, 500, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (16, '水果', 1, 1, 1, 0, 0, 1, 600, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (17, '房租', 1, 2, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (18, '水费', 1, 2, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (19, '电费', 1, 2, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (20, '天然气', 1, 2, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (21, '物业费', 1, 2, 1, 0, 0, 1, 500, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (22, '话费', 1, 2, 1, 0, 0, 1, 600, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (23, '房贷', 1, 2, 1, 0, 0, 1, 700, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (24, '衣服', 1, 3, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (25, '理发', 1, 3, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (26, '地铁', 1, 4, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:09', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (27, '公交', 1, 4, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (28, '打车', 1, 4, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (29, '顺风车', 1, 4, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (30, '高铁', 1, 4, 1, 0, 0, 1, 500, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (31, '手机', 1, 5, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (32, '电脑', 1, 5, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (33, '软件', 1, 5, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (34, '配件', 1, 5, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (35, '加油', 1, 6, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (36, '停车', 1, 6, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (37, '维修', 1, 6, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (38, '洗车', 1, 6, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (39, '过路费', 1, 6, 1, 0, 0, 1, 500, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (40, '违章罚款', 1, 6, 1, 0, 0, 1, 600, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (41, '车险', 1, 6, 1, 0, 0, 1, 700, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (42, '配饰', 1, 6, 1, 0, 0, 1, 800, 0, null, 1, null, null, '2025-09-28 17:45:10', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (43, '年检', 1, 6, 1, 0, 0, 1, 900, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (44, '烟', 1, 1, 1, 0, 0, 1, 700, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (45, '酒', 1, 1, 1, 0, 0, 1, 800, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (46, '饮用水', 1, 1, 1, 0, 0, 1, 900, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (47, '牛奶', 1, 1, 1, 0, 0, 1, 1000, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (48, '飞机', 1, 4, 1, 0, 0, 1, 600, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (49, '体检', 1, 7, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (50, '保险', 1, 7, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (51, '保健品', 1, 7, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (52, '牙科', 1, 7, 1, 0, 0, 1, 400, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (53, '买书', 1, 8, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (54, '培训', 1, 8, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (55, '游戏', 1, 9, 1, 0, 0, 1, 100, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (56, '电影', 1, 9, 1, 0, 0, 1, 200, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);
INSERT INTO fortune_tag (tag_id, tag_name, book_id, parent_id, can_expense, can_income, can_transfer, enable, sort, recycle_bin, remark, creator_id, updater_id, update_time, create_time, deleted) VALUES (57, '健身', 1, 9, 1, 0, 0, 1, 300, 0, null, 1, null, null, '2025-09-28 17:45:11', 0);

create table if not exists fortune_tag_relation
(
    tag_relation_id bigint auto_increment comment '主键'
    primary key,
    bill_id         bigint               not null comment '账单流水ID',
    tag_id          bigint               not null comment '标签ID',
    creator_id      bigint               null comment '创建者ID',
    updater_id      bigint               null comment '更新者ID',
    update_time     datetime             null comment '更新时间',
    create_time     datetime             null comment '创建时间',
    deleted         tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '交易标签和账单的关系表';

create index idx_fortune_tag_relation_bill
    on fortune_tag_relation (bill_id);

create index idx_fortune_tag_relation_deleted
    on fortune_tag_relation (deleted);

create index idx_fortune_tag_relation_tag
    on fortune_tag_relation (tag_id);

create table if not exists fortune_user_group_relation
(
    user_group_relation_id bigint auto_increment comment '主键'
    primary key,
    role_type              tinyint              not null comment '1、管理员 2、协作者 3、访客',
    group_id               bigint               not null comment '分组ID',
    user_id                bigint               not null comment '用户ID',
    creator_id             bigint               null comment '创建者ID',
    default_group          tinyint(1) default 0 not null comment '默认分组',
    updater_id             bigint               null comment '更新者ID',
    update_time            datetime             null comment '更新时间',
    create_time            datetime             null comment '创建时间',
    deleted                tinyint(1) default 0 not null comment '逻辑删除'
    )
    comment '用户/分组关系表';

create index idx_fortune_user_relation_deleted
    on fortune_user_group_relation (deleted);

create index idx_fortune_user_relation_group
    on fortune_user_group_relation (group_id);

create index idx_fortune_user_relation_user
    on fortune_user_group_relation (user_id);

INSERT INTO fortune_user_group_relation (user_group_relation_id, role_type, group_id, user_id, creator_id, default_group, updater_id, update_time, create_time, deleted) VALUES (1, 1, 1, 1, 1, 1, null, null, '2025-09-28 17:45:08', 0);

create table if not exists sys_config
(
    config_id       int auto_increment comment '参数主键'
        primary key,
    config_name     varchar(128)  default '' not null comment '配置名称',
    config_key      varchar(128)  default '' not null comment '配置键名',
    config_options  varchar(1024) default '' not null comment '可选的选项',
    config_value    varchar(256)  default '' not null comment '配置值',
    is_allow_change tinyint(1)               not null comment '是否允许修改',
    creator_id      bigint                   null comment '创建者ID',
    updater_id      bigint                   null comment '更新者ID',
    update_time     datetime                 null comment '更新时间',
    create_time     datetime                 null comment '创建时间',
    remark          varchar(128)             null comment '备注',
    deleted         tinyint(1)    default 0  not null comment '逻辑删除'
)
    comment '参数配置表';

create index config_key_idx
    on sys_config (config_key);

INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (1, '主框架页-默认皮肤样式名称', 'sys.index.skinName', '["skin-blue","skin-green","skin-purple","skin-red","skin-yellow"]', 'skin-blue', 1, null, null, '2022-08-28 22:12:19', '2022-05-21 08:30:55', '蓝色 skin-blue、绿色 skin-green、紫色 skin-purple、红色 skin-red、黄色 skin-yellow', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (2, '用户管理-账号初始密码', 'sys.user.initPassword', '', '12345678', 1, null, 1, '2025-02-17 16:50:59', '2022-05-21 08:30:55', '初始化密码 123456', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (3, '主框架页-侧边栏主题', 'sys.index.sideTheme', '["theme-dark","theme-light"]', 'theme-dark', 1, null, null, '2022-08-28 22:12:15', '2022-08-20 08:30:55', '深色主题theme-dark，浅色主题theme-light', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (4, '账号自助-验证码开关', 'sys.account.captchaOnOff', '["true","false"]', 'true', 1, null, 1, '2025-02-25 10:01:53', '2022-05-21 08:30:55', '是否开启验证码功能（true开启，false关闭）', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (5, '账号自助-是否开启用户注册功能', 'sys.account.registerUser', '["true","false"]', 'true', 0, null, 1, '2025-02-17 16:51:16', '2022-05-21 08:30:55', '是否开启注册用户功能（true开启，false关闭）', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (6, '系统配置-ICP备案', 'sys.config.icp', '', '暂未配置ICP备案信息', 1, null, 1, '2025-05-13 22:57:42', '2025-05-13 22:57:42', 'ICP备案号', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (7, '首页大屏-金额显示/隐藏设置', 'sys.config.display', '["true","false"]', 'true', 1, null, null, null, '2025-06-30 09:44:57', '首页金额默认显示/隐藏设置', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (8, '统计口径-转账不计入支出', 'fortune.include.excludeTransferFromExpense', '["true","false"]', 'true', 1, 1, 1, '2025-08-05 00:00:00', '2025-08-05 00:00:00', '统计模块口径说明：转账默认不计入支出', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (9, '统计口径-借贷不计入支出', 'fortune.include.excludeLoanFromExpense', '["true","false"]', 'true', 1, 1, 1, '2025-08-05 00:00:00', '2025-08-05 00:00:00', '统计模块口径说明：借贷默认不计入支出', 0);
INSERT INTO sys_config (config_id, config_name, config_key, config_options, config_value, is_allow_change, creator_id, updater_id, update_time, create_time, remark, deleted) VALUES (10, '统计口径-包含未确认账单', 'fortune.include.includeUnconfirmed', '["true","false"]', 'true', 1, 1, 1, '2025-08-05 00:00:00', '2025-08-05 00:00:00', '统计模块口径说明：默认包含未确认账单', 0);
create table if not exists sys_login_info
(
    info_id          bigint auto_increment comment '访问ID'
        primary key,
    username         varchar(50)   default '' not null comment '用户账号',
    ip_address       varchar(128)  default '' not null comment '登录IP地址',
    login_location   varchar(255)  default '' not null comment '登录地点',
    browser          varchar(50)   default '' not null comment '浏览器类型',
    operation_system varchar(50)   default '' not null comment '操作系统',
    status           smallint      default 0  not null comment '登录状态（1成功 0失败）',
    msg              varchar(1000) default '' not null comment '提示消息',
    login_time       datetime                 null comment '访问时间',
    deleted          tinyint(1)    default 0  not null comment '逻辑删除'
)
    comment '系统访问记录';

create table if not exists sys_menu
(
    menu_id     bigint auto_increment comment '菜单ID'
        primary key,
    menu_name   varchar(64)                not null comment '菜单名称',
    menu_type   smallint      default 0    not null comment '菜单的类型(1为普通菜单2为目录3为内嵌iFrame4为外链跳转)',
    router_name varchar(255)  default ''   not null comment '路由名称（需保持和前端对应的vue文件中的name保持一致defineOptions方法中设置的name）',
    parent_id   bigint        default 0    not null comment '父菜单ID',
    path        varchar(255)               null comment '组件路径（对应前端项目view文件夹中的路径）',
    is_button   tinyint(1)    default 0    not null comment '是否按钮',
    permission  varchar(128)               null comment '权限标识',
    meta_info   varchar(1024) default '{}' not null comment '路由元信息（前端根据这个信息进行逻辑处理）',
    status      smallint      default 0    not null comment '菜单状态（1启用 0停用）',
    remark      varchar(256)  default ''   null comment '备注',
    creator_id  bigint                     null comment '创建者ID',
    create_time datetime                   null comment '创建时间',
    updater_id  bigint                     null comment '更新者ID',
    update_time datetime                   null comment '更新时间',
    deleted     tinyint(1)    default 0    not null comment '逻辑删除'
)
    comment '菜单权限表';

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (1, '系统管理', 2, '', 0, '/system', 0, '', '{"title":"系统管理","icon":"ep:management","showLink":true,"showParent":true,"rank":3}', 1, '系统管理目录', 0, '2022-05-21 08:30:54', 1, '2025-02-16 22:42:29', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (2, '系统监控', 2, '', 0, '/monitor', 0, '', '{"title":"系统监控","icon":"ep:monitor","showLink":true,"showParent":true,"rank":5}', 1, '系统监控目录', 0, '2022-05-21 08:30:54', 1, '2025-02-16 22:42:22', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (3, '系统工具', 2, '', 0, '/tool', 0, '', '{"title":"系统工具","icon":"ep:tools","showLink":true,"showParent":true,"rank":4}', 1, '系统工具目录', 0, '2022-05-21 08:30:54', 1, '2025-02-16 22:42:26', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (5, '用户管理', 1, 'SystemUser', 1, '/system/user/index', 0, 'system:user:list', '{"title":"用户管理","icon":"ep:user-filled","showParent":true}', 1, '用户管理菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:16:13', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (6, '角色管理', 1, 'SystemRole', 1, '/system/role/index', 0, 'system:role:list', '{"title":"角色管理","icon":"ep:user","showParent":true}', 1, '角色管理菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:16:23', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (7, '菜单管理', 1, 'MenuManagement', 1, '/system/menu/index', 0, 'system:menu:list', '{"title":"菜单管理","icon":"ep:menu","showParent":true}', 1, '菜单管理菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:15:41', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (8, '官方网站', 4, 'https://www.fortuneboot.com', 0, '/external', 0, '', '{"title":"官方网站","icon":"fa:home","showLink":true,"showParent":true,"rank":1}', 1, '', 1, '2025-04-27 17:14:53', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (10, '参数设置', 1, 'Config', 1, '/system/config/index', 0, 'system:config:list', '{"title":"参数设置","icon":"ep:setting","showParent":true}', 1, '参数设置菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:15:03', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (11, '通知公告', 1, 'SystemNotice', 1, '/system/notice/index', 0, 'system:notice:list', '{"title":"通知公告","icon":"ep:notification","showParent":true}', 1, '通知公告菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:14:56', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (12, '日志管理', 1, 'LogManagement', 1, '/system/logd', 0, '', '{"title":"日志管理","icon":"ep:document","showParent":true}', 1, '日志管理菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:14:47', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (13, '在线用户', 1, 'OnlineUser', 2, '/system/monitor/onlineUser/index', 0, 'monitor:online:list', '{"title":"在线用户","icon":"fa-solid:users","showParent":true}', 1, '在线用户菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:13:13', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (14, '数据监控', 1, 'DataMonitor', 2, '/system/monitor/druid/index', 0, 'monitor:druid:list', '{"title":"数据监控","icon":"fa:database","showParent":true,"frameSrc":"/druid/login.html","isFrameSrcInternal":true}', 1, '数据监控菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:13:25', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (15, '服务监控', 1, 'ServerInfo', 2, '/system/monitor/server/index', 0, 'monitor:server:list', '{"title":"服务监控","icon":"fa:server","showParent":true}', 1, '服务监控菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:13:34', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (17, '系统接口', 1, 'SystemAPI', 3, '/tool/swagger/index', 0, 'tool:swagger:list', '{"title":"系统接口","icon":"ep:document-remove","showParent":true,"frameSrc":"/swagger-ui/index.html","isFrameSrcInternal":true}', 1, '系统接口菜单', 0, '2022-05-21 08:30:54', 1, '2023-08-14 23:14:01', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (18, '操作日志', 1, 'OperationLog', 12, '/system/log/operationLog/index', 0, 'monitor:operlog:list', '{"title":"操作日志"}', 1, '操作日志菜单', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (19, '登录日志', 1, 'LoginLog', 12, '/system/log/loginLog/index', 0, 'monitor:logininfor:list', '{"title":"登录日志"}', 1, '登录日志菜单', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (20, '用户查询', 0, ' ', 5, '', 1, 'system:user:query', '{"title":"用户查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (21, '用户新增', 0, ' ', 5, '', 1, 'system:user:add', '{"title":"用户新增"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (22, '用户修改', 0, ' ', 5, '', 1, 'system:user:edit', '{"title":"用户修改"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (23, '用户删除', 0, ' ', 5, '', 1, 'system:user:remove', '{"title":"用户删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (24, '用户导出', 0, ' ', 5, '', 1, 'system:user:export', '{"title":"用户导出"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (25, '用户导入', 0, ' ', 5, '', 1, 'system:user:import', '{"title":"用户导入"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (26, '重置密码', 0, ' ', 5, '', 1, 'system:user:resetPwd', '{"title":"重置密码"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (27, '角色查询', 0, ' ', 6, '', 1, 'system:role:query', '{"title":"角色查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (28, '角色新增', 0, ' ', 6, '', 1, 'system:role:add', '{"title":"角色新增"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (29, '角色修改', 0, ' ', 6, '', 1, 'system:role:edit', '{"title":"角色修改"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (30, '角色删除', 0, ' ', 6, '', 1, 'system:role:remove', '{"title":"角色删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (31, '角色导出', 0, ' ', 6, '', 1, 'system:role:export', '{"title":"角色导出"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (32, '菜单查询', 0, ' ', 7, '', 1, 'system:menu:query', '{"title":"菜单查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (33, '菜单新增', 0, ' ', 7, '', 1, 'system:menu:add', '{"title":"菜单新增"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (34, '菜单修改', 0, ' ', 7, '', 1, 'system:menu:edit', '{"title":"菜单修改"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (35, '菜单删除', 0, ' ', 7, '', 1, 'system:menu:remove', '{"title":"菜单删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (45, '参数查询', 0, ' ', 10, '', 1, 'system:config:query', '{"title":"参数查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (46, '参数新增', 0, ' ', 10, '', 1, 'system:config:add', '{"title":"参数新增"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (47, '参数修改', 0, ' ', 10, '', 1, 'system:config:edit', '{"title":"参数修改"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (48, '参数删除', 0, ' ', 10, '', 1, 'system:config:remove', '{"title":"参数删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (49, '参数导出', 0, ' ', 10, '', 1, 'system:config:export', '{"title":"参数导出"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (50, '公告查询', 0, ' ', 11, '', 1, 'system:notice:query', '{"title":"公告查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (51, '公告新增', 0, ' ', 11, '', 1, 'system:notice:add', '{"title":"公告新增"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (52, '公告修改', 0, ' ', 11, '', 1, 'system:notice:edit', '{"title":"公告修改"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (53, '公告删除', 0, ' ', 11, '', 1, 'system:notice:remove', '{"title":"公告删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (54, '操作查询', 0, ' ', 18, '', 1, 'monitor:operlog:query', '{"title":"操作查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (55, '操作删除', 0, ' ', 18, '', 1, 'monitor:operlog:remove', '{"title":"操作删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (56, '日志导出', 0, ' ', 18, '', 1, 'monitor:operlog:export', '{"title":"日志导出"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (57, '登录查询', 0, ' ', 19, '', 1, 'monitor:logininfor:query', '{"title":"登录查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (58, '登录删除', 0, ' ', 19, '', 1, 'monitor:logininfor:remove', '{"title":"登录删除"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (59, '日志导出', 0, ' ', 19, '', 1, 'monitor:logininfor:export', '{"title":"日志导出","rank":22}', 1, '', 0, '2022-05-21 08:30:54', 1, '2023-07-22 17:02:28', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (60, '在线查询', 0, ' ', 13, '', 1, 'monitor:online:query', '{"title":"在线查询"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (61, '批量强退', 0, ' ', 13, '', 1, 'monitor:online:batchLogout', '{"title":"批量强退"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (62, '单条强退', 0, ' ', 13, '', 1, 'monitor:online:forceLogout', '{"title":"单条强退"}', 1, '', 0, '2022-05-21 08:30:54', null, null, 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (66, '记账管理', 2, '', 0, '/fortune', 0, '', '{"title":"记账管理","icon":"fa:address-book","showLink":true,"showParent":true,"rank":6}', 1, '', 1, '2025-02-06 21:56:54', 1, '2025-02-22 17:28:55', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (67, '分组管理', 1, 'FortuneGroup', 66, '/fortune/group/index', 0, '', '{"title":"分组管理","icon":"fa:group","showLink":true,"showParent":true,"rank":1}', 1, '', 1, '2025-02-06 21:49:50', 1, '2025-04-12 19:47:40', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (68, '账本管理', 1, 'FortuneBook', 66, '/fortune/book/index', 0, '', '{"title":"账本管理","icon":"fa:book","showLink":true,"showParent":true,"rank":2}', 1, '', 1, '2025-02-06 21:00:26', 1, '2025-04-12 19:47:46', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (69, '周期记账', 1, 'FortuneRecurringBill', 66, '/fortune/recurring-bill/index', 0, '', '{"title":"周期记账","icon":"fa-solid:recycle","showLink":true,"showParent":true,"rank":10}', 1, '', 1, '2025-07-08 21:48:37', 1, '2025-07-08 21:48:37', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (80, '成员管理', 1, 'FortuneBookMember', 84, '/fortune/member/index', 0, '', '{"title":"成员管理","showLink":false,"showParent":true}', 1, '', 1, '2025-02-15 02:41:14', 1, '2025-02-22 17:09:19', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (81, '账户管理', 1, 'FortuneAccount', 66, '/fortune/account/index', 0, '', '{"title":"账户管理","icon":"fa:credit-card","showLink":true,"showParent":true,"rank":3}', 1, '', 1, '2025-02-07 15:46:23', 1, '2025-04-12 19:47:52', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (82, '账单管理', 1, 'FortuneBill', 66, '/fortune/bill/index', 0, '', '{"title":"账单管理","icon":"fa-solid:money-bill-alt","showLink":true,"showParent":true,"rank":4}', 1, '', 1, '2025-02-08 23:14:36', 1, '2025-04-12 19:47:58', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (83, '交易对象', 1, 'FortuneBookPayee', 84, '/fortune/payee/index', 0, '', '{"title":"交易对象","showLink":false,"showParent":true}', 1, '', 1, '2025-02-13 16:04:57', 1, '2025-02-22 17:09:26', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (84, '账本配置', 2, '', 66, '/fortune/book/config', 0, '', '{"title":"账本配置","showLink":true,"showParent":true,"rank":5}', 1, '', 1, '2025-02-13 16:06:27', 1, '2025-04-12 19:48:06', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (85, '标签管理', 1, 'FortuneBookTag', 84, '/fortune/tag/index', 0, '', '{"title":"标签管理","showLink":false,"showParent":true}', 1, '', 1, '2025-02-13 20:22:41', 1, '2025-02-22 17:09:22', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (86, '分类管理', 1, 'FortuneBookCategory', 84, '/fortune/category/index', 0, '', '{"title":"分类管理","showLink":false,"showParent":true}', 1, '', 1, '2025-02-15 02:41:14', 1, '2025-02-22 17:09:19', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (87, '回收站', 1, 'FortuneRecycleBin', 66, '/fortune/recycle-bin/index', 0, '', '{"title":"回收站","icon":"fa:recycle","showLink":true,"showParent":true,"rank":7}', 1, '', 1, '2025-02-16 16:50:46', 1, '2025-04-12 19:49:38', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (88, '归物', 1, 'FortuneGoodsKeeper', 66, '/fortune/goods-keeper/index', 0, '', '{"title":"归物","icon":"fa:dropbox","showLink":true,"showParent":true,"rank":6}', 1, '', 1, '2025-05-06 16:50:46', 1, '2025-05-06 19:49:38', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (89, '报表中心', 2, '', 0, '/report', 0, '', '{"title":"报表中心","icon":"fa:pie-chart","showLink":true,"showParent":true,"rank":7}', 1, '', 1, '2025-02-22 23:30:10', 1, '2025-02-22 23:30:52', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (90, '单据管理', 1, 'FortuneFinanceOrder', 66, '/fortune/finance-order/index', 0, '', '{"title":"单据管理","icon":"fa:first-order","showLink":true,"showParent":true,"rank":11}', 1, '', 1, '2025-10-07 16:40:44', 1, '2025-10-07 16:41:23', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (91, '收支报表', 1, 'FortuneStatisticsBill', 89, '/fortune/statistics/bill/index', 0, '', '{"title":"收支报表","icon":"fa:bar-chart","showLink":true,"showParent":true,"rank":1}', 1, '收支报表统计', 1, '2025-03-05 21:03:59', 1, '2025-08-05 00:00:00', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (92, '资产负债', 1, 'FortuneStatisticsAssetsLiabilities', 89, '/fortune/statistics/assets-liabilities/index', 0, '', '{"title":"资产负债","icon":"fa:balance-scale","showLink":true,"showParent":true,"rank":2}', 1, '资产负债统计', 1, '2025-03-06 17:50:41', 1, '2025-08-05 00:00:00', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (93, '借贷理财', 1, 'FortuneStatisticsLoanFinance', 89, '/fortune/statistics/loan-finance/index', 0, '', '{"title":"借贷理财","icon":"fa:handshake-o","showLink":true,"showParent":true,"rank":3}', 1, '借贷理财统计', 1, '2025-03-06 17:57:55', 1, '2025-08-05 00:00:00', 0);
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted) VALUES (97, '汇率中心', 1, 'FortuneCurrency', 66, '/fortune/currency/index', 0, '', '{"title":"汇率中心","icon":"fa:dollar","showLink":true,"showParent":true,"rank":7}', 1, '', 1, '2025-04-12 19:47:04', 1, '2025-04-12 19:50:31', 0);

create table if not exists sys_notice
(
    notice_id      int auto_increment comment '公告ID'
        primary key,
    notice_title   varchar(64)             not null comment '公告标题',
    notice_type    smallint                not null comment '公告类型（1通知 2公告）',
    notice_content text                    null comment '公告内容',
    status         smallint     default 0  not null comment '公告状态（1正常 0关闭）',
    creator_id     bigint                  not null comment '创建者ID',
    create_time    datetime                null comment '创建时间',
    updater_id     bigint                  null comment '更新者ID',
    update_time    datetime                null comment '更新时间',
    remark         varchar(255) default '' not null comment '备注',
    deleted        tinyint(1)   default 0  not null comment '逻辑删除'
)
    comment '通知公告表';

create table if not exists sys_operation_log
(
    operation_id      bigint auto_increment comment '日志主键'
        primary key,
    business_type     smallint      default 0  not null comment '业务类型（0其它 1新增 2修改 3删除）',
    request_method    smallint      default 0  not null comment '请求方式',
    request_module    varchar(64)   default '' not null comment '请求模块',
    request_url       varchar(256)  default '' not null comment '请求URL',
    called_method     varchar(128)  default '' not null comment '调用方法',
    operator_type     smallint      default 0  not null comment '操作类别（0其它 1后台用户 2手机端用户）',
    user_id           bigint        default 0  null comment '用户ID',
    username          varchar(32)   default '' null comment '操作人员',
    operator_ip       varchar(128)  default '' null comment '操作人员ip',
    operator_location varchar(256)  default '' null comment '操作地点',
    operation_param   varchar(2048) default '' null comment '请求参数',
    operation_result  varchar(2048) default '' null comment '返回参数',
    status            smallint      default 1  not null comment '操作状态（1正常 0异常）',
    error_stack       varchar(2048) default '' null comment '错误消息',
    operation_time    datetime                 not null comment '操作时间',
    deleted           tinyint(1)    default 0  not null comment '逻辑删除'
)
    comment '操作日志记录';

create table if not exists sys_role
(
    role_id        bigint auto_increment comment '角色ID'
        primary key,
    role_name      varchar(32)          not null comment '角色名称',
    role_key       varchar(128)         not null comment '角色权限字符串',
    role_sort      int                  not null comment '显示顺序',
    data_scope     smallint   default 1 null comment '数据范围（1：全部数据权限 2：自定数据权限 3: 本部门数据权限 4: 本部门及以下数据权限 5: 本人权限）',
    status         smallint             not null comment '角色状态（1正常 0停用）',
    allow_register tinyint(1) default 0 not null comment '允许注册',
    is_admin       tinyint(1) default 0 not null comment '是否为超级管理员',
    creator_id     bigint               null comment '创建者ID',
    create_time    datetime             null comment '创建时间',
    updater_id     bigint               null comment '更新者ID',
    update_time    datetime             null comment '更新时间',
    remark         varchar(512)         null comment '备注',
    deleted        tinyint(1) default 0 not null comment '删除标志（0代表存在 1代表删除）'
)
    comment '角色信息表';

INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope, status, allow_register, is_admin, creator_id, create_time, updater_id, update_time, remark, deleted) VALUES (1, '超级管理员', 'admin', 1, 1, 1, 0, 1, null, '2022-05-21 08:30:54', null, null, '超级管理员', 0);
INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope, status, allow_register, is_admin, creator_id, create_time, updater_id, update_time, remark, deleted) VALUES (2, '普通角色', 'common', 3, 5, 1, 1, 0, null, '2022-05-21 08:30:54', 7, '2025-03-06 18:37:48', '普通角色', 0);
INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope, status, allow_register, is_admin, creator_id, create_time, updater_id, update_time, remark, deleted) VALUES (3, '闲置角色', 'unused', 4, 5, 0, 0, 0, null, '2022-05-21 08:30:54', 1, '2025-02-22 17:11:36', '未使用的角色', 0);

create table if not exists sys_role_menu
(
    role_id bigint not null comment '角色ID',
    menu_id bigint not null comment '菜单ID',
    primary key (role_id, menu_id)
)
    comment '角色和菜单关联表';

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 66);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 67);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 68);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 69);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 80);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 81);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 82);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 83);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 84);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 85);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 86);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 87);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 88);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 89);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 90);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 91);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 92);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 93);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 97);
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (111, 1);

create table if not exists sys_user
(
    user_id      bigint auto_increment comment '用户ID'
        primary key,
    role_id      bigint                  null comment '角色id',
    username     varchar(64)             not null comment '用户账号',
    nickname     varchar(32)             not null comment '用户昵称',
    user_type    smallint     default 0  null comment '用户类型（00系统用户）',
    email        varchar(128) default '' null comment '用户邮箱',
    phone_number varchar(18)  default '' null comment '手机号码',
    sex          smallint     default 0  null comment '用户性别（0男 1女 2未知）',
    avatar       varchar(512) default '' null comment '头像地址',
    password     varchar(128) default '' not null comment '密码',
    status       smallint     default 0  not null comment '帐号状态（1正常 2停用 3冻结）',
    login_ip     varchar(128) default '' null comment '最后登录IP',
    login_date   datetime                null comment '最后登录时间',
    is_admin     tinyint(1)   default 0  not null comment '超级管理员标志（1是，0否）',
    source       int                     not null comment '来源',
    creator_id   bigint                  null comment '更新者ID',
    create_time  datetime                null comment '创建时间',
    updater_id   bigint                  null comment '更新者ID',
    update_time  datetime                null comment '更新时间',
    remark       varchar(512)            null comment '备注',
    deleted      tinyint(1)   default 0  not null comment '删除标志（0代表存在 1代表删除）'
)
    comment '用户信息表';

INSERT INTO sys_user (user_id, role_id, username, nickname, user_type, email, phone_number, sex, avatar, password, status, login_ip, login_date, is_admin, source, creator_id, create_time, updater_id, update_time, remark, deleted) VALUES (1, 1, 'admin', 'fortune', 0, 'fortuneboot1@gmail.com', '15888888883', 0, '/profile/avatar/20230725164110_blob_6b7a989b1cdd4dd396665d2cfd2addc5.png', '$2a$10$o55UFZAtyWnDpRV6dvQe8.c/MjlFacC49ASj2usNXm9BY74SYI/uG', 1, '0:0:0:0:0:0:0:1', '2025-03-06 20:17:33', 1, 0, null, '2022-05-21 08:30:54', 1, '2025-03-06 20:17:33', '管理员', 0);

create table if not exists sys_login_token
(
    id              bigint auto_increment comment '主键ID'
        primary key,
    token_key       varchar(255)    not null comment '令牌唯一标识（UUID）',
    login_user_json text            not null comment '登录用户信息（JSON序列化）',
    username        varchar(64)     null comment '用户名',
    user_id         bigint          null comment '用户ID',
    login_ip        varchar(128)    null comment '登录IP',
    expire_time     datetime        not null comment '过期时间',
    create_time     datetime        not null comment '创建时间',
    unique key uk_token_key (token_key),
    index idx_expire_time (expire_time),
    index idx_user_id (user_id)
) comment '登录令牌持久化表';

CREATE TABLE IF NOT EXISTS `fortune_bill_extra`
(
    `extra_id`     bigint(20)     NOT NULL AUTO_INCREMENT COMMENT '主键',
    `bill_id`      bigint(20)     NOT NULL COMMENT '关联账单ID',
    `extra_type`   tinyint(4)     NOT NULL COMMENT '附加类型：1-手续费，2-优惠',
    `amount`       decimal(15, 2) NOT NULL COMMENT '金额',
    `account_side` tinyint(4)     NOT NULL DEFAULT '1' COMMENT '账户方向：1-转出账户(from)，2-转入账户(to)',
    `category_id`  bigint(20)              DEFAULT NULL COMMENT '关联分类ID（可为空）',
    `remark`       varchar(255)            DEFAULT NULL COMMENT '备注',
    `creator_id`   bigint(20)              DEFAULT NULL COMMENT '创建者ID',
    `create_time`  datetime                DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updater_id`   bigint(20)              DEFAULT NULL COMMENT '更新者ID',
    `update_time`  datetime                DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`      tinyint(1)     NOT NULL DEFAULT '0' COMMENT '删除标志（0-存在 1-删除）',
    PRIMARY KEY (`extra_id`),
    KEY `idx_bill_deleted` (`bill_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账单附加费用表（手续费/优惠）';

ALTER TABLE `fortune_account`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '账户图标（Iconify 图标名，如 ep:wallet）' AFTER `account_name`;

ALTER TABLE `fortune_category`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '分类图标（Iconify 图标名，如 ep:menu）' AFTER `category_name`;

ALTER TABLE `fortune_tag`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '标签图标（Iconify 图标名，如 ep:collection-tag）' AFTER `tag_name`;

ALTER TABLE `fortune_member`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '成员图标（Iconify 图标名，如 ep:user）' AFTER `member_name`;

ALTER TABLE `fortune_payee`
    ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT '交易对象图标（Iconify 图标名，如 ep:shop）' AFTER `payee_name`;

ALTER TABLE `fortune_finance_order`
    ADD COLUMN `counterparty_id`       bigint         NULL COMMENT '交易对象id' AFTER `remark`,
    ADD COLUMN `counterparty_name`     varchar(64)    NULL COMMENT '交易对象名称快照' AFTER `counterparty_id`,
    ADD COLUMN `currency_code`         varchar(16)    NULL COMMENT '币种' AFTER `counterparty_name`,
    ADD COLUMN `due_date`              date           NULL COMMENT '到期日' AFTER `currency_code`,
    ADD COLUMN `adjusted_amount`       decimal(20, 4) DEFAULT 0.0000 NOT NULL COMMENT '差额结清累计金额' AFTER `due_date`,
    ADD COLUMN `version`               bigint         DEFAULT 0 NOT NULL COMMENT '乐观锁版本号' AFTER `adjusted_amount`,
    ADD COLUMN `reconciliation_status` varchar(24)    DEFAULT 'REVIEW_REQUIRED' NOT NULL COMMENT '核对状态' AFTER `version`,
    ADD COLUMN `reconciliation_note`   varchar(512)   NULL COMMENT '核对问题摘要' AFTER `reconciliation_status`;

CREATE INDEX `idx_finance_order_book_type_status`
    ON `fortune_finance_order` (`book_id`, `type`, `status`, `deleted`);

CREATE INDEX `idx_finance_order_book_due_date`
    ON `fortune_finance_order` (`book_id`, `due_date`, `deleted`);

ALTER TABLE `fortune_bill`
    MODIFY COLUMN `to_account_id` BIGINT NULL COMMENT '转账到的账户',
    ADD COLUMN `order_component`      varchar(16) NULL COMMENT '单据组件' AFTER `order_id`,
    ADD COLUMN `order_ledger_version` smallint    DEFAULT 0 NOT NULL COMMENT '单据账本版本' AFTER `order_component`;

CREATE INDEX `idx_fortune_bill_book_order_ledger`
    ON `fortune_bill` (`book_id`, `order_id`, `deleted`, `recycle_bin`, `confirm`);

CREATE TABLE IF NOT EXISTS `fortune_finance_order_request`
(
    `id`            bigint AUTO_INCREMENT COMMENT '主键' PRIMARY KEY,
    `book_id`       bigint       NOT NULL COMMENT '账本id',
    `request_id`    varchar(64)  NOT NULL COMMENT '请求幂等ID',
    `operation`     varchar(32)  NOT NULL COMMENT '操作类型',
    `request_hash`  varchar(64)  NOT NULL COMMENT '请求内容哈希',
    `creator_id`    bigint       NULL COMMENT '创建者ID',
    `response_json` text         NULL COMMENT '成功事务回执',
    `create_time`   datetime     NULL COMMENT '创建时间',
    CONSTRAINT `uk_finance_order_request` UNIQUE (`book_id`, `request_id`)
) COMMENT '单据幂等请求表';

CREATE TABLE IF NOT EXISTS `fortune_finance_order_audit`
(
    `id`          bigint AUTO_INCREMENT COMMENT '主键' PRIMARY KEY,
    `book_id`     bigint      NOT NULL COMMENT '账本id',
    `order_id`    bigint      NULL COMMENT '单据id',
    `bill_id`     bigint      NULL COMMENT '流水id',
    `request_id`  varchar(64) NULL COMMENT '请求幂等ID',
    `action`      varchar(32) NOT NULL COMMENT '操作动作',
    `before_json` text        NULL COMMENT '操作前快照',
    `after_json`  text        NULL COMMENT '操作后快照',
    `creator_id`  bigint      NULL COMMENT '操作者ID',
    `create_time` datetime    NULL COMMENT '创建时间'
) COMMENT '单据操作审计表';


CREATE TABLE IF NOT EXISTS `fortune_bill_extra_category_repair_audit`
(
    `repair_id`               bigint(20)  NOT NULL AUTO_INCREMENT COMMENT '主键',
    `migration_version`       varchar(32) NOT NULL COMMENT 'Flyway 修复版本',
    `extra_id`                bigint(20)  NOT NULL COMMENT '附加项ID',
    `bill_id`                 bigint(20)  NOT NULL COMMENT '账单ID',
    `bill_type`               tinyint(4)  NOT NULL COMMENT '账单类型',
    `previous_category_id`    bigint(20)           DEFAULT NULL COMMENT '修复前分类ID',
    `active_relation_count`   int(11)     NOT NULL COMMENT '有效分类关系行数',
    `distinct_category_count` int(11)     NOT NULL COMMENT '有效不同分类数',
    `candidate_category_id`   bigint(20)           DEFAULT NULL COMMENT '修复候选分类ID',
    `decision`                varchar(64) NOT NULL COMMENT '修复决策',
    `executed_by`             varchar(64) NOT NULL COMMENT '执行者',
    `snapshot_time`           datetime    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '快照时间',
    PRIMARY KEY (`repair_id`),
    UNIQUE KEY `uk_version_extra` (`migration_version`, `extra_id`),
    KEY `idx_extra` (`extra_id`),
    KEY `idx_decision` (`decision`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账单附加项分类修复审计表';

CREATE TABLE IF NOT EXISTS `fortune_migration_quarantine`
(
    `quarantine_id` BIGINT       NOT NULL AUTO_INCREMENT COMMENT '隔离记录主键',
    `source_table`  VARCHAR(64)  NOT NULL COMMENT '源表名（如 fortune_bill）',
    `record_pk`     BIGINT       NOT NULL COMMENT '源表主键ID',
    `book_id`       BIGINT       NULL COMMENT '归属账本ID（若有）',
    `column_name`   VARCHAR(64)  NOT NULL COMMENT '字段名（如 book_converted_amount / trade_time）',
    `raw_value`     VARCHAR(512) NULL COMMENT '隔离前原始值快照',
    `reason_code`   VARCHAR(64)  NOT NULL COMMENT '隔离原因码（MISSING_FX_RATE / UNPARSEABLE_DATETIME）',
    `resolved`      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否已修复解除（0未解决 1已解决）',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`quarantine_id`),
    UNIQUE KEY `uk_fortune_migration_quarantine_target` (`source_table`, `record_pk`, `column_name`, `reason_code`),
    KEY `idx_fortune_migration_quarantine_book_open` (`book_id`, `resolved`, `reason_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='M0-S5 升级迁移数据隔离表';

CREATE TABLE IF NOT EXISTS `fortune_bill_request`
(
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '幂等收据主键',
    `book_id`        BIGINT      NOT NULL COMMENT '账本ID',
    `user_id`        BIGINT      NOT NULL COMMENT '操作用户ID',
    `request_id`     VARCHAR(64) NOT NULL COMMENT '客户端请求幂等ID',
    `action_type`    VARCHAR(16) NOT NULL COMMENT '动作类型（ADD / MODIFY）',
    `payload_sha256` CHAR(64)    NOT NULL COMMENT 'data JSON 与有序附件复合 SHA-256 摘要',
    `bill_id`        BIGINT      NOT NULL COMMENT '关联账单流水ID',
    `created_at`     DATETIME    NOT NULL COMMENT '创建时间',
    `expires_at`     DATETIME    NOT NULL COMMENT '过期时间（+90 天）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_fortune_bill_request_key` (`book_id`, `user_id`, `request_id`),
    KEY `idx_fortune_bill_request_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='M0-S7 普通流水请求幂等收据表';

ALTER TABLE `fortune_bill`
    ADD COLUMN `goods_keeper_id` BIGINT NULL COMMENT '关联归物ID（仅普通收支流水可关联）' AFTER `order_ledger_version`,
    ADD COLUMN `deposit_id` BIGINT NULL COMMENT '关联存单ID' AFTER `goods_keeper_id`,
    ADD COLUMN `deposit_bill_role` VARCHAR(32) NULL COMMENT '存单派生流水角色（DepositBillRoleEnum）' AFTER `deposit_id`;

CREATE INDEX `idx_fortune_bill_book_keeper`
    ON `fortune_bill` (`book_id`, `goods_keeper_id`, `deleted`, `recycle_bin`, `confirm`);
CREATE INDEX `idx_fortune_bill_deposit` ON `fortune_bill` (`deposit_id`);
CREATE INDEX `idx_fortune_bill_book_deposit` ON `fortune_bill` (`book_id`, `deposit_id`, `deleted`);

CREATE TABLE IF NOT EXISTS `fortune_deposit`
(
    `deposit_id`               BIGINT AUTO_INCREMENT COMMENT '主键' PRIMARY KEY,
    `book_id`                  BIGINT                          NOT NULL COMMENT '账本ID',
    `group_id`                 BIGINT                          NOT NULL COMMENT '分组ID',
    `deposit_name`             VARCHAR(50)                     NULL COMMENT '存单名称',
    `request_id`               VARCHAR(64)                     NULL COMMENT '请求幂等ID',
    `request_hash`             VARCHAR(64)                     NULL COMMENT '请求载荷规范化SHA-256摘要',
    `account_id`               BIGINT                          NULL COMMENT '按(groupId, currencyCode)共享的固定存款托管总账账户ID',
    `bank_account_id`          BIGINT                          NULL COMMENT '关联活期储蓄卡账户ID',
    `payee_id`                 BIGINT                          NULL COMMENT '发卡机构/银行（复用交易对象ID）',
    `interest_category_id`     BIGINT                          NULL COMMENT '绑定利息收入分类ID（默认自动关联理财收益）',
    `funding_mode`             TINYINT        DEFAULT 1        NOT NULL COMMENT '入账方式：1=从储蓄卡划转新购 2=历史存量存单初始化补录',
    `day_count_type`           TINYINT        DEFAULT 1        NOT NULL COMMENT '计息基准：1=对年对月(30/360) 2=Actual/365 3=Actual/360',
    `principal`                DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本金',
    `annual_rate`              DECIMAL(8, 4)  DEFAULT 0.0000   NOT NULL COMMENT '年利率（百分数，支持4位小数）',
    `start_date`               DATE                            NULL COMMENT '起存日',
    `maturity_date`            DATE                            NULL COMMENT '到期日',
    `term_months`              INT                             NULL COMMENT '期限（月）',
    `interest_type`            TINYINT                         NULL COMMENT '付息方式：1=到期一次还本付息 2=按期付息到期还本',
    `pay_frequency`            TINYINT                         NULL COMMENT '付息频率：1=按月 2=按季 3=按半年 4=按年',
    `pay_day`                  TINYINT                         NULL COMMENT '付息日（1~31）',
    `status`                   TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=存续中 2=已到期结清 3=已提前支取',
    `installment_count`        INT            DEFAULT 0        NOT NULL COMMENT '总期数',
    `total_interest`           DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '计划全期总利息',
    `currency_code`            VARCHAR(16)                     NULL COMMENT '币种编码（跟随关联储蓄卡币种）',
    `principal_in_bill_id`     BIGINT                          NULL COMMENT '建单本金入账派生流水ID',
    `early_withdraw_date`      DATE                            NULL COMMENT '提前支取日',
    `early_withdraw_rate`      DECIMAL(8, 4)                   NULL COMMENT '提前支取活期年利率（百分数）',
    `early_interest`           DECIMAL(20, 4)                  NULL COMMENT '提前支取按活期重算应得利息',
    `recovered_interest`       DECIMAL(20, 4)                  NULL COMMENT '提前支取扣回已发利息金额',
    `early_principal_bill_id`  BIGINT                          NULL COMMENT '提前支取本金回卡流水ID',
    `early_interest_bill_id`   BIGINT                          NULL COMMENT '提前支取利息结算/冲回流水ID',
    `remark`                   VARCHAR(200)                    NULL COMMENT '备注',
    `creator_id`               BIGINT                          NULL COMMENT '创建者ID',
    `updater_id`               BIGINT                          NULL COMMENT '更新者ID',
    `update_time`              DATETIME                        NULL COMMENT '更新时间',
    `create_time`              DATETIME                        NULL COMMENT '创建时间',
    `deleted`                  TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX `idx_deposit_book_status` (`book_id`, `status`),
    INDEX `idx_deposit_group_status` (`group_id`, `status`),
    UNIQUE KEY `uk_deposit_request` (`book_id`, `request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='固定存款（存单）主表';

CREATE TABLE IF NOT EXISTS `fortune_deposit_installment`
(
    `installment_id`     BIGINT AUTO_INCREMENT COMMENT '主键' PRIMARY KEY,
    `deposit_id`         BIGINT                          NOT NULL COMMENT '存单ID',
    `book_id`            BIGINT                          NOT NULL COMMENT '账本ID',
    `seq`                INT                             NOT NULL COMMENT '期次序号（1..N）',
    `period_start`       DATE                            NULL COMMENT '计息区间起日',
    `due_date`           DATE                            NULL COMMENT '本期应付息/到期日',
    `days`               INT                             NULL COMMENT '本期自然天数',
    `interest_amount`    DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本期计划利息',
    `principal_amount`   DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '本期应还本金（仅最后一期>0）',
    `status`             TINYINT        DEFAULT 1        NOT NULL COMMENT '状态：1=待确认 2=已确认 3=已作废 4=既往已结',
    `confirm_date`       DATETIME                        NULL COMMENT '确认到账时间（秒级）',
    `interest_bill_id`   BIGINT                          NULL COMMENT '派生利息收入流水ID',
    `principal_bill_id`  BIGINT                          NULL COMMENT '派生到期还本转账流水ID',
    `creator_id`         BIGINT                          NULL COMMENT '创建者ID',
    `updater_id`         BIGINT                          NULL COMMENT '更新者ID',
    `update_time`        DATETIME                        NULL COMMENT '更新时间',
    `create_time`        DATETIME                        NULL COMMENT '创建时间',
    `deleted`            TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX `idx_deposit_installment_deposit_seq` (`deposit_id`, `seq`),
    INDEX `idx_deposit_installment_book_status_due` (`book_id`, `status`, `due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单分期付息计划表';

CREATE TABLE IF NOT EXISTS `fortune_deposit_extra`
(
    `extra_id`       BIGINT AUTO_INCREMENT COMMENT '主键' PRIMARY KEY,
    `deposit_id`     BIGINT                          NOT NULL COMMENT '存单ID',
    `book_id`        BIGINT                          NOT NULL COMMENT '账本ID',
    `amount`         DECIMAL(20, 4) DEFAULT 0.0000   NOT NULL COMMENT '额外利息金额',
    `received_date`  DATETIME                        NULL COMMENT '到账时间（秒级）',
    `account_id`     BIGINT                          NULL COMMENT '到账活期账户ID',
    `bill_id`        BIGINT                          NULL COMMENT '派生额外利息流水ID',
    `remark`         VARCHAR(200)                    NULL COMMENT '备注',
    `creator_id`     BIGINT                          NULL COMMENT '创建者ID',
    `updater_id`     BIGINT                          NULL COMMENT '更新者ID',
    `update_time`    DATETIME                        NULL COMMENT '更新时间',
    `create_time`    DATETIME                        NULL COMMENT '创建时间',
    `deleted`        TINYINT(1)     DEFAULT 0        NOT NULL COMMENT '逻辑删除',
    INDEX `idx_deposit_extra_deposit` (`deposit_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单额外利息/加息贴息表';

INSERT IGNORE INTO `sys_menu` (`menu_id`, `menu_name`, `menu_type`, `router_name`, `parent_id`, `path`, `is_button`,
                               `permission`, `meta_info`, `status`, `remark`, `creator_id`, `create_time`, `updater_id`,
                               `update_time`, `deleted`)
VALUES (98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
        '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}',
        1, '', 1, '2026-12-28 00:00:00', 1, '2026-12-28 00:00:00', 0),
       (99, '存单查询', 0, ' ', 98, '', 1, 'fortune:deposit:query', '{"title":"存单查询"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (100, '存单新增', 0, ' ', 98, '', 1, 'fortune:deposit:add', '{"title":"存单新增"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (101, '存单修改', 0, ' ', 98, '', 1, 'fortune:deposit:edit', '{"title":"存单修改"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (102, '存单作废', 0, ' ', 98, '', 1, 'fortune:deposit:remove', '{"title":"存单作废"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (103, '派息确认', 0, ' ', 98, '', 1, 'fortune:deposit:confirm', '{"title":"派息确认"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (104, '提前支取', 0, ' ', 98, '', 1, 'fortune:deposit:withdraw', '{"title":"提前支取"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0),
       (105, '存单导出', 0, ' ', 98, '', 1, 'fortune:deposit:export', '{"title":"存单导出"}',
        1, '', 1, '2026-12-29 00:00:00', 1, '2026-12-29 00:00:00', 0);

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
VALUES (1, 66), (1, 98), (1, 99), (1, 100), (1, 101), (1, 102), (1, 103), (1, 104), (1, 105),
       (2, 66), (2, 80), (2, 90), (2, 98), (2, 99), (2, 100), (2, 101), (2, 102), (2, 103), (2, 104), (2, 105);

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

ALTER TABLE fortune_bill
    ADD COLUMN refund_of_bill_id BIGINT DEFAULT NULL COMMENT '关联原支出单ID' AFTER deposit_bill_role,
    ADD COLUMN refunded_amount DECIMAL(18, 4) NOT NULL DEFAULT 0.0000 COMMENT '累计有效已退原币金额' AFTER refund_of_bill_id;

CREATE INDEX idx_fortune_bill_refund_of ON fortune_bill (book_id, refund_of_bill_id, recycle_bin, deleted);
