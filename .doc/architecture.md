# 架构总览（当前实现）

## 目录结构

```text
E-HR/
  frontend/   # vben-admin-monorepo（当前使用 apps/web-ele）
  backend/    # Spring Boot 3.x + MyBatis + MySQL
  .doc/       # 本文档目录
```

## 技术栈

- 前端：Vue 3 + Vite + vben（`@vben/web-ele`，monorepo）
- 后端：Spring Boot 3.2.x（MVC）+ MyBatis + MySQL 8.x
- 认证：Spring Security 6 + JWT access token + refresh token（HttpOnly Cookie + DB 持久化 + 旋转）
- 权限/菜单：
  - 左侧菜单/动态路由：后端下发 `GET /api/menu/all`
  - 按钮权限码：后端下发 `GET /api/auth/codes`

## 关键运行端口与路径

- 后端：
  - 端口：`5320`
  - context-path：`/api`
  - Base URL：`http://localhost:5320/api`
- 前端：
  - 端口：`5777`
  - Dev URL：`http://localhost:5777`
  - API Base：`/api`（由 Vite 代理到后端）

## 请求流（登录 -> 动态菜单）

1. 前端登录：`POST /api/auth/login` -> 返回 `{ accessToken }`
   - 同时下发 refresh token Cookie（HttpOnly）
2. 前端保存 token，后续请求带 `Authorization: Bearer <token>`
3. 前端拉取用户信息：`GET /api/user/info`
4. 前端拉取按钮权限码：`GET /api/auth/codes`
5. 前端拉取动态菜单/路由：`GET /api/menu/all`
6. vben 根据后端下发的路由树生成可访问路由与左侧菜单

当 access token 过期：

- 前端自动调用：`POST /api/auth/refresh`（带 refresh cookie）
- 后端旋转 refresh token，并返回新的 access token（纯字符串）

## 数据模型（权限相关）

当前 RBAC 按“生产推荐”落地，核心表：

- `sys_role`：角色
  - `code`：角色编码（唯一、不可变，用于鉴权/标识；`name` 修改不影响授权）
  - `name`：角色名称（唯一，允许修改，用于展示）
- `sys_user_role`：用户-角色关联（多对多）
- `sys_role_menu`：角色-菜单关联（多对多，menuId 集合）
- `sys_menu`：菜单树
  - `type=button` 的节点用于按钮权限（配合 `auth_code`）
  - `type!=button` 的节点用于左侧菜单/动态路由

菜单过滤策略（后端）：

- `/api/menu/all`：按 JWT authorities 里的 `menu:{path}` 过滤 `sys_menu`，并自动补齐父级目录；**排除 button**
- `/api/auth/codes`：按用户角色 -> 角色菜单 -> 过滤出允许的 `sys_menu.auth_code`（通常来自 button 节点）

> 详细表结构与初始化脚本见：`./database.md`
