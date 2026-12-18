-- FortuneBoot v1.9.0 更新脚本（存单）
-- 新增存单主表、付息计划表、额外利息表，并为 fortune_bill 增加存单来源列。
-- 注意：Flyway 迁移按数据库类型拆分，MySQL 8 与 SQLite 请使用 fortuneboot-infrastructure/src/main/resources/db/migration 下对应脚本。
-- 本脚本为 MySQL 方言，可直接在已有库单独执行（幂等）。

-- ----------------------------
-- 1. 存单主表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `fortune_deposit`
(
    `deposit_id`          bigint(20)     NOT NULL AUTO_INCREMENT COMMENT '主键',
    `book_id`             bigint(20)     NOT NULL COMMENT '账本id',
    `group_id`            bigint(20)     NOT NULL COMMENT '分组id',
    `deposit_name`        varchar(50)             DEFAULT NULL COMMENT '存单名称',
    `request_id`          varchar(64)             DEFAULT NULL COMMENT '请求幂等ID',
    `account_id`          bigint(20)              DEFAULT NULL COMMENT '存单账户id',
    `bank_account_id`     bigint(20)              DEFAULT NULL COMMENT '银行卡账户id',
    `principal`           decimal(20, 4) NOT NULL DEFAULT '0.0000' COMMENT '本金',
    `annual_rate`         decimal(8, 4)  NOT NULL DEFAULT '0.0000' COMMENT '年利率（百分数）',
    `start_date`          date                    DEFAULT NULL COMMENT '起存日',
    `maturity_date`       date                    DEFAULT NULL COMMENT '到期日',
    `term_months`         int(11)                 DEFAULT NULL COMMENT '期限（月）',
    `interest_type`       tinyint(1)              DEFAULT NULL COMMENT '付息方式 1到期一次还本付息 2按期付息',
    `pay_frequency`       tinyint(1)              DEFAULT NULL COMMENT '付息频率 1按月 2按季 3按年',
    `pay_day`             tinyint(1)              DEFAULT NULL COMMENT '付息日 1~31',
    `status`              tinyint(1)     NOT NULL DEFAULT '1' COMMENT '状态 1存续中 2已到期结清 3已提前支取',
    `installment_count`   int(11)        NOT NULL DEFAULT '0' COMMENT '期数',
    `total_interest`      decimal(20, 4) NOT NULL DEFAULT '0.0000' COMMENT '全期总利息',
    `currency_code`       varchar(16)             DEFAULT NULL COMMENT '币种',
    `early_withdraw_date` date                    DEFAULT NULL COMMENT '提前支取日',
    `early_withdraw_rate` decimal(8, 4)           DEFAULT NULL COMMENT '提前支取活期年利率（百分数）',
    `early_interest`      decimal(20, 4)          DEFAULT NULL COMMENT '提前支取应得利息',
    `recovered_interest`  decimal(20, 4)          DEFAULT NULL COMMENT '提前支取冲回金额',
    `remark`              varchar(200)            DEFAULT NULL COMMENT '备注',
    `creator_id`          bigint(20)              DEFAULT NULL COMMENT '创建者ID',
    `updater_id`          bigint(20)              DEFAULT NULL COMMENT '更新者ID',
    `update_time`         datetime                DEFAULT NULL COMMENT '更新时间',
    `create_time`         datetime                DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `deleted`             tinyint(1)     NOT NULL DEFAULT '0' COMMENT '删除标志',
    PRIMARY KEY (`deposit_id`),
    KEY `idx_deposit_book_status` (`book_id`, `status`),
    UNIQUE KEY `uk_deposit_request` (`book_id`, `request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单主表';

-- ----------------------------
-- 2. 付息计划表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `fortune_deposit_installment`
(
    `installment_id`    bigint(20)     NOT NULL AUTO_INCREMENT COMMENT '主键',
    `deposit_id`        bigint(20)     NOT NULL COMMENT '存单id',
    `book_id`           bigint(20)     NOT NULL COMMENT '账本id',
    `seq`               int(11)        NOT NULL COMMENT '期次',
    `period_start`      date                    DEFAULT NULL COMMENT '计息区间起日',
    `due_date`          date                    DEFAULT NULL COMMENT '本期付息日',
    `days`              int(11)                 DEFAULT NULL COMMENT '本期天数',
    `interest_amount`   decimal(20, 4) NOT NULL DEFAULT '0.0000' COMMENT '本期利息',
    `principal_amount`  decimal(20, 4) NOT NULL DEFAULT '0.0000' COMMENT '本期本金（仅最后一期>0）',
    `status`            tinyint(1)     NOT NULL DEFAULT '1' COMMENT '状态 1待收 2已确认 3已作废',
    `confirm_date`      date                    DEFAULT NULL COMMENT '确认日',
    `interest_bill_id`  bigint(20)              DEFAULT NULL COMMENT '利息流水id',
    `principal_bill_id` bigint(20)              DEFAULT NULL COMMENT '本金流水id',
    `creator_id`        bigint(20)              DEFAULT NULL COMMENT '创建者ID',
    `updater_id`        bigint(20)              DEFAULT NULL COMMENT '更新者ID',
    `update_time`       datetime                DEFAULT NULL COMMENT '更新时间',
    `create_time`       datetime                DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `deleted`           tinyint(1)     NOT NULL DEFAULT '0' COMMENT '删除标志',
    PRIMARY KEY (`installment_id`),
    KEY `idx_deposit_installment_deposit_seq` (`deposit_id`, `seq`),
    KEY `idx_deposit_installment_status_due` (`status`, `due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单付息计划表';

-- ----------------------------
-- 3. 额外利息表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `fortune_deposit_extra`
(
    `extra_id`      bigint(20)     NOT NULL AUTO_INCREMENT COMMENT '主键',
    `deposit_id`    bigint(20)     NOT NULL COMMENT '存单id',
    `book_id`       bigint(20)     NOT NULL COMMENT '账本id',
    `amount`        decimal(20, 4) NOT NULL DEFAULT '0.0000' COMMENT '金额',
    `received_date` date                    DEFAULT NULL COMMENT '到账日',
    `account_id`    bigint(20)              DEFAULT NULL COMMENT '到账账户id',
    `bill_id`       bigint(20)              DEFAULT NULL COMMENT '流水id',
    `remark`        varchar(200)            DEFAULT NULL COMMENT '备注',
    `creator_id`    bigint(20)              DEFAULT NULL COMMENT '创建者ID',
    `updater_id`    bigint(20)              DEFAULT NULL COMMENT '更新者ID',
    `update_time`   datetime                DEFAULT NULL COMMENT '更新时间',
    `create_time`   datetime                DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `deleted`       tinyint(1)     NOT NULL DEFAULT '0' COMMENT '删除标志',
    PRIMARY KEY (`extra_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存单额外利息表';

-- ----------------------------
-- 4. fortune_bill 追加存单来源列 + 索引（幂等）
-- ----------------------------
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fortune_bill' AND COLUMN_NAME = 'deposit_id');
SET @ddl = IF(@col_exists = 0,
              'ALTER TABLE `fortune_bill` ADD COLUMN `deposit_id` bigint(20) DEFAULT NULL COMMENT ''存单id'' AFTER `order_id`',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fortune_bill' AND INDEX_NAME = 'idx_fortune_bill_deposit');
SET @ddl2 = IF(@idx_exists = 0,
               'CREATE INDEX `idx_fortune_bill_deposit` ON `fortune_bill` (`deposit_id`)',
               'SELECT 1');
PREPARE stmt2 FROM @ddl2;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;
