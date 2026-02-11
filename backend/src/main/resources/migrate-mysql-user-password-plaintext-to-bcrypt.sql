-- One-off migration for very early demo databases where sys_user.password was stored as plaintext.
-- This project now requires BCrypt hashes in DB.
--
-- Safe to re-run: updates only happen when the current value matches the plaintext.

USE ehr;

-- admin / admin123
UPDATE sys_user
SET password = '$2a$10$vKC0V8OXwXRmiIiRCMiM9OysKc9RAQFPlK4wyV1SpLJDNiHBfwHOq'
WHERE username = 'admin' AND password = 'admin123';

-- user / 123456
UPDATE sys_user
SET password = '$2a$10$v2f5bOK77T6LBBcYGrn2s.fvhK/l6fyQsJh7xa9ls.MhC.BWar9KW'
WHERE username = 'user' AND password = '123456';

