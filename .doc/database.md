# 数据库（MySQL 8.x）说明

## 连接信息（当前开发默认）

后端默认配置（本地开发）：

- host：`localhost`
- port：`3306`
- database：`ehr`
- username：`root`
- password：`123456`

参考：`backend/src/main/resources/application.yml`

> 说明：这是联调用默认值，后续建议用环境变量或单独配置文件管理敏感信息。
>
> 时区约定：后端通过 JDBC 固定 `connectionTimeZone=UTC`，并启用 `forceConnectionTimeZoneToSession=true`（强制设置 MySQL session `time_zone` 为 UTC），同时统一以 UTC 写入 `create_time/update_time/expires_at` 等时间字段，避免部署到不同时区导致时间偏移。

## 初始化策略（非常重要）

当前目标是：

- **服务日常启动不初始化**（避免重启覆盖页面维护的数据）
- **首次初始化一键完成**（建库/建表/插入基础数据，不覆盖已有行）

### 首次初始化（推荐方式）

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

init profile 会执行：`backend/src/main/resources/init-mysql.sql`

该脚本是幂等的：

- `CREATE DATABASE IF NOT EXISTS ehr`
- `CREATE TABLE IF NOT EXISTS ...`
- `INSERT IGNORE ...`（已有数据不会被覆盖）

### 手工执行初始化（可选）

```bash
mysql -uroot -p123456 < backend/src/main/resources/init-mysql.sql
```

## 表结构与含义（当前）

### 1) sys_user（用户）

关键字段：

- `username`：登录名（唯一）
- `password`：密码（BCrypt，数据库不允许明文密码）
- `home_path`：登录后首页（默认 `/workspace`）
- `status`：1 启用 / 0 禁用

用户拥有的角色不再落在 `sys_user` 表中，而是通过关联表 `sys_user_role` 维护（生产推荐，支持角色名修改/角色重构）。

### 2) sys_role（角色）

关键字段：

- `code`：角色编码（唯一，**不可变**，用于鉴权/标识）
- `name`：角色名称（唯一，**允许修改**，用于展示）
- `status`：1 启用 / 0 禁用

> 角色-菜单关系由 `sys_role_menu` 关联表维护；历史库若存在 `permissions_json`，可用升级脚本迁移到关联表。

### 3) sys_user_role（用户-角色关联）

关键字段：

- `user_id`：用户 ID
- `role_id`：角色 ID

联合主键：`(user_id, role_id)`。

### 4) sys_menu（菜单/权限）

关键字段：

- `pid`：父节点 ID（NULL 为根节点）
- `type`：`catalog | menu | embedded | link | button`
- `path`：路由路径（menu/catalog 等使用，建议全局唯一；已加 UNIQUE 约束 `uk_sys_menu_path`）
- `component`：页面组件路径（type=menu 必填，详见 `.doc/frontend.md`）
- `auth_code`：按钮权限码（通常用于 type=button 节点，**不可编辑/不可变**；应保持全局唯一；如需调整请走 SQL 迁移/脚本化变更）
- `meta_json`：菜单元数据（如 title/icon/order 等）
- `status`：1 启用 / 0 禁用

### 5) sys_role_menu（角色-菜单关联）

关键字段：

- `role_id`：角色 ID
- `menu_id`：菜单 ID

联合主键：`(role_id, menu_id)`。

### 6) sys_refresh_token（refresh token 持久化）

用于生产式认证流程：refresh token 通过 HttpOnly Cookie 下发，但服务端需要可控地“吊销/旋转/过期”。

关键字段：

- `token_id`：refresh token 的定位 ID（cookie value 的第一段）
- `secret_hash`：refresh token secret 的哈希（cookie value 的第二段会用 BCrypt 校验，DB 不落明文）
- `user_id`：所属用户
- `expires_at`：过期时间
- `revoked_at`：吊销时间（非空表示已失效）
- `replaced_by`：旋转后的新 token_id（可选，用于审计/排查）

## 权限模型（当前实现）

### 菜单/路由（左侧菜单）

后端 `GET /api/menu/all` 的过滤逻辑：

1. 登录/刷新时，后端会根据当前用户的 `sys_user_role` + `sys_role_menu` 从数据库解析出菜单权限与按钮权限码，并写入 JWT authorities
2. `GET /api/menu/all` 根据 JWT authorities 中的 `menu:{path}` 过滤出可访问的菜单（并补齐父级目录节点）
3. 组装树返回给前端（vben backend accessMode 使用）

### 按钮权限码

后端 `GET /api/auth/codes`：

- 在登录/刷新时，会把当前用户的权限（来自 `sys_role_menu` + `sys_menu`）计算成 JWT authorities 下发
- `/api/auth/codes` 直接从 JWT authorities 里过滤出按钮权限码（`sys_menu.auth_code`，排除 `ROLE_*` 与 `menu:*`）
- 如果你在页面里调整了角色/菜单授权，下一次 refresh（或重新登录）后会生效

