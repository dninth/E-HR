package com.ehr.service;

import java.util.List;
import java.util.Set;

import com.ehr.dto.MenuUpsertRequest;
import com.ehr.dto.MenuUpdateRequest;
import com.ehr.dto.SystemMenuDto;

public interface SysMenuService {
    List<SystemMenuDto> listTree();

    List<String> listAuthCodes();

    List<String> listAuthCodesByMenuIds(Set<Long> menuIds);

    Long create(MenuUpsertRequest req);

    void update(Long id, MenuUpdateRequest req);

    void delete(Long id);
}
