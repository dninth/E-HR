package com.ehr.service.impl;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysMenu;
import com.ehr.dto.MenuUpsertRequest;
import com.ehr.dto.MenuUpdateRequest;
import com.ehr.dto.SystemMenuDto;
import com.ehr.mapper.SysRoleMenuMapper;
import com.ehr.mapper.SysMenuMapper;
import com.ehr.service.SysMenuService;
import com.ehr.util.DateTimeUtils;
import com.ehr.util.JsonUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class SysMenuServiceImpl implements SysMenuService {
    private final SysMenuMapper menuMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public SysMenuServiceImpl(SysMenuMapper menuMapper, SysRoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

    @Override
    public List<SystemMenuDto> listTree() {
        List<SysMenu> all = menuMapper.selectAll();
        Map<Long, List<SystemMenuDto>> childrenByPid = new HashMap<>();
        List<SystemMenuDto> roots = new ArrayList<>();

        for (SysMenu m : all) {
            SystemMenuDto dto = toDto(m);
            Long pid = m.getPid();
            if (pid == null) {
                roots.add(dto);
            } else {
                childrenByPid.computeIfAbsent(pid, k -> new ArrayList<>()).add(dto);
            }
        }

        // 递归挂 children
        for (SystemMenuDto root : roots) {
            attachChildren(root, childrenByPid, new HashSet<>());
        }

        roots.sort(menuComparator());
        return roots;
    }

    @Override
    public List<String> listAuthCodes() {
        List<SysMenu> all = menuMapper.selectAll();
        List<String> codes = new ArrayList<>();
        for (SysMenu m : all) {
            if (StringUtils.hasText(m.getAuthCode())) {
                codes.add(m.getAuthCode());
            }
        }
        return codes;
    }

    @Override
    public List<String> listAuthCodesByMenuIds(Set<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return List.of();
        }
        List<SysMenu> all = menuMapper.selectAll();
        List<String> codes = new ArrayList<>();
        for (SysMenu m : all) {
            if (m.getId() == null || !menuIds.contains(m.getId())) {
                continue;
            }
            if (m.getStatus() != null && m.getStatus() != 1) {
                continue;
            }
            if (StringUtils.hasText(m.getAuthCode())) {
                codes.add(m.getAuthCode());
            }
        }
        return codes;
    }

    @Override
    public Long create(MenuUpsertRequest req) {
        LocalDateTime now = DateTimeUtils.nowUtc();
        // auth_code 作为权限标识，生产环境必须保持稳定；后台/API 不允许写入（仅通过 SQL 迁移维护）。
        if (StringUtils.hasText(req.getAuthCode())) {
            throw new ApiException(400, "authCode is immutable");
        }

        validatePid(null, req.getPid());

        SysMenu menu = new SysMenu();
        menu.setPid(req.getPid());
        menu.setName(req.getName());
        menu.setType(req.getType());
        menu.setComponent(req.getComponent());
        menu.setRedirect(req.getRedirect());
        menu.setAuthCode(null);
        menu.setMetaJson(req.getMeta() == null ? "{}" : JsonUtils.toJson(req.getMeta()));
        menu.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        menu.setCreateTime(now);
        menu.setUpdateTime(now);

        if (StringUtils.hasText(req.getPath())) {
            menu.setPath(req.getPath());
        } else {
            // button 类型没有 path 字段输入，这里保证不为 null
            menu.setPath("/" + req.getName());
        }

        menuMapper.insert(menu);
        return menu.getId();
    }

    @Override
    public void update(Long id, MenuUpdateRequest req) {
        SysMenu existing = menuMapper.selectById(id);
        if (existing == null) {
            throw new ApiException(404, "Menu not found");
        }

        // auth_code 作为权限标识，生产环境必须保持稳定；后台不允许编辑/变更。
        if (req.getAuthCode() != null && !Objects.equals(req.getAuthCode(), existing.getAuthCode())) {
            throw new ApiException(400, "authCode is immutable");
        }

        if (req.getPid() != null) {
            validatePid(id, req.getPid());
            existing.setPid(req.getPid());
        }
        if (req.getName() != null) {
            existing.setName(req.getName());
        }
        if (req.getType() != null) {
            existing.setType(req.getType());
        }
        if (req.getComponent() != null) {
            existing.setComponent(req.getComponent());
        }
        if (req.getRedirect() != null) {
            existing.setRedirect(req.getRedirect());
        }
        if (req.getMeta() != null) {
            existing.setMetaJson(JsonUtils.toJson(req.getMeta()));
        }
        if (req.getStatus() != null) {
            existing.setStatus(req.getStatus());
        }
        existing.setUpdateTime(DateTimeUtils.nowUtc());

        if (req.getPath() != null && StringUtils.hasText(req.getPath())) {
            existing.setPath(req.getPath());
        }

        menuMapper.update(existing);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (id == null) {
            throw new ApiException(400, "id is required");
        }
        List<SysMenu> all = menuMapper.selectAll();
        boolean exists = false;
        for (SysMenu m : all) {
            if (m != null && id.equals(m.getId())) {
                exists = true;
                break;
            }
        }
        if (!exists) {
            throw new ApiException(404, "Menu not found");
        }

        Map<Long, List<Long>> childrenMap = new HashMap<>();
        for (SysMenu m : all) {
            if (m.getPid() != null) {
                childrenMap.computeIfAbsent(m.getPid(), k -> new ArrayList<>()).add(m.getId());
            }
        }

        List<Long> toDelete = new ArrayList<>();
        collectDescendants(id, childrenMap, toDelete, new HashSet<>());
        if (toDelete.isEmpty()) {
            throw new ApiException(404, "Menu not found");
        }

        // 清理 role-menu 关联（避免无 ON DELETE CASCADE 的环境下删除失败）
        roleMenuMapper.deleteByMenuIds(toDelete);

        // 先删子再删父
        for (int i = toDelete.size() - 1; i >= 0; i--) {
            menuMapper.deleteById(toDelete.get(i));
        }
    }

    private void collectDescendants(Long id, Map<Long, List<Long>> childrenMap, List<Long> out, Set<Long> visited) {
        if (id == null) {
            return;
        }
        if (visited != null && !visited.add(id)) {
            return;
        }
        out.add(id);
        List<Long> children = childrenMap.get(id);
        if (children == null) {
            return;
        }
        for (Long childId : children) {
            collectDescendants(childId, childrenMap, out, visited);
        }
    }

    private void attachChildren(SystemMenuDto node, Map<Long, List<SystemMenuDto>> childrenByPid, Set<Long> visited) {
        if (node == null || node.getId() == null) {
            return;
        }
        if (visited != null && !visited.add(node.getId())) {
            return;
        }
        List<SystemMenuDto> children = childrenByPid.get(node.getId());
        if (children == null || children.isEmpty()) {
            return;
        }
        children.sort(menuComparator());
        node.setChildren(children);
        for (SystemMenuDto child : children) {
            attachChildren(child, childrenByPid, visited);
        }
    }

    private void validatePid(Long menuId, Long pid) {
        if (pid == null) {
            return;
        }
        SysMenu parent = menuMapper.selectById(pid);
        if (parent == null) {
            throw new ApiException(400, "Parent menu not found");
        }
        if (menuId == null) {
            return;
        }
        if (pid.equals(menuId)) {
            throw new ApiException(400, "pid is invalid");
        }

        // pid 不能指向自身子树中的节点，否则会形成环（导致菜单树/删除递归异常）。
        List<SysMenu> all = menuMapper.selectAll();
        Map<Long, List<Long>> childrenMap = new HashMap<>();
        for (SysMenu m : all) {
            if (m == null || m.getId() == null || m.getPid() == null) {
                continue;
            }
            childrenMap.computeIfAbsent(m.getPid(), k -> new ArrayList<>()).add(m.getId());
        }
        if (isDescendant(menuId, pid, childrenMap, new HashSet<>())) {
            throw new ApiException(400, "pid is invalid");
        }
    }

    private boolean isDescendant(Long rootId, Long targetId, Map<Long, List<Long>> childrenMap, Set<Long> visited) {
        List<Long> children = childrenMap.get(rootId);
        if (children == null || children.isEmpty()) {
            return false;
        }
        for (Long childId : children) {
            if (childId == null) {
                continue;
            }
            if (childId.equals(targetId)) {
                return true;
            }
            if (visited != null && !visited.add(childId)) {
                continue;
            }
            if (isDescendant(childId, targetId, childrenMap, visited)) {
                return true;
            }
        }
        return false;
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
