-- FortuneBoot V1.9.1 存单管理菜单（SQLite）
-- menu_id=98：取自当前 sys_menu 最大值 97 +1；parent_id=66 记账管理；
-- rank=8 排在回收站(7)与周期记账(10)之间。
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button,
                      permission, meta_info, status, remark, creator_id, create_time, updater_id,
                      update_time, deleted)
VALUES (98, '存单管理', 1, 'FortuneDeposit', 66, '/fortune/deposit/index', 0, '',
        '{"title":"存单管理","icon":"fa:money","showLink":true,"showParent":true,"rank":8}',
        1, '', 1, '2026-12-18 12:00:00', 1, '2026-12-18 12:00:00', 0);
