package com.ehr.controller;

import java.util.List;

import com.ehr.common.api.ApiResponse;
import com.ehr.dto.MenuUpsertRequest;
import com.ehr.dto.MenuUpdateRequest;
import com.ehr.dto.SystemMenuDto;
import com.ehr.security.RequireAuthorities;
import com.ehr.service.SysMenuService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/menu")
@RequireAuthorities("menu:/system/menu")
public class SystemMenuController {
    private final SysMenuService menuService;

    public SystemMenuController(SysMenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/list")
    public ApiResponse<List<SystemMenuDto>> list() {
        return ApiResponse.ok(menuService.listTree());
    }

    @PostMapping
    @RequireAuthorities("system:menu:create")
    public ApiResponse<Long> create(@Valid @RequestBody MenuUpsertRequest req) {
        return ApiResponse.ok(menuService.create(req));
    }

    @PutMapping("/{id}")
    @RequireAuthorities("system:menu:edit")
    public ApiResponse<Boolean> update(@PathVariable("id") Long id, @Valid @RequestBody MenuUpdateRequest req) {
        menuService.update(id, req);
        return ApiResponse.ok(true);
    }

    @DeleteMapping("/{id}")
    @RequireAuthorities("system:menu:delete")
    public ApiResponse<Boolean> delete(@PathVariable("id") Long id) {
        menuService.delete(id);
        return ApiResponse.ok(true);
    }
}
