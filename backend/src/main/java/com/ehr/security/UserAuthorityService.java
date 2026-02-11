package com.ehr.security;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ehr.domain.SysMenu;
import com.ehr.domain.SysRole;
import com.ehr.domain.SysUser;
import com.ehr.mapper.SysMenuMapper;
import com.ehr.mapper.SysRoleMapper;
import com.ehr.mapper.SysUserRoleMapper;
import com.ehr.service.SysMenuService;
import com.ehr.service.SysPermissionService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 从数据库解析当前用户的 RBAC 权限，并转换成 JWT authorities（用于后续接口鉴权）。
 *
 * <p>authority 约定：</p>
 * <ul>
 *   <li>角色：ROLE_{roleCode}</li>
 *   <li>菜单可见：menu:{path}（例如 menu:/system/user）</li>
 *   <li>按钮权限：sys_menu.auth_code（例如 system:user:create）</li>
 * </ul>
 */
@Service
public class UserAuthorityService {
    private final SysPermissionService permissionService;
    private final SysMenuService menuService;
    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;

    public UserAuthorityService(
            SysPermissionService permissionService,
            SysMenuService menuService,
            SysMenuMapper menuMapper,
            SysRoleMapper roleMapper,
            SysUserRoleMapper userRoleMapper
    ) {
        this.permissionService = permissionService;
        this.menuService = menuService;
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    /**
     * 从数据库关联表解析权限：
     * <ul>
     *   <li>user-role：sys_user_role</li>
     *   <li>role-menu：sys_role_menu</li>
     * </ul>
     */
    public ResolvedAuthorities resolve(SysUser user) {
        if (user == null) {
            return new ResolvedAuthorities(List.of(), List.of(), List.of(), List.of());
        }

        // 1) roleIds
        List<Long> roleIds = userRoleMapper.selectRoleIdsByUserId(user.getId());

        List<Long> safeRoleIds = roleIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();

        // 2) 有效角色（status=1）的 roleCodes（用于 JWT claim + ROLE_ authority）
        List<String> roleCodes = List.of();
        List<Long> activeRoleIds = List.of();
        if (!safeRoleIds.isEmpty()) {
            Map<Long, String> codeById = new HashMap<>();
            Set<Long> activeRoleIdSet = new HashSet<>();
            for (SysRole r : roleMapper.selectByIds(safeRoleIds)) {
                if (r.getId() == null) {
                    continue;
                }
                if (r.getStatus() != null && r.getStatus() != 1) {
                    continue;
                }
                activeRoleIdSet.add(r.getId());
                if (!StringUtils.hasText(r.getCode())) {
                    continue;
                }
                codeById.put(r.getId(), r.getCode());
            }
            roleCodes = safeRoleIds.stream()
                    .map(codeById::get)
                    .filter(StringUtils::hasText)
                    .distinct()
                    .toList();
            activeRoleIds = safeRoleIds.stream()
                    .filter(activeRoleIdSet::contains)
                    .distinct()
                    .toList();
        }

        // 3) 根据 roleIds 解析可访问菜单
        // 生产语义：禁用角色（status=0）不应继续生效。
        Set<Long> allowedMenuIds = permissionService.resolveMenuIdsByRoleIds(activeRoleIds);

        // 1) button auth_code（前端按钮权限码、后端写操作鉴权）
        List<String> authCodes = menuService.listAuthCodesByMenuIds(allowedMenuIds).stream()
                .filter(StringUtils::hasText)
                .distinct()
                .toList();

        // 2) menu:{path}（用于保护 list / 页面级接口）
        Set<String> menuAuthorities = new LinkedHashSet<>();
        if (!allowedMenuIds.isEmpty()) {
            List<SysMenu> all = menuMapper.selectAll();
            for (SysMenu m : all) {
                if (m.getId() == null || !allowedMenuIds.contains(m.getId())) {
                    continue;
                }
                if (m.getStatus() != null && m.getStatus() != 1) {
                    continue;
                }
                if ("button".equalsIgnoreCase(m.getType())) {
                    continue;
                }
                if (StringUtils.hasText(m.getPath())) {
                    menuAuthorities.add("menu:" + m.getPath());
                }
            }
        }

        // 3) 汇总 authorities
        Set<String> allAuthorities = new LinkedHashSet<>();
        for (String role : roleCodes) {
            allAuthorities.add("ROLE_" + role);
        }
        allAuthorities.addAll(menuAuthorities);
        allAuthorities.addAll(authCodes);

        return new ResolvedAuthorities(roleCodes, authCodes, menuAuthorities.stream().toList(), allAuthorities.stream().toList());
    }

    public record ResolvedAuthorities(
            List<String> roles,
            List<String> authCodes,
            List<String> menuAuthorities,
            List<String> authorities
    ) {
    }
}
