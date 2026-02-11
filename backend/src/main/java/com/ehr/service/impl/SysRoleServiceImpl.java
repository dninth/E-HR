package com.ehr.service.impl;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysRole;
import com.ehr.domain.SysRoleMenu;
import com.ehr.dto.PageResult;
import com.ehr.dto.RoleOptionDto;
import com.ehr.dto.RoleUpsertRequest;
import com.ehr.dto.RoleUpdateRequest;
import com.ehr.dto.SystemRoleDto;
import com.ehr.mapper.SysRoleMenuMapper;
import com.ehr.mapper.SysRoleMapper;
import com.ehr.mapper.SysUserRoleMapper;
import com.ehr.service.SysRoleService;
import com.ehr.util.DateTimeUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SysRoleServiceImpl implements SysRoleService {
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserRoleMapper userRoleMapper;

    public SysRoleServiceImpl(
            SysRoleMapper roleMapper,
            SysRoleMenuMapper roleMenuMapper,
            SysUserRoleMapper userRoleMapper
    ) {
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.userRoleMapper = userRoleMapper;
    }

    @Override
    public PageResult<SystemRoleDto> list(long page, long pageSize, String name, Integer status) {
        long safePage = Math.max(1, page);
        long safePageSize = Math.min(Math.max(1, pageSize), 200);
        long offset = (safePage - 1) * safePageSize;

        long total = roleMapper.count(name, status);
        List<SysRole> rows = roleMapper.selectPage(offset, safePageSize, name, status);
        Map<Long, List<Long>> menuIdsByRoleId = loadRoleMenuIds(rows);
        List<SystemRoleDto> items = rows.stream().map(r -> toDto(r, menuIdsByRoleId)).toList();
        return new PageResult<>(items, total);
    }

    @Override
    public List<RoleOptionDto> listRoleOptions(Integer status) {
        List<SysRole> rows = roleMapper.selectOptionsByStatus(status);
        return rows.stream().map(r -> {
            RoleOptionDto dto = new RoleOptionDto();
            dto.setId(r.getId());
            dto.setName(r.getName());
            return dto;
        }).toList();
    }

    @Override
    @Transactional
    public Long create(RoleUpsertRequest req) {
        if (roleMapper.selectByCode(req.getCode()) != null) {
            throw new ApiException(400, "Role code already exists");
        }
        if (roleMapper.selectByName(req.getName()) != null) {
            throw new ApiException(400, "Role name already exists");
        }

        LocalDateTime now = DateTimeUtils.nowUtc();
        SysRole role = new SysRole();
        role.setCode(req.getCode());
        role.setName(req.getName());
        role.setRemark(req.getRemark());
        role.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        role.setCreateTime(now);
        role.setUpdateTime(now);
        roleMapper.insert(role);

        // role-menu relations
        List<Long> menuIds = req.getPermissions() == null ? List.of() : req.getPermissions().stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (!menuIds.isEmpty()) {
            roleMenuMapper.insertBatch(role.getId(), menuIds);
        }
        return role.getId();
    }

    @Override
    @Transactional
    public void update(Long id, RoleUpdateRequest req) {
        SysRole existing = roleMapper.selectById(id);
        if (existing == null) {
            throw new ApiException(404, "Role not found");
        }

        if (req.getName() != null && !req.getName().equals(existing.getName())) {
            SysRole other = roleMapper.selectByName(req.getName());
            if (other != null && !other.getId().equals(id)) {
                throw new ApiException(400, "Role name already exists");
            }
            existing.setName(req.getName());
        }

        if (req.getRemark() != null) {
            existing.setRemark(req.getRemark());
        }
        if (req.getStatus() != null) {
            existing.setStatus(req.getStatus());
        }
        existing.setUpdateTime(DateTimeUtils.nowUtc());

        roleMapper.update(existing);

        // role-menu relations
        if (req.getPermissions() != null) {
            roleMenuMapper.deleteByRoleId(id);
            List<Long> menuIds = req.getPermissions().stream()
                    .filter(mid -> mid != null && mid > 0)
                    .distinct()
                    .toList();
            if (!menuIds.isEmpty()) {
                roleMenuMapper.insertBatch(id, menuIds);
            }
        }
    }

    @Override
    @Transactional
    public void delete(Long id) {
        // Clean relations first (works even if FK cascade is not enabled)
        roleMenuMapper.deleteByRoleId(id);
        userRoleMapper.deleteByRoleId(id);

        int affected = roleMapper.deleteById(id);
        if (affected <= 0) {
            throw new ApiException(404, "Role not found");
        }
    }

    private SystemRoleDto toDto(SysRole role, Map<Long, List<Long>> menuIdsByRoleId) {
        SystemRoleDto dto = new SystemRoleDto();
        dto.setId(role.getId());
        dto.setCode(role.getCode());
        dto.setName(role.getName());
        dto.setRemark(role.getRemark());
        dto.setStatus(role.getStatus());
        dto.setPermissions(menuIdsByRoleId.getOrDefault(role.getId(), List.of()));
        dto.setCreateTime(DateTimeUtils.format(role.getCreateTime()));
        return dto;
    }

    private Map<Long, List<Long>> loadRoleMenuIds(List<SysRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return Map.of();
        }
        List<Long> roleIds = roles.stream()
                .map(SysRole::getId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, List<Long>> menuIdsByRoleId = new HashMap<>();
        List<SysRoleMenu> rows = roleMenuMapper.selectByRoleIds(roleIds);
        for (SysRoleMenu rm : rows) {
            if (rm == null || rm.getRoleId() == null || rm.getMenuId() == null) {
                continue;
            }
            menuIdsByRoleId.computeIfAbsent(rm.getRoleId(), k -> new java.util.ArrayList<>()).add(rm.getMenuId());
        }
        // stable order for UI diff / tree selection
        for (Map.Entry<Long, List<Long>> e : menuIdsByRoleId.entrySet()) {
            e.setValue(e.getValue().stream().distinct().sorted().toList());
        }
        return menuIdsByRoleId;
    }
}
