# E-HR Backend

## 运行要求

- JDK 17
- Maven 3.x
- MySQL 8.x

## 快速启动（直连 MySQL）

1) 首次初始化（只需要执行一次）

方式 A：使用 init profile（推荐，执行 `init-mysql.sql`：建库 + 建表 + 基础数据，不覆盖已有数据）

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

方式 B：手工执行 SQL

```bash
# 建库 + 建表 + 基础数据（不会覆盖已有数据）
mysql -uroot -p123456 < backend/src/main/resources/init-mysql.sql
```

2) 启动（日常开发/运行）

```bash
cd backend
mvn spring-boot:run
```

说明：

- 数据库连接在 `backend/src/main/resources/application.yml`，默认：`root/123456` + `ehr`。
- `mvn test` 使用 `test` profile（H2 内存库），不会依赖本机 MySQL。

```bash
cd backend
mvn test
```

启动后：

- 基础地址：`http://localhost:5320/api`
- 健康检查：`GET /api/actuator/health`

默认演示账号：

- username：`admin`
- password：`admin123`

## 生产首次初始化（bootstrap）

生产环境启用 `prod` + Flyway 只会负责建表/迁移；如果库里没有任何用户/角色/菜单数据，需要先执行一次 `bootstrap` 创建首个管理员与基础 RBAC（只在空库执行，执行后自动退出）。

前置：

- 先创建空数据库（例如 `ehr`），并确保账号具备 DDL 权限（Flyway 会建表，但不会自动建库）

```bash
export EHR_DB_URL='jdbc:mysql://<host>:3306/ehr?useSSL=true&serverTimezone=UTC&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=utf8'
export EHR_DB_USERNAME='...'
export EHR_DB_PASSWORD='...'
export EHR_JWT_SECRET='...至少 32 bytes...'
export EHR_BOOTSTRAP_ADMIN_PASSWORD='...'

cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=prod,bootstrap
```

如果 5320 端口已被占用（例如你正在运行 vben 的 `backend-mock`），可以临时改端口：

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.arguments="--server.port=8080"
```

## 其他说明

默认启动不会自动执行 `schema.sql`/`data-mysql.sql`（避免服务重启覆盖数据库中已有数据，例如菜单管理页面的改动）。

如果你要在新环境快速落库一次，可用 `init` profile：

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

## 接口说明（与前端 vben 对齐）

- `POST /auth/login` -> `{ code:0, data:{ accessToken } }`
- `POST /auth/refresh` -> `accessToken`（纯字符串，refresh token 通过 HttpOnly Cookie 传递）
- `POST /auth/logout` -> `{ code:0, data:true }`（清理 refresh cookie）
- `GET /user/info` -> `{ code:0, data:UserInfo }`（需要 `Authorization: Bearer <token>`）
- `GET /auth/codes` -> `{ code:0, data:string[] }`（需要登录）
- `GET /menu/all` -> `{ code:0, data:routeTree[] }`（需要登录，backend accessMode 用于左侧菜单/动态路由）
- `GET /system/user/list` -> `{ code:0, data:{ items, total } }`
- `GET /system/role/list` -> `{ code:0, data:{ items, total } }`
- `GET /system/menu/list` -> `{ code:0, data:menuTree[] }`

说明：

- `server.port=5320` + `context-path=/api` 是为了适配前端 `vite proxy` 的默认 mock 目标地址。
- 认证已迁移到 Spring Security 6：JWT access token + refresh token（HttpOnly Cookie + DB 持久化 + 旋转）。
- 生产环境务必替换 `ehr.security.jwt.secret`（建议用环境变量 `EHR_JWT_SECRET` 注入）。
