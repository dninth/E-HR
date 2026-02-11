# 后端（Spring Boot + MyBatis）说明

## 项目位置与启动命令

- 代码位置：`backend/`
- 运行环境：JDK 17 + Maven 3.x + MySQL 8.x

### 首次初始化（自动建库/建表/基础数据）

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

init 的特点：

- 连接到 `jdbc:mysql://localhost:3306/`（不指定库）
- 执行 `init-mysql.sql`（`CREATE DATABASE IF NOT EXISTS` + `CREATE TABLE IF NOT EXISTS` + `INSERT IGNORE`）
- `web-application-type=none`，执行完自动退出

### 日常启动（不初始化）

```bash
cd backend
mvn spring-boot:run
```

默认配置：

- 端口：`5320`
- context-path：`/api`
- Base URL：`http://localhost:5320/api`

## 配置文件与 profiles

- 默认：`backend/src/main/resources/application.yml`
  - 数据源：`jdbc:mysql://localhost:3306/ehr`（连接/会话时区固定 UTC：`connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`）
  - `spring.sql.init.mode=never`（不会自动初始化）
- init：`backend/src/main/resources/application-init.yml`
  - 数据源：`jdbc:mysql://localhost:3306/`（server-level）
  - `spring.sql.init.schema-locations=classpath:init-mysql.sql`
  - `spring.main.web-application-type=none`
- prod：`backend/src/main/resources/application-prod.yml`
  - 敏感配置（DB/JWT secret）**仅**从环境变量注入
  - 启用 Flyway（生产迁移）：`spring.flyway.enabled=true`
- bootstrap：`backend/src/main/resources/application-bootstrap.yml`
  - `spring.main.web-application-type=none`：一次性执行 bootstrap 后退出
  - 启用 Flyway（确保新库能自动建表）
  - 仅在**空库**上写入基础 RBAC（菜单/角色/关联）并创建首个管理员（密码必须由环境变量提供，BCrypt 落库）
  - 实现：`backend/src/main/java/com/ehr/bootstrap/BootstrapRunner.java`
- test：`backend/src/main/resources/application-test.yml`
  - H2 内存库（用于 `mvn test`）

## 认证与鉴权（当前实现）

### 认证：Spring Security + JWT + Refresh Token

- 登录：`POST /api/auth/login` -> 返回 `{ accessToken }`，并下发 refresh token Cookie（HttpOnly）
- access token：JWT（`Authorization: Bearer <token>`）
- refresh token：HttpOnly Cookie（默认 `ehr_refresh_token`），服务端落库 `sys_refresh_token`
- refresh 旋转：每次 `POST /api/auth/refresh` 都会生成新的 refresh token 并吊销旧 token
- 过期清理：定时删除 `sys_refresh_token.expires_at < now` 的行，避免长期运行表膨胀（默认 5 分钟后启动，每小时执行一次，可配置）
- 密码存储：BCrypt（数据库不允许明文密码）
- 超时语义：
  - access token 过期：接口返回 401，前端自动调用 `/auth/refresh` 获取新 token
  - refresh token 过期/吊销：`/auth/refresh` 返回 401，前端退出并要求重新登录
- 错误响应形态：除 `/auth/refresh` 成功返回纯字符串外，其它接口（含 401/403）统一 `ApiResponse{code,data,message}`（HTTP status 保持一致）
- 时间字段：后端统一返回 `YYYY-MM-DD HH:mm:ss`（按 JVM 默认时区展示；数据库以 UTC 存储/读取，后端在输出时做时区转换）

实现位置：

- Spring Security：`backend/src/main/java/com/ehr/security/SecurityConfig.java`
- JWT 编解码：`backend/src/main/java/com/ehr/security/JwtConfig.java`
- JWT 签发：`backend/src/main/java/com/ehr/security/JwtTokenService.java`
- refresh token：`backend/src/main/java/com/ehr/security/RefreshTokenService.java`
- refresh token 持久化：`backend/src/main/java/com/ehr/mapper/SysRefreshTokenMapper.java`
- refresh token 清理任务：`backend/src/main/java/com/ehr/security/RefreshTokenCleanupJob.java`
- 定时任务开关：`backend/src/main/java/com/ehr/config/SchedulingConfig.java`

配置位置：

- `backend/src/main/resources/application.yml`：`ehr.security.jwt.*`、`ehr.security.refresh.*`
- 可选：refresh token 清理频率（毫秒）
  - `ehr.security.refresh.cleanup.initial-delay-ms`（默认 `300000` = 5 分钟）
  - `ehr.security.refresh.cleanup.fixed-delay-ms`（默认 `3600000` = 1 小时）

### 接口保护范围

除白名单外，默认都需要登录（否则 401）：

