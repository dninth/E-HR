-- One-time migration for upgrading old databases.
--
-- Goal:
-- - Old format: sys_user.roles_json stores role names, e.g. ["super","admin"]
-- - New format: sys_user.roles_json stores role ids,   e.g. [1,2]
--
-- Notes:
-- - Only updates rows that look like a JSON string array (roles_json starts with ["...).
-- - Requires MySQL 8.0+ (uses JSON_TABLE).
-- - This migration is idempotent for already-migrated rows.

USE ehr;

-- Keep consistent with the project UTC convention (TIMESTAMP conversion + CURRENT_TIMESTAMP).
SET time_zone = '+00:00';

UPDATE sys_user u
JOIN (
  SELECT
    u.id AS user_id,
    JSON_ARRAYAGG(r.id) AS role_ids_json
  FROM sys_user u
  JOIN JSON_TABLE(
    CAST(u.roles_json AS JSON),
    '$[*]' COLUMNS (
      role_name VARCHAR(64) PATH '$'
    )
  ) jt
  JOIN sys_role r ON r.name = jt.role_name
  GROUP BY u.id
) x ON x.user_id = u.id
SET
  u.roles_json = x.role_ids_json,
  u.update_time = CURRENT_TIMESTAMP
WHERE u.roles_json LIKE '["%';