## 升级迁移（重要）

如果你之前的数据库版本仍使用 JSON 字段存储 RBAC 关系（`sys_user.roles_json`、`sys_role.permissions_json`），需要执行一次迁移把数据写入关联表（`sys_user_role`、`sys_role_menu`），并补齐 `sys_role.code`：

> 推荐：直接执行一次 init（`init-mysql.sql` / `init` profile）。当前 init 已内置 legacy 兼容（把旧列改为可空、补齐 `sys_role.code`、回填关联表、修复早期明文密码），且采用 `INSERT IGNORE` 不覆盖现有数据。
>
> 如果你只想做迁移，不想插入基础菜单/演示数据，则执行下面的迁移脚本。

```bash
mysql -uroot -p123456 < backend/src/main/resources/migrate-mysql-rbac-json-to-relations.sql
```

迁移说明：

- MySQL 8.0+ 才支持（脚本使用了 `JSON_TABLE`）
- 使用 `CREATE TABLE IF NOT EXISTS` + `INSERT IGNORE`，可重复执行且不会覆盖已有关系
- 不会删除旧字段；迁移完成后应用以关联表为准
- 脚本会将 legacy 列 `sys_user.roles_json`、`sys_role.permissions_json`（若存在且为 `NOT NULL`）改为可空，避免旧库约束导致新版本写入失败

如果你需要在已有库上补齐 `sys_menu.auth_code` 的唯一性约束（避免权限码重复），可执行：

```bash
mysql -uroot -p123456 < backend/src/main/resources/migrate-mysql-menu-auth-code-unique.sql
```

> 提示：脚本会先打印重复的 `auth_code`（如有），存在重复时不会创建 UNIQUE 索引，需要你先清理重复数据。

如果你需要在已有库上补齐 `sys_menu.path` 的唯一性约束（避免路由/菜单权限歧义），可执行：

```bash
mysql -uroot -p123456 < backend/src/main/resources/migrate-mysql-menu-path-unique.sql
```

> 提示：脚本会先打印重复的 `path`（如有），存在重复时不会创建 UNIQUE 索引，需要你先清理重复数据。

如果你曾使用更早的 demo 版本初始化过库，导致 `sys_user.password` 为明文（例如 `admin123/123456`），需要先执行一次迁移把明文更新为 BCrypt（否则新版后端会拒绝登录）：

```bash
mysql -uroot -p123456 < backend/src/main/resources/migrate-mysql-user-password-plaintext-to-bcrypt.sql
```

## 生产迁移（Flyway，推荐）

项目已集成 Flyway（脚本在 `backend/src/main/resources/db/migration/`），用于生产环境可追踪的 schema 版本化迁移。

约定：

- 默认开发环境 **禁用** Flyway（避免启动时自动改库）：`backend/src/main/resources/application.yml`
- 生产 profile **启用** Flyway：`backend/src/main/resources/application-prod.yml`

### 新库（推荐）

1) 手工创建数据库（示例）：

```sql
CREATE DATABASE ehr DEFAULT CHARACTER SET utf8mb4;
```

2) 配置生产环境变量（见 `.doc/README.md` 的 prod 示例），启动后端（prod profile）。

预期：Flyway 会自动执行 `V1__schema.sql` 创建表结构。

### 旧库接入 Flyway（baseline）

如果你的库是通过 `init-mysql.sql` 或历史手工方式创建的，直接启用 Flyway 可能会因为 “表已存在” 导致 `V1` 迁移失败。

推荐流程：

1) 先执行一次 init（幂等升级，尽量补齐新列/索引）：`mvn spring-boot:run -Dspring-boot.run.profiles=init`
2) 首次启用 Flyway 时，增加一次性 baseline 配置（示例）：

```properties
spring.flyway.enabled=true
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=1
```

3) 启动一次后端：Flyway 会创建 `flyway_schema_history` 并记录 baseline=1（表示 V1 已存在）
4) 之后移除 baseline-on-migrate，仅保留 `spring.flyway.enabled=true`（prod profile 已启用）

> 注意：baseline 前请确认旧库结构与当前 `V1__schema.sql` 一致（否则会把不一致“当成已迁移”，后续升级风险更高）。

## 种子数据（init 会插入）

init 会插入基础菜单与 demo 用户/角色（不覆盖已有记录）：

- Dashboard/Workspace
- System（Role/Menu/User）
- Profile（隐藏菜单）
- 角色：`super/admin/user`
- 用户：`admin/user`

SQL 参考：

- `backend/src/main/resources/init-mysql.sql`
- `backend/src/main/resources/data-mysql.sql`（作为额外参考/人工执行用，同样是 INSERT IGNORE）
