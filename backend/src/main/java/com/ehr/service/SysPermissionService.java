package com.ehr.service;

import java.util.List;
import java.util.Set;

/**
 * 解析用户角色对应的权限集合（当前为菜单ID集合）。
 * <p>
 * 说明：前端 vben 的 backend accessMode 会完全信任后端下发的菜单/权限码，
 * 因此这里需要按登录用户角色过滤出其可访问的菜单ID。
 */
public interface SysPermissionService {
    /**
     * 根据角色 ID 解析可访问的菜单ID集合。
     */
    Set<Long> resolveMenuIdsByRoleIds(List<Long> roleIds);
}
