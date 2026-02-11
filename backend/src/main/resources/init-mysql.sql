-- One-time bootstrap for local dev (idempotent).
--
-- - Creates database if it doesn't exist
-- - Creates tables if they don't exist
-- - Inserts base demo data if it doesn't exist (will NOT overwrite existing rows)
--
-- NOTE: Requires the DB user to have CREATE DATABASE privilege (root is OK).

CREATE DATABASE IF NOT EXISTS ehr
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE ehr;

-- Ensure this session uses UTC for CURRENT_TIMESTAMP / TIMESTAMP conversion.
SET time_zone = '+00:00';

CREATE TABLE IF NOT EXISTS sys_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  password VARCHAR(255) NOT NULL,
  real_name VARCHAR(64) NOT NULL,
  email VARCHAR(128),
  avatar VARCHAR(255),
  home_path VARCHAR(128),
  remark VARCHAR(255),
  status TINYINT NOT NULL DEFAULT 1,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sys_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL UNIQUE,
  name VARCHAR(64) NOT NULL UNIQUE,
  remark VARCHAR(255),
  status TINYINT NOT NULL DEFAULT 1,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------------
-- Legacy schema compatibility (upgrade-in-place, safe to re-run)
--
-- Older demo schemas used:
-- - sys_user.roles_json (NOT NULL, no DEFAULT)
-- - sys_role.permissions_json (NOT NULL, no DEFAULT)
-- - sys_role without "code" column
--
-- The current application no longer writes legacy JSON columns, and relies on:
-- - sys_role.code (immutable)
-- - sys_user_role / sys_role_menu relation tables
--
-- This block makes legacy columns nullable (if they exist) and ensures sys_role.code exists.
-- ---------------------------------------------------------------------------

