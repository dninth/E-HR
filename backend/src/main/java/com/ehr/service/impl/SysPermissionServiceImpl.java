package com.ehr.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.ehr.mapper.SysRoleMenuMapper;
import com.ehr.service.SysPermissionService;
import org.springframework.stereotype.Service;

@Service
public class SysPermissionServiceImpl implements SysPermissionService {
    private final SysRoleMenuMapper roleMenuMapper;

    public SysPermissionServiceImpl(SysRoleMenuMapper roleMenuMapper) {
        this.roleMenuMapper = roleMenuMapper;
    }

    @Override
    public Set<Long> resolveMenuIdsByRoleIds(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Set.of();
        }

        List<Long> safeIds = roleIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (safeIds.isEmpty()) {
            return Set.of();
        }

        return new HashSet<>(roleMenuMapper.selectMenuIdsByRoleIds(safeIds));
    }
}
