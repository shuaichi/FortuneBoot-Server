-- FortuneBoot V1.9.1 存单管理前端菜单及默认角色授权（MySQL）
-- menu_id=98：承接当前 sys_menu 最大 ID 97（汇率中心）；parent_id=66（记账管理）；rank=8。
INSERT IGNORE INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                             permission, meta_info, status, remark, creator_id, create_time, updater_id,
                             update_time, deleted)
VALUES (98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
        '{"title":"存单管理","icon":"ri:safe-2-line","showLink":true,"showParent":true,"rank":8}',
        1, '', 1, '2026-12-28 00:00:00', 1, '2026-12-28 00:00:00', 0);

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, 98
FROM sys_role r
WHERE r.role_id IN (1, 2)
  AND r.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_menu m WHERE m.menu_id = 98 AND m.deleted = 0);
