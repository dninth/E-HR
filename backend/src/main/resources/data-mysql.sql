-- MySQL demo data. Designed to be idempotent (safe to re-run).

-- 说明：
-- - 使用 INSERT IGNORE，避免重复执行时覆盖数据库中已有数据（例如通过页面维护的菜单/角色/用户）。
-- - 如需变更基础数据，请通过“菜单/角色/用户”页面维护，或单独编写迁移脚本。

-- Ensure this session uses UTC for CURRENT_TIMESTAMP / TIMESTAMP conversion.
SET time_zone = '+00:00';

INSERT IGNORE INTO sys_menu (id, pid, name, path, type, component, redirect, auth_code, meta_json, status, create_time, update_time)
VALUES
  (14, NULL, 'Dashboard', '/dashboard', 'catalog', NULL, '/workspace', NULL, '{"title":"page.dashboard.title","icon":"lucide:layout-dashboard","order":-1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (15, 14, 'Workspace', '/workspace', 'menu', '/dashboard/workspace/index', NULL, NULL, '{"title":"page.dashboard.workspace","icon":"carbon:workspace","order":1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (1, NULL, 'System', '/system', 'catalog', NULL, NULL, NULL, '{"title":"system.title","icon":"ion:settings-outline","order":9997}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (2, 1, 'SystemRole', '/system/role', 'menu', '/system/role/list', NULL, NULL, '{"title":"system.role.title","icon":"mdi:account-group","order":1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (3, 1, 'SystemMenu', '/system/menu', 'menu', '/system/menu/list', NULL, NULL, '{"title":"system.menu.title","icon":"mdi:menu","order":2}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (4, 1, 'SystemUser', '/system/user', 'menu', '/system/user/list', NULL, NULL, '{"title":"system.user.title","icon":"carbon:user","order":3}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (5, 4, 'SystemUserCreate', '/system/user:create', 'button', NULL, NULL, 'system:user:create', '{"title":"system.user.create","order":1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (6, 4, 'SystemUserEdit', '/system/user:edit', 'button', NULL, NULL, 'system:user:edit', '{"title":"system.user.edit","order":2}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (7, 4, 'SystemUserDelete', '/system/user:delete', 'button', NULL, NULL, 'system:user:delete', '{"title":"system.user.delete","order":3}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (8, 2, 'SystemRoleCreate', '/system/role:create', 'button', NULL, NULL, 'system:role:create', '{"title":"system.role.create","order":1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (9, 2, 'SystemRoleEdit', '/system/role:edit', 'button', NULL, NULL, 'system:role:edit', '{"title":"system.role.edit","order":2}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (10, 2, 'SystemRoleDelete', '/system/role:delete', 'button', NULL, NULL, 'system:role:delete', '{"title":"system.role.delete","order":3}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (11, 3, 'SystemMenuCreate', '/system/menu:create', 'button', NULL, NULL, 'system:menu:create', '{"title":"system.menu.create","order":1}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (12, 3, 'SystemMenuEdit', '/system/menu:edit', 'button', NULL, NULL, 'system:menu:edit', '{"title":"system.menu.edit","order":2}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (13, 3, 'SystemMenuDelete', '/system/menu:delete', 'button', NULL, NULL, 'system:menu:delete', '{"title":"system.menu.delete","order":3}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (16, NULL, 'Profile', '/profile', 'menu', '/_core/profile/index', NULL, NULL, '{"title":"page.auth.profile","icon":"lucide:user","hideInMenu":true}', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT IGNORE INTO sys_role (id, code, name, remark, status, create_time, update_time)
VALUES
  (1, 'super', 'super', 'Super role (demo)', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (2, 'admin', 'admin', 'Admin role (demo)', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  (3, 'user', 'user', 'User role (demo)', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT IGNORE INTO sys_user (id, username, password, real_name, email, avatar, home_path, remark, status, create_time, update_time)
VALUES
  -- password: admin123 (BCrypt)
  (1, 'admin', '$2a$10$vKC0V8OXwXRmiIiRCMiM9OysKc9RAQFPlK4wyV1SpLJDNiHBfwHOq', 'Super Admin', 'admin@example.com', '', '/workspace', 'demo user', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  -- password: 123456 (BCrypt)
  (2, 'user', '$2a$10$v2f5bOK77T6LBBcYGrn2s.fvhK/l6fyQsJh7xa9ls.MhC.BWar9KW', 'Normal User', 'user@example.com', '', '/workspace', 'demo user', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT IGNORE INTO sys_user_role (user_id, role_id, create_time)
VALUES
  (1, 1, CURRENT_TIMESTAMP),
  (2, 3, CURRENT_TIMESTAMP);

INSERT IGNORE INTO sys_role_menu (role_id, menu_id, create_time)
VALUES
  -- super
  (1, 1, CURRENT_TIMESTAMP),
  (1, 2, CURRENT_TIMESTAMP),
  (1, 3, CURRENT_TIMESTAMP),
  (1, 4, CURRENT_TIMESTAMP),
  (1, 5, CURRENT_TIMESTAMP),
  (1, 6, CURRENT_TIMESTAMP),
  (1, 7, CURRENT_TIMESTAMP),
  (1, 8, CURRENT_TIMESTAMP),
  (1, 9, CURRENT_TIMESTAMP),
  (1, 10, CURRENT_TIMESTAMP),
  (1, 11, CURRENT_TIMESTAMP),
  (1, 12, CURRENT_TIMESTAMP),
  (1, 13, CURRENT_TIMESTAMP),
  (1, 14, CURRENT_TIMESTAMP),
  (1, 15, CURRENT_TIMESTAMP),
  (1, 16, CURRENT_TIMESTAMP),
  -- admin
  (2, 1, CURRENT_TIMESTAMP),
  (2, 2, CURRENT_TIMESTAMP),
  (2, 3, CURRENT_TIMESTAMP),
  (2, 4, CURRENT_TIMESTAMP),
  (2, 5, CURRENT_TIMESTAMP),
  (2, 6, CURRENT_TIMESTAMP),
  (2, 7, CURRENT_TIMESTAMP),
  (2, 14, CURRENT_TIMESTAMP),
  (2, 15, CURRENT_TIMESTAMP),
  (2, 16, CURRENT_TIMESTAMP),
  -- user
  (3, 14, CURRENT_TIMESTAMP),
  (3, 15, CURRENT_TIMESTAMP),
  (3, 16, CURRENT_TIMESTAMP);
