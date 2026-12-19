-- FortuneBoot v1.8.0 更新脚本：单据账本扩展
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
