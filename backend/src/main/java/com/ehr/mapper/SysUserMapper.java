package com.ehr.mapper;

import java.util.List;

import com.ehr.domain.SysUser;
import org.apache.ibatis.annotations.Param;

public interface SysUserMapper {
    SysUser selectById(@Param("id") Long id);

    SysUser selectByUsername(@Param("username") String username);

    long count(
            @Param("username") String username,
            @Param("realName") String realName,
            @Param("email") String email,
            @Param("status") Integer status
    );

    List<SysUser> selectPage(
            @Param("offset") long offset,
            @Param("pageSize") long pageSize,
            @Param("username") String username,
            @Param("realName") String realName,
            @Param("email") String email,
            @Param("status") Integer status
    );

    int insert(SysUser user);

    int update(SysUser user);

    int deleteById(@Param("id") Long id);
}
