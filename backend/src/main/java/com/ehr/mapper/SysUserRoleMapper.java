package com.ehr.mapper;

import java.util.List;

import com.ehr.domain.SysUserRole;
import org.apache.ibatis.annotations.Param;

public interface SysUserRoleMapper {
    List<Long> selectRoleIdsByUserId(@Param("userId") Long userId);

    List<SysUserRole> selectByUserIds(@Param("userIds") List<Long> userIds);

    int deleteByUserId(@Param("userId") Long userId);

    int deleteByRoleId(@Param("roleId") Long roleId);

    int insertBatch(@Param("userId") Long userId, @Param("roleIds") List<Long> roleIds);
}

