# 联调验证与排查清单

本文用于快速验证“前端 -> 后端 -> MySQL”链路是否通，并给出常用排查手段。

## 0) 前置条件

- MySQL 已启动（默认 `root/123456`）
- 首次初始化已执行过（至少建表 + 基础数据）
- 如果是从旧版本升级：
  - 新增了 `sys_refresh_token` / RBAC 关联表等：请重新执行一次 init（幂等，不会覆盖已有数据）
  - 旧库仍用 JSON 字段存 RBAC（`roles_json/permissions_json`）：建议直接执行一次 init（已包含 legacy 兼容与回填）；如只想做迁移不插入基础数据，再执行迁移脚本（见 `.doc/database.md`）

执行一次性初始化：

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=init
```

## 0.1) 一键 E2E smoke（推荐）

用于快速回归验证：**后端 + MySQL + 认证(refresh) + RBAC + CRUD 落库 + 审计**。

```bash
./scripts/e2e-smoke.sh
```

默认行为：

- 使用 MySQL：`root/123456@localhost:3306`
- 创建临时数据库（`ehr_e2e_...`）-> 执行 `schema.sql` + `data-mysql.sql` -> 启动后端 -> curl 验证 -> 清理并退出
- 后端默认端口：`15320`（避免与本地 `5320` 冲突）

可选环境变量：

- `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD`：覆盖 MySQL 连接
- `EHR_E2E_PORT`：覆盖后端启动端口（默认 `15320`）
- `EHR_E2E_SKIP_BUILD=1`：跳过 `mvn -DskipTests package`（加速本地重复执行）

## 1) 启动服务

后端：

```bash
cd backend
mvn spring-boot:run
```

前端：

```bash
cd frontend
pnpm -F @vben/web-ele dev
```

## 2) 后端健康检查

```bash
curl -s http://localhost:5320/api/actuator/health
```

预期：返回 `{"status":"UP"}`。

## 3) 登录获取 token

```bash
curl -s -X POST http://localhost:5320/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}'
```

预期：`code=0` 且返回 `data.accessToken`。

## 3.1) 验证 refresh token（标准流程）

refresh token 通过 **HttpOnly Cookie** 下发（默认 cookie 名：`ehr_refresh_token`），用于 access token 过期后的无感续期。

先用 `-i` 查看响应头里的 `Set-Cookie`：

```bash
curl -i -X POST http://localhost:5320/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}'
```

从响应头复制 `ehr_refresh_token=...` 这段（直到分号 `;` 前），然后调用 refresh：

```bash
RT="ehr_refresh_token=复制这里"
curl -s -X POST http://localhost:5320/api/auth/refresh \
  -H "Cookie: $RT"
```

预期：

- 返回体是 **新的 access token 字符串**（JWT）
- 响应头会再次 `Set-Cookie`（refresh token 会旋转，旧 token 失效）

## 4) 验证动态菜单来自后端（左侧菜单）

```bash
TOKEN=替换为上一步拿到的token
curl -s http://localhost:5320/api/menu/all \
  -H "Authorization: Bearer $TOKEN"
```

预期：

- `admin(super)` 能看到 `Dashboard/System/Profile`
- `user(user)` 一般只有 `Dashboard/Profile`

> 如果菜单为空，优先检查 `sys_role_menu` 与 `sys_user_role` 的对应关系。

## 5) 验证按钮权限码

```bash
TOKEN=替换为登录token
curl -s http://localhost:5320/api/auth/codes \
  -H "Authorization: Bearer $TOKEN"
```

预期：

- super/admin 会返回若干 `system:*` 权限码（取决于 DB 里 button 菜单配置）

## 5.1) 验证 403（权限不足时被后端拦截）

以普通用户为例（默认 `user/123456`，只有 Dashboard/Profile 权限）：

```bash
curl -s -X POST http://localhost:5320/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"user","password":"123456"}'
```

拿到 token 后访问系统管理接口：

```bash
USER_TOKEN=替换为上一步token
curl -s -i "http://localhost:5320/api/system/user/list?page=1&pageSize=10" \
  -H "Authorization: Bearer $USER_TOKEN"
```

预期：HTTP `403`（Forbidden）。

## 6) 验证“用户/角色/菜单”写操作真实落库

下面以 curl + MySQL 查询为例（手工快速验证用）。

### 6.1 角色 CRUD

创建：

```bash
curl -s -X POST http://localhost:5320/api/system/role \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"code":"hr","name":"hr","remark":"HR role","status":1,"permissions":[14,15,16]}'
```

更新：

```bash
ROLE_ID=替换为返回的id
curl -s -X PUT http://localhost:5320/api/system/role/$ROLE_ID \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"remark":"HR role updated"}'
```

落库检查：

```bash
mysql -uroot -p123456 -Dehr -e "SELECT id,code,name,remark,status FROM sys_role WHERE id=$ROLE_ID;"
mysql -uroot -p123456 -Dehr -e "SELECT role_id,menu_id FROM sys_role_menu WHERE role_id=$ROLE_ID ORDER BY menu_id;"
```

删除：

```bash
curl -s -X DELETE http://localhost:5320/api/system/role/$ROLE_ID \
  -H "Authorization: Bearer $TOKEN"
```

### 6.2 菜单 CRUD

创建：

```bash
curl -s -X POST http://localhost:5320/api/system/menu \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"pid":14,"name":"HrEntry","type":"menu","path":"/hr","component":"/dashboard/workspace/index","status":1,"meta":{"title":"HrEntry","icon":"carbon:user","order":10}}'
```

落库检查：

```bash
MENU_ID=替换为返回的id
mysql -uroot -p123456 -Dehr -e "SELECT id,pid,name,path,type,component,meta_json FROM sys_menu WHERE id=$MENU_ID;"
```

删除：

```bash
curl -s -X DELETE http://localhost:5320/api/system/menu/$MENU_ID \
  -H "Authorization: Bearer $TOKEN"
```

### 6.3 用户 CRUD

创建：

```bash
curl -s -X POST http://localhost:5320/api/system/user \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"username":"u_test","realName":"Test User","email":"u_test@example.com","roleIds":[3],"status":1}'
```

落库检查：

```bash
USER_ID=替换为返回的id
mysql -uroot -p123456 -Dehr -e "SELECT id,username,real_name,email,home_path,status FROM sys_user WHERE id=$USER_ID;"
mysql -uroot -p123456 -Dehr -e "SELECT ur.user_id,ur.role_id,r.code,r.name FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE ur.user_id=$USER_ID;"
```

删除：

```bash
curl -s -X DELETE http://localhost:5320/api/system/user/$USER_ID \
  -H "Authorization: Bearer $TOKEN"
```

### 6.4 用户表单：角色选项接口（动态）

用户表单里的“角色”下拉框来自后端接口：

```bash
curl -s http://localhost:5320/api/system/user/role/options \
  -H "Authorization: Bearer $TOKEN"
```

预期：`code=0`，`data` 为角色对象数组（来自 `sys_role`），格式类似：

```json
[{ "id": 1, "name": "super" }, { "id": 2, "name": "admin" }]
```

## 7) 前端侧常见问题

- 仍然走 mock：
  - 确认 `frontend/apps/web-ele/.env.development` 中 `VITE_NITRO_MOCK=false`
- 代理不到后端：
  - 确认后端端口 `5320`、context-path `/api`
  - 确认 `frontend/apps/web-ele/vite.config.mts` proxy target 为 `http://localhost:5320/api`
