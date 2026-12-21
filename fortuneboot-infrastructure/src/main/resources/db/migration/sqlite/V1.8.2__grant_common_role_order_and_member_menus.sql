-- FortuneBoot V1.8.2 增量迁移（SQLite）：补齐普通角色（role_id = 2）在 V1.5.1 / V1.6.0 遗漏的“单据管理(90)”与“成员管理(80)”前端路由菜单授权
-- 【工程陷阱说明 / 防误报】：严禁回改已发布的 V1.5.1 / V1.6.0 脚本以免破坏存量实例 Flyway Checksum；使用 INSERT OR IGNORE + EXISTS 保证重放幂等与角色删除安全
INSERT OR IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT 2, m.menu_id
FROM sys_menu m
WHERE m.menu_id IN (80, 90)
  AND m.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.role_id = 2 AND r.deleted = 0);
