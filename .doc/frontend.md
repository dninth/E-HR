# 前端（vben / web-ele）说明

## 项目位置与启动命令

- 代码位置：`frontend/apps/web-ele`
- 启动：

```bash
cd frontend
pnpm -F @vben/web-ele dev
```

启动后访问：`http://localhost:5777/`

## API 代理与后端对接

当前前端 API Base 为 `/api`（开发环境），由 Vite 代理到后端：

- 环境变量：`frontend/apps/web-ele/.env.development`
  - `VITE_GLOB_API_URL=/api`
  - `VITE_NITRO_MOCK=false`（关闭 mock，强制走真实后端）
- 代理配置：`frontend/apps/web-ele/vite.config.mts`
  - `/api` -> `http://localhost:5320/api`
  - rewrite：`/api/foo` -> `/foo`

## 认证：JWT + refresh token

前端采用 vben 标准流程：

- 登录：`POST /api/auth/login` -> 返回 `{ accessToken }`（同时后端下发 refresh token Cookie，HttpOnly）
- 请求鉴权：`Authorization: Bearer <accessToken>`
- access token 过期：自动调用 `POST /api/auth/refresh`（带 cookie），后端返回新的 access token（**纯字符串**）
- refresh token 过期/吊销：返回 401，前端退出并要求重新登录

相关实现：

- 启用 refresh token：`frontend/apps/web-ele/src/preferences.ts`（`enableRefreshToken: true`）
- refresh/logout 走 baseRequestClient + withCredentials：`frontend/apps/web-ele/src/api/core/auth.ts`
- 401 自动 refresh：`frontend/apps/web-ele/src/api/request.ts`

## 动态菜单/动态路由（左侧菜单来自后端）

前端已切换为后端模式：

- 配置：`frontend/apps/web-ele/src/preferences.ts`
  - `accessMode: 'backend'`

这意味着：

- 左侧菜单/动态路由来源：`GET /api/menu/all`
- vben 根据后端返回的路由树 `RouteRecordStringComponent[]` 转换成 Vue Router 路由与菜单

### 后端菜单 `component` 字段约定（非常重要）

后端下发的菜单节点（type=menu）需要携带 `component`，格式为：

- 以 `/` 开头
- 指向 `frontend/apps/web-ele/src/views` 下的页面路径（不含 `.vue`）

示例：

- `frontend/apps/web-ele/src/views/system/user/list.vue`
  - component：`/system/user/list`

如果后端 component 不符合约定，vben 会把该路由 component fallback 到内置的 not-found 页面（并在控制台输出错误）。

## 系统管理页面（用户/角色/菜单）

当前这三块写操作已对接后端真实落库：

- 用户：
  - API：`frontend/apps/web-ele/src/api/system/user.ts`
  - 页面：`frontend/apps/web-ele/src/views/system/user/*`
- 角色：
  - API：`frontend/apps/web-ele/src/api/system/role.ts`
  - 页面：`frontend/apps/web-ele/src/views/system/role/*`
- 菜单：
  - API：`frontend/apps/web-ele/src/api/system/menu.ts`
  - 页面：`frontend/apps/web-ele/src/views/system/menu/*`

### 用户表单：角色选项（动态）

用户管理表单里的“角色”下拉框已改为从后端动态读取（来自数据库 `sys_role`），不再前端写死：

- 后端接口：`GET /api/system/user/role/options`
- 前端加载时机：打开用户表单抽屉时加载并更新表单 schema  
  - 代码：`frontend/apps/web-ele/src/views/system/user/modules/form.vue`
- API 封装：`frontend/apps/web-ele/src/api/system/user.ts`

> 当前用户-角色关系由 `sys_user_role` 维护，但接口仍使用 `roleIds`（roleId 数组）作为表单 value；label 使用 role name（允许修改）。
