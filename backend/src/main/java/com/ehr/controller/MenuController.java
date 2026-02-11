package com.ehr.controller;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.ehr.common.api.ApiResponse;
import com.ehr.domain.SysMenu;
import com.ehr.dto.SystemMenuDto;
import com.ehr.mapper.SysMenuMapper;
import com.ehr.util.JsonUtils;
import com.ehr.common.exception.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * vben 后端动态路由菜单接口（backend accessMode）。
 *
 * <p>前端会调用 /menu/all 获取菜单树，并据此生成路由与左侧菜单。
 * component 字段需为视图路径（如 /system/user/list），或 layoutKey（如 BasicLayout/IFrameView）。</p>
 */
@RestController
@RequestMapping("/menu")
public class MenuController {
    private final SysMenuMapper menuMapper;

    public MenuController(SysMenuMapper menuMapper) {
        this.menuMapper = menuMapper;
    }

    @GetMapping("/all")
    public ApiResponse<List<SystemMenuDto>> all(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ApiException(401, "Unauthorized");
        }

        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        List<SysMenu> allMenus = menuMapper.selectAll();
        Map<Long, SysMenu> menuById = new HashMap<>();
        for (SysMenu m : allMenus) {
            if (m.getId() != null) {
                menuById.put(m.getId(), m);
            }
        }

        // 路由菜单只使用非 button 的菜单（按钮权限通过 /auth/codes 下发）。
        // 允许访问的菜单来自 JWT authorities 中的 menu:{path}。
        Set<Long> allowedNonButton = new HashSet<>();
        for (SysMenu m : allMenus) {
            if (m.getId() == null) {
                continue;
            }
            if (m.getStatus() != null && m.getStatus() != 1) {
                continue;
            }
            if ("button".equalsIgnoreCase(m.getType())) {
                continue;
            }
            if (!StringUtils.hasText(m.getPath())) {
                continue;
            }
            if (authorities.contains("menu:" + m.getPath())) {
                allowedNonButton.add(m.getId());
            }
        }

        // 补齐父级（目录）以构建完整树
        Set<Long> expanded = new HashSet<>();
        for (Long id : allowedNonButton) {
            Long cur = id;
            while (cur != null) {
                if (!expanded.add(cur)) {
                    break;
                }
                SysMenu curMenu = menuById.get(cur);
                if (curMenu == null) {
                    break;
                }
                cur = curMenu.getPid();
            }
        }

        Map<Long, SystemMenuDto> dtoById = new HashMap<>();
        for (SysMenu m : allMenus) {
            Long id = m.getId();
            if (id == null || !expanded.contains(id)) {
                continue;
            }
            if (m.getStatus() != null && m.getStatus() != 1) {
                continue;
            }
            if ("button".equalsIgnoreCase(m.getType())) {
                continue;
            }

            SystemMenuDto dto = toDto(m);
            // embedded 类型未选择页面组件时，使用内置 IFrameView
            if ("embedded".equalsIgnoreCase(dto.getType()) && !StringUtils.hasText(dto.getComponent())) {
                dto.setComponent("IFrameView");
            }
            dtoById.put(id, dto);
        }

        Map<Long, List<SystemMenuDto>> childrenByPid = new HashMap<>();
        List<SystemMenuDto> roots = new ArrayList<>();
        for (SystemMenuDto dto : dtoById.values()) {
            Long pid = dto.getPid();
            if (pid == null || !dtoById.containsKey(pid)) {
                roots.add(dto);
            } else {
                childrenByPid.computeIfAbsent(pid, k -> new ArrayList<>()).add(dto);
            }
        }

        Comparator<SystemMenuDto> comp = menuComparator();
        for (SystemMenuDto root : roots) {
            attachChildren(root, childrenByPid, comp);
        }
        roots.sort(comp);
        return ApiResponse.ok(roots);
    }

    private void attachChildren(
            SystemMenuDto node,
            Map<Long, List<SystemMenuDto>> childrenByPid,
            Comparator<SystemMenuDto> comp
    ) {
        List<SystemMenuDto> children = childrenByPid.get(node.getId());
        if (children == null || children.isEmpty()) {
            return;
        }
        children.sort(comp);
        node.setChildren(children);
        for (SystemMenuDto child : children) {
            attachChildren(child, childrenByPid, comp);
        }
    }

    private Comparator<SystemMenuDto> menuComparator() {
        return Comparator
                .comparingInt((SystemMenuDto m) -> {
                    Object order = m.getMeta() == null ? null : m.getMeta().get("order");
                    if (order instanceof Number n) {
                        return n.intValue();
                    }
                    return Integer.MAX_VALUE;
                })
                .thenComparing(SystemMenuDto::getId, Comparator.nullsLast(Long::compareTo));
    }

    private SystemMenuDto toDto(SysMenu menu) {
        SystemMenuDto dto = new SystemMenuDto();
        dto.setId(menu.getId());
        dto.setPid(menu.getPid());
        dto.setName(menu.getName());
        dto.setPath(menu.getPath());
        dto.setType(menu.getType());
        dto.setComponent(menu.getComponent());
        dto.setRedirect(menu.getRedirect());
        dto.setAuthCode(menu.getAuthCode());
        dto.setStatus(menu.getStatus());

        Map<String, Object> meta = new HashMap<>(JsonUtils.parseMap(menu.getMetaJson()));
        if (!meta.containsKey("title") && StringUtils.hasText(menu.getName())) {
            meta.put("title", menu.getName());
        }
        dto.setMeta(meta);
        return dto;
    }
}
