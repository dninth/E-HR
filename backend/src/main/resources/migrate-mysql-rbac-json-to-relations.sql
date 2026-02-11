-- Migrate legacy JSON-based RBAC into relation tables, and add immutable sys_role.code.
--
-- Background:
-- - Legacy user-role: sys_user.roles_json (JSON array; may store role ids or role names)
-- - Legacy role-menu: sys_role.permissions_json (JSON array of menu ids)
--
-- Target (production-style):
-- - sys_role.code (immutable, unique)
-- - sys_user_role (user-role many-to-many)
-- - sys_role_menu (role-menu many-to-many)
--
-- Requirements: MySQL 8.0+ (uses JSON_TABLE).
-- Safety: Designed to be re-runnable (CREATE TABLE IF NOT EXISTS + INSERT IGNORE).
--
-- NOTE: This script does NOT drop legacy columns. After migration, the application should
-- treat relation tables as the source of truth.

USE ehr;

-- Keep consistent with the project UTC convention (TIMESTAMP conversion + CURRENT_TIMESTAMP).
SET time_zone = '+00:00';

-- 0) Make legacy JSON columns nullable (if they exist and are NOT NULL).
--
-- Some early demo schemas used NOT NULL + no DEFAULT for these legacy columns.
-- Once the new app no longer writes them, INSERT/UPDATE may fail unless they are nullable.
--
-- This step is safe to re-run (it becomes a no-op when already nullable / not present).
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

-- 1) Ensure sys_role.code exists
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

-- Ensure unique index on code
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

-- 2) Create relation tables (if missing)
CREATE TABLE IF NOT EXISTS sys_user_role (
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, role_id),
  INDEX idx_sys_user_role_role_id (role_id)
);

CREATE TABLE IF NOT EXISTS sys_role_menu (
  role_id BIGINT NOT NULL,
  menu_id BIGINT NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (role_id, menu_id),
  INDEX idx_sys_role_menu_menu_id (menu_id)
);

-- 3) Backfill sys_role_menu from sys_role.permissions_json (if column exists)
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

-- 4) Backfill sys_user_role from sys_user.roles_json (if column exists)
-- Supports:
-- - role ids:   [1,2]
-- - role names: ["super","admin"]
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
