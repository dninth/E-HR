package com.ehr.service;

import com.ehr.domain.SysUser;
import com.ehr.dto.PageResult;
import com.ehr.dto.SystemUserDto;
import com.ehr.dto.UserUpsertRequest;
import com.ehr.dto.UserUpdateRequest;

public interface SysUserService {
    SysUser getById(Long id);

    SysUser getByUsername(String username);

    PageResult<SystemUserDto> list(long page, long pageSize, String username, String realName, String email, Integer status);

    Long create(UserUpsertRequest req);

    void update(Long id, UserUpdateRequest req);

    void delete(Long id);
}
