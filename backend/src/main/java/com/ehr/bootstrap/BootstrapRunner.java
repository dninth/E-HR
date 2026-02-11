package com.ehr.bootstrap;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysMenu;
import com.ehr.domain.SysRole;
import com.ehr.domain.SysUser;
import com.ehr.mapper.SysMenuMapper;
import com.ehr.mapper.SysRoleMapper;
import com.ehr.mapper.SysRoleMenuMapper;
import com.ehr.mapper.SysUserMapper;
import com.ehr.mapper.SysUserRoleMapper;
import com.ehr.security.PasswordService;
import com.ehr.util.DateTimeUtils;
import com.ehr.util.JsonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 生产推荐：一次性 bootstrap（只在空库上执行）。
 *
 * <p>目标：</p>
 * <ul>
 *   <li>Flyway 建表后（空库）创建基础 RBAC 数据</li>
 *   <li>创建首个管理员（密码必须由环境变量提供，BCrypt 落库）</li>
 * </ul>
 */
@Component
@Profile("bootstrap")
public class BootstrapRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapRunner.class);

    private final JdbcTemplate jdbcTemplate;
    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordService passwordService;
    private final EhrBootstrapProperties props;

    public BootstrapRunner(
            JdbcTemplate jdbcTemplate,
            SysRoleMapper roleMapper,
            SysMenuMapper menuMapper,
            SysRoleMenuMapper roleMenuMapper,
            SysUserMapper userMapper,
            SysUserRoleMapper userRoleMapper,
            PasswordService passwordService,
            EhrBootstrapProperties props
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordService = passwordService;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // Safety: only bootstrap on an empty database.
        long userCnt = count("sys_user");
        long roleCnt = count("sys_role");
        long menuCnt = count("sys_menu");
        long userRoleCnt = count("sys_user_role");
        long roleMenuCnt = count("sys_role_menu");

        if (userCnt + roleCnt + menuCnt + userRoleCnt + roleMenuCnt > 0) {
            log.info("Bootstrap skipped: database is not empty. sys_user={}, sys_role={}, sys_menu={}, sys_user_role={}, sys_role_menu={}",
                    userCnt, roleCnt, menuCnt, userRoleCnt, roleMenuCnt);
            return;
        }

        String adminUsername = props.getAdmin().getUsername();
        String adminPassword = props.getAdmin().getPassword();
        if (!StringUtils.hasText(adminUsername)) {
            throw new IllegalStateException("ehr.bootstrap.admin.username is blank");
        }
        if (!StringUtils.hasText(adminPassword)) {
            throw new IllegalStateException("ehr.bootstrap.admin.password is required (set env: EHR_BOOTSTRAP_ADMIN_PASSWORD)");
        }

        LocalDateTime now = DateTimeUtils.nowUtc();

        // 1) roles
        SysRole superRole = insertRole("super", "super", "Super role (bootstrap)", 1, now);
        SysRole adminRole = insertRole("admin", "admin", "Admin role (bootstrap)", 1, now);
        SysRole userRole = insertRole("user", "user", "User role (bootstrap)", 1, now);

        // 2) menus (align with vben i18n keys)
        List<SysMenu> menus = new ArrayList<>();
        Map<String, Long> idByPath = new HashMap<>();

        SysMenu dashboard = insertMenu(
                null,
                "Dashboard",
                "/dashboard",
                "catalog",
                null,
                "/workspace",
                null,
                Map.of("title", "page.dashboard.title", "icon", "lucide:layout-dashboard", "order", -1),
                now
        );
        menus.add(dashboard);
        idByPath.put(dashboard.getPath(), dashboard.getId());

        SysMenu workspace = insertMenu(
                dashboard.getId(),
                "Workspace",
                "/workspace",
                "menu",
                "/dashboard/workspace/index",
                null,
                null,
                Map.of("title", "page.dashboard.workspace", "icon", "carbon:workspace", "order", 1),
                now
        );
        menus.add(workspace);
        idByPath.put(workspace.getPath(), workspace.getId());

        SysMenu system = insertMenu(
                null,
                "System",
                "/system",
                "catalog",
                null,
                null,
                null,
                Map.of("title", "system.title", "icon", "ion:settings-outline", "order", 9997),
                now
        );
        menus.add(system);
        idByPath.put(system.getPath(), system.getId());

        SysMenu systemRole = insertMenu(
                system.getId(),
                "SystemRole",
                "/system/role",
                "menu",
                "/system/role/list",
                null,
                null,
                Map.of("title", "system.role.title", "icon", "mdi:account-group", "order", 1),
                now
        );
        menus.add(systemRole);
        idByPath.put(systemRole.getPath(), systemRole.getId());

        SysMenu systemMenu = insertMenu(
                system.getId(),
                "SystemMenu",
                "/system/menu",
                "menu",
                "/system/menu/list",
                null,
                null,
                Map.of("title", "system.menu.title", "icon", "mdi:menu", "order", 2),
                now
        );
        menus.add(systemMenu);
        idByPath.put(systemMenu.getPath(), systemMenu.getId());

        SysMenu systemUser = insertMenu(
                system.getId(),
                "SystemUser",
                "/system/user",
                "menu",
                "/system/user/list",
                null,
                null,
                Map.of("title", "system.user.title", "icon", "carbon:user", "order", 3),
                now
        );
        menus.add(systemUser);
        idByPath.put(systemUser.getPath(), systemUser.getId());

        // user buttons
        menus.add(insertMenu(systemUser.getId(), "SystemUserCreate", "/system/user:create", "button", null, null,
                "system:user:create", Map.of("title", "system.user.create", "order", 1), now));
        menus.add(insertMenu(systemUser.getId(), "SystemUserEdit", "/system/user:edit", "button", null, null,
                "system:user:edit", Map.of("title", "system.user.edit", "order", 2), now));
        menus.add(insertMenu(systemUser.getId(), "SystemUserDelete", "/system/user:delete", "button", null, null,
                "system:user:delete", Map.of("title", "system.user.delete", "order", 3), now));

        // role buttons
        menus.add(insertMenu(systemRole.getId(), "SystemRoleCreate", "/system/role:create", "button", null, null,
                "system:role:create", Map.of("title", "system.role.create", "order", 1), now));
        menus.add(insertMenu(systemRole.getId(), "SystemRoleEdit", "/system/role:edit", "button", null, null,
                "system:role:edit", Map.of("title", "system.role.edit", "order", 2), now));
        menus.add(insertMenu(systemRole.getId(), "SystemRoleDelete", "/system/role:delete", "button", null, null,
                "system:role:delete", Map.of("title", "system.role.delete", "order", 3), now));

        // menu buttons
        menus.add(insertMenu(systemMenu.getId(), "SystemMenuCreate", "/system/menu:create", "button", null, null,
                "system:menu:create", Map.of("title", "system.menu.create", "order", 1), now));
        menus.add(insertMenu(systemMenu.getId(), "SystemMenuEdit", "/system/menu:edit", "button", null, null,
                "system:menu:edit", Map.of("title", "system.menu.edit", "order", 2), now));
        menus.add(insertMenu(systemMenu.getId(), "SystemMenuDelete", "/system/menu:delete", "button", null, null,
                "system:menu:delete", Map.of("title", "system.menu.delete", "order", 3), now));

        SysMenu profile = insertMenu(
                null,
                "Profile",
                "/profile",
                "menu",
                "/_core/profile/index",
                null,
                null,
                Map.of("title", "page.auth.profile", "icon", "lucide:user", "hideInMenu", true),
                now
        );
        menus.add(profile);
        idByPath.put(profile.getPath(), profile.getId());

        List<Long> allMenuIds = menus.stream().map(SysMenu::getId).toList();

        // 3) role-menu relations
        roleMenuMapper.insertBatch(superRole.getId(), allMenuIds);

        List<Long> adminMenuIds = pickMenuIdsByPath(idByPath, List.of(
                "/dashboard",
                "/workspace",
                "/profile",
                "/system",
                "/system/role",
                "/system/menu",
                "/system/user",
                "/system/user:create",
                "/system/user:edit",
                "/system/user:delete"
        ));
        roleMenuMapper.insertBatch(adminRole.getId(), adminMenuIds);

        List<Long> userMenuIds = pickMenuIdsByPath(idByPath, List.of(
                "/dashboard",
                "/workspace",
                "/profile"
        ));
        roleMenuMapper.insertBatch(userRole.getId(), userMenuIds);

        // 4) admin user
        SysUser admin = new SysUser();
        admin.setUsername(adminUsername.trim());
        admin.setPassword(passwordService.encode(adminPassword));
        admin.setRealName(StringUtils.hasText(props.getAdmin().getRealName()) ? props.getAdmin().getRealName().trim() : "Super Admin");
        admin.setEmail(StringUtils.hasText(props.getAdmin().getEmail()) ? props.getAdmin().getEmail().trim() : null);
        admin.setAvatar("");
        admin.setHomePath(StringUtils.hasText(props.getAdmin().getHomePath()) ? props.getAdmin().getHomePath().trim() : "/workspace");
        admin.setRemark("bootstrap admin");
        admin.setStatus(1);
        admin.setCreateTime(now);
        admin.setUpdateTime(now);
        userMapper.insert(admin);

        userRoleMapper.insertBatch(admin.getId(), List.of(superRole.getId()));

        log.info("Bootstrap success: created admin user '{}' and base RBAC data.", adminUsername);
    }

    private long count(String table) {
        try {
            Long n = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM " + table, Long.class);
            return n == null ? 0 : n;
        } catch (Exception ex) {
            throw new ApiException(500, "Bootstrap failed: table '" + table + "' not found (did Flyway run?)");
        }
    }

    private SysRole insertRole(String code, String name, String remark, int status, LocalDateTime now) {
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setRemark(remark);
        role.setStatus(status);
        role.setCreateTime(now);
        role.setUpdateTime(now);
        roleMapper.insert(role);
        return role;
    }

    private SysMenu insertMenu(
            Long pid,
            String name,
            String path,
            String type,
            String component,
            String redirect,
            String authCode,
            Map<String, Object> meta,
            LocalDateTime now
    ) {
        SysMenu menu = new SysMenu();
        menu.setPid(pid);
        menu.setName(name);
        menu.setPath(path);
        menu.setType(type);
        menu.setComponent(component);
        menu.setRedirect(redirect);
        menu.setAuthCode(authCode);
        menu.setMetaJson(meta == null ? "{}" : JsonUtils.toJson(meta));
        menu.setStatus(1);
        menu.setCreateTime(now);
        menu.setUpdateTime(now);
        menuMapper.insert(menu);
        return menu;
    }

    private List<Long> pickMenuIdsByPath(Map<String, Long> idByPath, List<String> paths) {
        List<Long> ids = new ArrayList<>();
        for (String p : paths) {
            Long id = idByPath.get(p);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }
}

