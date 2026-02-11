package com.ehr.service;

import com.ehr.dto.PageResult;
import com.ehr.dto.RoleOptionDto;
import com.ehr.dto.RoleUpsertRequest;
import com.ehr.dto.RoleUpdateRequest;
import com.ehr.dto.SystemRoleDto;
import java.util.List;

public interface SysRoleService {
    PageResult<SystemRoleDto> list(long page, long pageSize, String name, Integer status);

    List<RoleOptionDto> listRoleOptions(Integer status);

    Long create(RoleUpsertRequest req);

    void update(Long id, RoleUpdateRequest req);

    void delete(Long id);
}
