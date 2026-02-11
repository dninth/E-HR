# E-HR 项目文档索引

本目录用于沉淀当前 **前端（vben）+ 后端（Spring Boot 3.x）+ MySQL** 的实际运行状态与约定，便于后续扩展与协作。

## 快速入口

- 架构与目录结构：`./architecture.md`
- 前端（vben/web-ele）：`./frontend.md`
- 后端（Spring Boot + MyBatis）：`./backend.md`
- 数据库（MySQL 8.x）：`./database.md`
- 联调验证/排查清单：`./integration.md`
- 问题清单与修复计划（CSV）：`./plan.csv`

## 一键理解当前联调链路

**目标**：前端所有接口走后端，后端所有数据从 MySQL 读取；左侧菜单由后端动态下发。

- 前端 Dev Server：`http://localhost:5777`
- 后端 Base URL：`http://localhost:5320/api`
- 前端通过 Vite Proxy 把 `/api/*` 代理到后端（避免 CORS）
- 左侧菜单/动态路由：`GET /api/menu/all`（需要登录）
- 按钮权限码：`GET /api/auth/codes`（需要登录）
- 认证：JWT access token（默认 `15m`）+ refresh token Cookie（默认 `7d`）
  - access token 过期：前端自动调用 `POST /api/auth/refresh`
  - refresh token 过期：返回 `401`，前端要求重新登录

## 运行方式（本机开发）

### 1) 首次初始化（只需要一次）

init 会自动 **建库（ehr）+ 建表 + 插入基础数据（不会覆盖已有行）**，执行完成后自动退出。

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

### 2) 启动后端（日常运行）

默认启动 **不会** 自动初始化数据库，避免服务重启覆盖页面维护的数据。

```bash
cd backend
mvn spring-boot:run
```

### 3) 启动前端（web-ele）

```bash
cd frontend
pnpm -F @vben/web-ele dev
```

### 4) 默认账号

（由 init 插入，若你在 DB 里改过则以 DB 为准）

- `admin / admin123`（roleId: `1`，roleCode: `super`）
- `user / 123456`（roleId: `3`，roleCode: `user`）

说明：

- 角色关系由 `sys_user_role` 维护
- JWT / `GET /api/user/info` 的 `roles` 使用 `sys_role.code`（不可变）；列表/表单展示用 `sys_role.name`（可改）
- `sys_user.password` 采用 BCrypt 存储（数据库不允许明文密码）。

## 生产 profile（示例）

生产环境推荐启用 `prod` profile，敏感配置仅从环境变量注入（避免写入仓库/镜像）：

```bash
export EHR_DB_URL='jdbc:mysql://<host>:3306/ehr?useSSL=true&serverTimezone=UTC&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=utf8'
export EHR_DB_USERNAME='...'
export EHR_DB_PASSWORD='...'
export EHR_JWT_SECRET='...至少 32 bytes...'

cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=prod
```

## 生产首次初始化（bootstrap，推荐）

`prod` + Flyway 只会负责建表/迁移；**如果库里没有任何用户/角色/菜单数据**，系统会出现“无法登录/无初始管理员”的问题。

推荐在**空库**上执行一次 `bootstrap`：

- 前置：先创建空数据库（例如 `ehr`），并确保账号具备 DDL 权限（`bootstrap` 会通过 Flyway 建表）
- 安全保护：仅当 `sys_user/sys_role/sys_menu/sys_user_role/sys_role_menu` 都为 0 行时才会写入（否则自动跳过）

```bash
export EHR_DB_URL='jdbc:mysql://<host>:3306/ehr?useSSL=true&serverTimezone=UTC&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=utf8'
export EHR_DB_USERNAME='...'
export EHR_DB_PASSWORD='...'
export EHR_JWT_SECRET='...至少 32 bytes...'

# 必填：首个管理员密码（将 BCrypt 后落库）
export EHR_BOOTSTRAP_ADMIN_PASSWORD='...'
# 可选：默认 admin
export EHR_BOOTSTRAP_ADMIN_USERNAME='admin'

cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=prod,bootstrap
```

说明：

- `bootstrap` 只在**空库**执行；检测到库里已有数据会自动跳过（安全保护）。
- `bootstrap` 会执行完自动退出；之后用 `prod` 正常启动服务即可。
- 不要在生产环境使用 `init` profile（它用于本机快速演示数据初始化）。

## 常见排查

- 前端登录后没有菜单：
  - 确认前端 `accessMode=backend`：`frontend/apps/web-ele/src/preferences.ts`
  - 确认后端能访问：`GET http://localhost:5320/api/actuator/health`
  - 确认数据库有基础菜单：表 `sys_menu` 至少包含 `Dashboard/Workspace/Profile`
- 后端报 “Table doesn't exist”：
  - 说明还没执行初始化：按本文 “首次初始化” 执行 `init` profile
