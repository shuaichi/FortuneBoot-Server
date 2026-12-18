-- FortuneBoot v1.9.1 更新脚本（存单管理菜单 · MySQL）
-- 新增一条 sys_menu：记账管理(parent=66) 下的「存单管理」，指向 /fortune/deposit/index。
-- menu_id=98 取自当前最大值 97+1；Flyway 已自动执行则无需手动跑本脚本。

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
SELECT 98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
       '{"title":"存单管理","icon":"fa:money","showLink":true,"showParent":true,"rank":8}',
       1, '', 1, NOW(), 1, NOW(), 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 98);
