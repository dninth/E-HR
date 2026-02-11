package com.ehr.mapper;

import java.util.List;

import com.ehr.domain.SysRoleMenu;
import org.apache.ibatis.annotations.Param;

public interface SysRoleMenuMapper {
    List<SysRoleMenu> selectByRoleIds(@Param("roleIds") List<Long> roleIds);

    List<Long> selectMenuIdsByRoleIds(@Param("roleIds") List<Long> roleIds);

    int deleteByRoleId(@Param("roleId") Long roleId);

    int deleteByMenuIds(@Param("menuIds") List<Long> menuIds);

    int insertBatch(@Param("roleId") Long roleId, @Param("menuIds") List<Long> menuIds);
}

