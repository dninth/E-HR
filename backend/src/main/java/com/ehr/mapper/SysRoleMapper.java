package com.ehr.mapper;

import java.util.List;

import com.ehr.domain.SysRole;
import org.apache.ibatis.annotations.Param;

public interface SysRoleMapper {
    SysRole selectById(@Param("id") Long id);

    SysRole selectByCode(@Param("code") String code);

    SysRole selectByName(@Param("name") String name);

    List<SysRole> selectByNames(@Param("names") List<String> names);

    List<SysRole> selectByIds(@Param("ids") List<Long> ids);

    List<SysRole> selectOptionsByStatus(@Param("status") Integer status);

    long count(
            @Param("name") String name,
            @Param("status") Integer status
    );

    List<SysRole> selectPage(
            @Param("offset") long offset,
            @Param("pageSize") long pageSize,
            @Param("name") String name,
            @Param("status") Integer status
    );

    int insert(SysRole role);

    int update(SysRole role);

    int deleteById(@Param("id") Long id);
}
