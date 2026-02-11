-- Add UNIQUE constraint to sys_menu.path (route path).
--
-- This script is designed to be re-runnable and safe:
-- - It will NOT attempt to create the index if duplicates exist
-- - It will no-op if the index already exists

USE ehr;

-- Print duplicates (should be empty result set).
SELECT path, COUNT(*) AS cnt
FROM sys_menu
GROUP BY path
HAVING COUNT(*) > 1;

-- Only add the UNIQUE index when there are no duplicates.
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