-- 0) Make legacy JSON columns nullable (if they exist and are NOT NULL).
SET @roles_col_type := (
  SELECT COLUMN_TYPE
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_user'
    AND COLUMN_NAME = 'roles_json'
);
SET @roles_is_nullable := (
  SELECT IS_NULLABLE
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_user'
    AND COLUMN_NAME = 'roles_json'
);
SET @sql := IF(
  @roles_col_type IS NULL OR @roles_is_nullable = 'YES',
  'SELECT 1',
  CONCAT('ALTER TABLE sys_user MODIFY COLUMN roles_json ', @roles_col_type, ' NULL')
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @perm_col_type := (
  SELECT COLUMN_TYPE
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_role'
    AND COLUMN_NAME = 'permissions_json'
);
SET @perm_is_nullable := (
  SELECT IS_NULLABLE
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_role'
    AND COLUMN_NAME = 'permissions_json'
);
SET @sql := IF(
  @perm_col_type IS NULL OR @perm_is_nullable = 'YES',
  'SELECT 1',
  CONCAT('ALTER TABLE sys_role MODIFY COLUMN permissions_json ', @perm_col_type, ' NULL')
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 1) Ensure sys_role.code exists (old schemas didn't have this column)
SET @col_exists := (
  SELECT COUNT(1)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_role'
    AND COLUMN_NAME = 'code'
);
SET @sql := IF(
  @col_exists = 0,
  'ALTER TABLE sys_role ADD COLUMN code VARCHAR(64) NOT NULL DEFAULT \"\" AFTER id',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Backfill role code from name if blank
UPDATE sys_role
SET code = name
WHERE code IS NULL OR code = '';

-- Ensure unique index on code (avoid depending on index naming)
SET @idx_exists := (
  SELECT COUNT(1)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_role'
    AND COLUMN_NAME = 'code'
    AND NON_UNIQUE = 0
);
SET @sql := IF(
  @idx_exists = 0,
  'ALTER TABLE sys_role ADD UNIQUE KEY uk_sys_role_code (code)',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- User-role relation (many-to-many)
CREATE TABLE IF NOT EXISTS sys_user_role (
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, role_id),
  INDEX idx_sys_user_role_role_id (role_id),
  CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user(id) ON DELETE CASCADE,
  CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS sys_menu (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  pid BIGINT,
  name VARCHAR(64) NOT NULL,
  path VARCHAR(255) NOT NULL,
  type VARCHAR(16) NOT NULL,
  component VARCHAR(255),
  redirect VARCHAR(255),
  auth_code VARCHAR(128),
  meta_json TEXT,
  status TINYINT NOT NULL DEFAULT 1,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Ensure unique index on auth_code (allows multiple NULLs).
SET @idx_exists := (
  SELECT COUNT(1)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_menu'
    AND INDEX_NAME = 'uk_sys_menu_auth_code'
);
SET @sql := IF(
  @idx_exists = 0,
  'ALTER TABLE sys_menu ADD UNIQUE KEY uk_sys_menu_auth_code (auth_code)',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Ensure unique index on path (route path; avoids router/permission ambiguity).
-- If duplicates exist, skip creating the UNIQUE index to keep init re-runnable.
SET @dup_cnt := (
  SELECT COUNT(1)
  FROM (
    SELECT path
    FROM sys_menu
    GROUP BY path
    HAVING COUNT(*) > 1
  ) t
);
SET @idx_exists := (
  SELECT COUNT(1)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_menu'
    AND INDEX_NAME = 'uk_sys_menu_path'
);
SET @sql := IF(
  @dup_cnt > 0 OR @idx_exists > 0,
  'SELECT 1',
  'ALTER TABLE sys_menu ADD UNIQUE KEY uk_sys_menu_path (path)'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Role-menu relation (many-to-many)
CREATE TABLE IF NOT EXISTS sys_role_menu (
  role_id BIGINT NOT NULL,
  menu_id BIGINT NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (role_id, menu_id),
  INDEX idx_sys_role_menu_menu_id (menu_id),
  CONSTRAINT fk_sys_role_menu_role FOREIGN KEY (role_id) REFERENCES sys_role(id) ON DELETE CASCADE,
  CONSTRAINT fk_sys_role_menu_menu FOREIGN KEY (menu_id) REFERENCES sys_menu(id) ON DELETE CASCADE
);

-- Refresh token store (for production-style auth flow)
CREATE TABLE IF NOT EXISTS sys_refresh_token (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  token_id VARCHAR(64) NOT NULL UNIQUE,
  user_id BIGINT NOT NULL,
  secret_hash VARCHAR(255) NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  revoked_at TIMESTAMP NULL,
  replaced_by VARCHAR(64) NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_sys_refresh_token_user_id (user_id),
  INDEX idx_sys_refresh_token_expires_at (expires_at)
);

-- Audit log (write operations)
CREATE TABLE IF NOT EXISTS sys_audit_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  action VARCHAR(128) NOT NULL,
  user_id BIGINT,
  username VARCHAR(64),
  request_method VARCHAR(16),
  request_path VARCHAR(255),
  ip VARCHAR(64),
  user_agent VARCHAR(255),
  success TINYINT NOT NULL,
  status_code INT,
  error_message VARCHAR(255),
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_sys_audit_log_action (action),
  INDEX idx_sys_audit_log_user_id (user_id),
  INDEX idx_sys_audit_log_create_time (create_time)
);

-- 2) Optional migration: backfill relation tables from legacy JSON columns (if they exist).
-- Only inserts valid foreign keys.
SET @perm_col_exists := (
  SELECT COUNT(1)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_role'
    AND COLUMN_NAME = 'permissions_json'
);
SET @sql := IF(
  @perm_col_exists = 0,
  'SELECT 1',
  'INSERT IGNORE INTO sys_role_menu (role_id, menu_id, create_time)
   SELECT r.id, m.id, CURRENT_TIMESTAMP
   FROM sys_role r
   JOIN JSON_TABLE(CAST(r.permissions_json AS JSON), ''$[*]'' COLUMNS(menu_id BIGINT PATH ''$'')) jt
   JOIN sys_menu m ON m.id = jt.menu_id
   WHERE r.permissions_json IS NOT NULL AND JSON_VALID(r.permissions_json)'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @roles_col_exists := (
  SELECT COUNT(1)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_user'
    AND COLUMN_NAME = 'roles_json'
);
SET @sql := IF(
  @roles_col_exists = 0,
  'SELECT 1',
  'INSERT IGNORE INTO sys_user_role (user_id, role_id, create_time)
   SELECT u.id, r.id, CURRENT_TIMESTAMP
   FROM sys_user u
   JOIN JSON_TABLE(CAST(u.roles_json AS JSON), ''$[*]'' COLUMNS(v VARCHAR(64) PATH ''$'')) jt
   JOIN sys_role r
     ON (jt.v REGEXP ''^[0-9]+$'' AND r.id = CAST(jt.v AS UNSIGNED))
     OR (NOT (jt.v REGEXP ''^[0-9]+$'') AND r.name = jt.v)
   WHERE u.roles_json IS NOT NULL AND JSON_VALID(u.roles_json)'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) One-off migration: early demo databases stored plaintext passwords.
-- Safe to re-run: updates only happen when the current value matches the plaintext.
UPDATE sys_user
SET password = '$2a$10$vKC0V8OXwXRmiIiRCMiM9OysKc9RAQFPlK4wyV1SpLJDNiHBfwHOq'
WHERE username = 'admin' AND password = 'admin123';

UPDATE sys_user
SET password = '$2a$10$v2f5bOK77T6LBBcYGrn2s.fvhK/l6fyQsJh7xa9ls.MhC.BWar9KW'
WHERE username = 'user' AND password = '123456';

-- Base demo data (INSERT IGNORE = don't overwrite).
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

-- Seed relations (INSERT IGNORE = don't overwrite).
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
