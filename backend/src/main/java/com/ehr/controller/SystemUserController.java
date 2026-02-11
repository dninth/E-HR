package com.ehr.controller;

import java.util.List;

import com.ehr.common.api.ApiResponse;
import com.ehr.dto.PageResult;
import com.ehr.dto.RoleOptionDto;
import com.ehr.dto.SystemUserDto;
import com.ehr.dto.UserUpsertRequest;
import com.ehr.dto.UserUpdateRequest;
import com.ehr.security.RequireAuthorities;
import com.ehr.service.SysRoleService;
import com.ehr.service.SysUserService;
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
@RequestMapping("/system/user")
@RequireAuthorities("menu:/system/user")
public class SystemUserController {
    private final SysUserService userService;
    private final SysRoleService roleService;

    public SystemUserController(SysUserService userService, SysRoleService roleService) {
        this.userService = userService;
        this.roleService = roleService;
    }

    @GetMapping("/role/options")
    public ApiResponse<List<RoleOptionDto>> roleOptions() {
        return ApiResponse.ok(roleService.listRoleOptions(1));
    }

    @GetMapping("/list")
    public ApiResponse<PageResult<SystemUserDto>> list(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String realName,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) Integer status
    ) {
        return ApiResponse.ok(userService.list(page, pageSize, username, realName, email, status));
    }

    @PostMapping
    @RequireAuthorities("system:user:create")
    public ApiResponse<Long> create(@Valid @RequestBody UserUpsertRequest req) {
        return ApiResponse.ok(userService.create(req));
    }

    @PutMapping("/{id}")
    @RequireAuthorities("system:user:edit")
    public ApiResponse<Boolean> update(@PathVariable("id") Long id, @Valid @RequestBody UserUpdateRequest req) {
        userService.update(id, req);
        return ApiResponse.ok(true);
    }

    @DeleteMapping("/{id}")
    @RequireAuthorities("system:user:delete")
    public ApiResponse<Boolean> delete(@PathVariable("id") Long id) {
        userService.delete(id);
        return ApiResponse.ok(true);
    }
}
