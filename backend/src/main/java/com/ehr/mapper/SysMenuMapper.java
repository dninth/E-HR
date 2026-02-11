package com.ehr.mapper;

import java.util.List;

import com.ehr.domain.SysMenu;
import org.apache.ibatis.annotations.Param;

public interface SysMenuMapper {
    SysMenu selectById(@Param("id") Long id);

    List<SysMenu> selectAll();

    List<SysMenu> selectByPid(@Param("pid") Long pid);

    int insert(SysMenu menu);

    int update(SysMenu menu);

    int deleteById(@Param("id") Long id);
}

