-- Add UNIQUE constraint to sys_menu.auth_code (button permission code).
--
-- MySQL allows multiple NULL values in a UNIQUE index, which matches our model:
-- - catalog/menu nodes: auth_code is NULL
-- - button nodes: auth_code is a non-empty unique string
--
-- This script is designed to be re-runnable and safe:
-- - It will NOT attempt to create the index if duplicates exist
-- - It will no-op if the index already exists

USE ehr;

-- Normalize blanks to NULL to avoid UNIQUE conflicts (blank auth_code has no meaning).
UPDATE sys_menu
SET auth_code = NULL
WHERE auth_code = '';

-- Print duplicates (should be empty result set).
SELECT auth_code, COUNT(*) AS cnt
FROM sys_menu
WHERE auth_code IS NOT NULL
GROUP BY auth_code
HAVING COUNT(*) > 1;

-- Only add the UNIQUE index when there are no duplicates.
SET @dup_cnt := (
  SELECT COUNT(1)
  FROM (
    SELECT auth_code
    FROM sys_menu
    WHERE auth_code IS NOT NULL
    GROUP BY auth_code
    HAVING COUNT(*) > 1
  ) t
);

SET @idx_exists := (
  SELECT COUNT(1)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_menu'
    AND INDEX_NAME = 'uk_sys_menu_auth_code'
);

SET @sql := IF(
  @dup_cnt > 0 OR @idx_exists > 0,
  'SELECT 1',
  'ALTER TABLE sys_menu ADD UNIQUE KEY uk_sys_menu_auth_code (auth_code)'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

