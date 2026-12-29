UPDATE sys_menu
SET menu_type   = 1,
    is_button   = 0,
    router_name = 'FortuneDeposit',
    path        = '/fortune/deposit/index',
    parent_id   = (
        SELECT resolved_parent_id
        FROM (
            SELECT CASE
                       WHEN SUM(CASE WHEN p.menu_id = 66 THEN 1 ELSE 0 END) > 0 THEN 66
                       ELSE COALESCE(MIN(p.menu_id), 66)
                   END AS resolved_parent_id
            FROM sys_menu p
            WHERE p.deleted = 0
              AND p.is_button = 0
              AND (p.menu_name = '记账管理' OR p.path = '/fortune' OR p.path = 'fortune')
        ) AS tmp_parent
    ),
    meta_info   = CASE
                      WHEN meta_info IS NULL
                          OR TRIM(meta_info) = ''
                          OR TRIM(meta_info) = '{}'
                          OR meta_info LIKE '%"showLink":false%'
                          OR meta_info LIKE '%"showLink": false%'
                          THEN '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}'
                      ELSE meta_info
                  END,
    status      = 1
WHERE deleted = 0
  AND (router_name = 'FortuneDeposit'
       OR path = '/fortune/deposit/index'
       OR path = 'fortune/deposit/index');

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单管理',
       1,
       'FortuneDeposit',
       parent_dir.resolved_parent_id,
       '/fortune/deposit/index',
       0,
       '',
       '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 98 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 98
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT CASE
               WHEN SUM(CASE WHEN p.menu_id = 66 THEN 1 ELSE 0 END) > 0 THEN 66
               ELSE COALESCE(MIN(p.menu_id), 66)
           END AS resolved_parent_id
    FROM sys_menu p
    WHERE p.deleted = 0
      AND p.is_button = 0
      AND (p.menu_name = '记账管理' OR p.path = '/fortune' OR p.path = 'fortune')
) AS parent_dir
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu e
    WHERE e.deleted = 0
      AND (e.router_name = 'FortuneDeposit'
           OR e.path = '/fortune/deposit/index'
           OR e.path = 'fortune/deposit/index')
) AS existing_deposit
WHERE existing_deposit.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单查询',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:query',
       '{"title":"存单查询"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 99 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 99
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:query'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单新增',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:add',
       '{"title":"存单新增"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 100 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 100
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:add'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单修改',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:edit',
       '{"title":"存单修改"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 101 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 101
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:edit'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单作废',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:remove',
       '{"title":"存单作废"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 102 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 102
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:remove'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '派息确认',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:confirm',
       '{"title":"派息确认"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 103 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 103
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:confirm'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '提前支取',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:withdraw',
       '{"title":"提前支取"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 104 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 104
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:withdraw'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT alloc.next_menu_id,
       '存单导出',
       0,
       ' ',
       deposit_menu.deposit_menu_id,
       '',
       1,
       'fortune:deposit:export',
       '{"title":"存单导出"}',
       1,
       '',
       1,
       '2026-12-29 00:00:00',
       1,
       '2026-12-29 00:00:00',
       0
FROM (
    SELECT CASE
               WHEN SUM(CASE WHEN m0.menu_id = 105 THEN 1 ELSE 0 END) > 0
                   THEN COALESCE(MAX(m0.menu_id), 2000) + 1
               ELSE 105
           END AS next_menu_id
    FROM sys_menu m0
) AS alloc
CROSS JOIN (
    SELECT MIN(d.menu_id) AS deposit_menu_id
    FROM sys_menu d
    WHERE d.deleted = 0
      AND d.is_button = 0
      AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
) AS deposit_menu
CROSS JOIN (
    SELECT COUNT(1) AS cnt
    FROM sys_menu b
    WHERE b.deleted = 0
      AND b.permission = 'fortune:deposit:export'
) AS existing_btn
WHERE deposit_menu.deposit_menu_id IS NOT NULL
  AND existing_btn.cnt = 0;

INSERT OR IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT target_roles.role_id, target_menus.menu_id
FROM (
    SELECT r.role_id
    FROM sys_role r
    LEFT JOIN (
        SELECT DISTINCT rm_acc.role_id
        FROM sys_role_menu rm_acc
        INNER JOIN sys_menu m_acc ON m_acc.menu_id = rm_acc.menu_id
        WHERE m_acc.deleted = 0
          AND (m_acc.router_name = 'FortuneAccount'
               OR m_acc.path = '/fortune/account/index'
               OR m_acc.menu_name = '账户管理')
    ) AS acc_roles ON acc_roles.role_id = r.role_id
    WHERE r.deleted = 0
      AND (r.role_key IN ('admin', 'common')
           OR r.is_admin = 1
           OR r.role_id IN (1, 2)
           OR acc_roles.role_id IS NOT NULL)
) AS target_roles
CROSS JOIN (
    SELECT m.menu_id
    FROM sys_menu m
    WHERE m.deleted = 0
      AND (
          (m.is_button = 0 AND (m.router_name = 'FortuneDeposit' OR m.path = '/fortune/deposit/index'))
          OR (m.is_button = 1 AND m.permission IN (
              'fortune:deposit:query',
              'fortune:deposit:add',
              'fortune:deposit:edit',
              'fortune:deposit:remove',
              'fortune:deposit:confirm',
              'fortune:deposit:withdraw',
              'fortune:deposit:export'
          ))
          OR m.menu_id IN (
              SELECT d.parent_id
              FROM sys_menu d
              WHERE d.deleted = 0
                AND d.is_button = 0
                AND (d.router_name = 'FortuneDeposit' OR d.path = '/fortune/deposit/index')
          )
      )
) AS target_menus
LEFT JOIN (
    SELECT rm_exist.role_id, rm_exist.menu_id
    FROM sys_role_menu rm_exist
) AS existing_grants
    ON existing_grants.role_id = target_roles.role_id
   AND existing_grants.menu_id = target_menus.menu_id
WHERE existing_grants.role_id IS NULL;
