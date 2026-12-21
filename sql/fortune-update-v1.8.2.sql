-- FortuneBoot v1.8.2 更新脚本：补齐普通角色（role_id = 2）“单据管理(90)”与“成员管理(80)”菜单路由授权
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT 2, m.menu_id
FROM sys_menu m
WHERE m.menu_id IN (80, 90)
  AND m.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.role_id = 2 AND r.deleted = 0);