- 白名单：`/auth/login`、`/auth/refresh`、`/auth/logout`、`/actuator/health` 等
- 参考：`backend/src/main/java/com/ehr/security/SecurityConfig.java`

### 鉴权（RBAC）

当前采用“菜单权限 + 按钮权限码”的方式对齐 vben：

- 菜单可见性：由 `sys_role_menu`（menuIds）决定
- 按钮权限：由 `sys_menu.auth_code` 决定
- `sys_menu.auth_code`：**不可编辑/不可变**（仅用于展示与鉴权）；后台接口禁止修改，避免误改导致鉴权失效（如需调整请走 SQL 迁移/脚本化变更）。
- 用户拥有的角色：由 `sys_user_role` 维护（多对多）
- 角色编码：`sys_role.code`（唯一、不可变；`name` 可改）
- authorities 生成规则（登录/刷新时从 DB 计算，并写入 JWT）：
  - 角色：`ROLE_{roleCode}`
  - 菜单可见：`menu:{path}`（例如 `menu:/system/user`）
  - 按钮权限：`sys_menu.auth_code`（例如 `system:user:create`）
- 统一注解 + 拦截器（后续新增接口直接复用）：
  - 注解：`backend/src/main/java/com/ehr/security/RequireAuthorities.java`
  - 拦截器：`backend/src/main/java/com/ehr/security/RbacInterceptor.java`
  - 注册：`backend/src/main/java/com/ehr/security/WebMvcConfig.java`
  - authorities 解析：`backend/src/main/java/com/ehr/security/UserAuthorityService.java`

> 说明：`GET /api/auth/codes` 直接从 JWT authorities 里过滤得到按钮权限码（剔除 `ROLE_*` 与 `menu:*`），保证 UI 与后端鉴权一致。

## 菜单/权限与 vben 对接（重点）

### 1) 动态菜单/路由

- `GET /api/menu/all`
  - 按 JWT authorities 中的 `menu:{path}` 过滤菜单（并补齐父级目录节点）
  - 返回 vben 需要的路由树（不含 button）
  - component 必须符合前端约定（见 `.doc/frontend.md`）

实现位置：

- `backend/src/main/java/com/ehr/controller/MenuController.java`

### 2) 按钮权限码

- `GET /api/auth/codes`
  - 按用户角色 -> 菜单权限 -> 过滤出允许的 `sys_menu.auth_code`

实现位置：

- `backend/src/main/java/com/ehr/controller/AuthController.java`
- `backend/src/main/java/com/ehr/security/UserAuthorityService.java`
- `backend/src/main/java/com/ehr/service/SysPermissionService.java`

## 系统管理接口（已落库）

（均需要登录）

- 用户：
  - `GET /api/system/user/list`
  - `POST /api/system/user`
  - `PUT /api/system/user/{id}`
  - `DELETE /api/system/user/{id}`
- 角色：
  - `GET /api/system/role/list`
  - `POST /api/system/role`
  - `PUT /api/system/role/{id}`
  - `DELETE /api/system/role/{id}`
- 菜单：
  - `GET /api/system/menu/list`（返回含 button 的完整菜单树，用于菜单管理/角色授权树）
  - `POST /api/system/menu`
  - `PUT /api/system/menu/{id}`
  - `DELETE /api/system/menu/{id}`

控制器位置：

- `backend/src/main/java/com/ehr/controller/SystemUserController.java`
- `backend/src/main/java/com/ehr/controller/SystemRoleController.java`
- `backend/src/main/java/com/ehr/controller/SystemMenuController.java`

## 已知风险/后续建议

- **JWT secret**：必须在生产环境替换 `ehr.security.jwt.secret`（建议用环境变量注入，至少 32 bytes）。
- **refresh token 存储**：当前落库在 `sys_refresh_token`；如并发/吞吐更高，生产可迁移到 Redis（同时保留审计表）。
- **跨域部署**：若前后端不同域名，需要：
  - 前端请求设置 `withCredentials=true`（已在前端接口里处理）
  - 后端开启 CORS allow-credentials（配置 `ehr.web.cors.allowed-origins`），并配置 refresh cookie `SameSite=None` + `Secure=true`
- **反向代理/负载均衡**：如后端部署在 Nginx/Ingress/ELB 等后面，建议：
  - 确保代理**清洗并重写** `X-Forwarded-For` / `X-Real-IP`
  - 再开启 `ehr.web.request.trust-forwarded-headers=true`，让审计与防暴力限流基于真实客户端 IP
- **数据库迁移（Flyway）**：已集成 Flyway（默认 dev 禁用，prod profile 启用）；迁移脚本位置：`backend/src/main/resources/db/migration/`。旧库接入流程见 `.doc/database.md`。
