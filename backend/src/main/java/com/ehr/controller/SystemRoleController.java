package com.ehr.controller;

import com.ehr.common.api.ApiResponse;
import com.ehr.dto.PageResult;
import com.ehr.dto.RoleUpsertRequest;
import com.ehr.dto.RoleUpdateRequest;
import com.ehr.dto.SystemRoleDto;
import com.ehr.security.RequireAuthorities;
import com.ehr.service.SysRoleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/role")
@RequireAuthorities("menu:/system/role")
public class SystemRoleController {
    private final SysRoleService roleService;

    public SystemRoleController(SysRoleService roleService) {
        this.roleService = roleService;
    }

    @GetMapping("/list")
    public ApiResponse<PageResult<SystemRoleDto>> list(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status
    ) {
        return ApiResponse.ok(roleService.list(page, pageSize, name, status));
    }

    @PostMapping
    @RequireAuthorities("system:role:create")
    public ApiResponse<Long> create(@Valid @RequestBody RoleUpsertRequest req) {
        return ApiResponse.ok(roleService.create(req));
    }

    @PutMapping("/{id}")
    @RequireAuthorities("system:role:edit")
    public ApiResponse<Boolean> update(@PathVariable("id") Long id, @Valid @RequestBody RoleUpdateRequest req) {
        roleService.update(id, req);
        return ApiResponse.ok(true);
    }

    @DeleteMapping("/{id}")
    @RequireAuthorities("system:role:delete")
    public ApiResponse<Boolean> delete(@PathVariable("id") Long id) {
        roleService.delete(id);
        return ApiResponse.ok(true);
    }
}
