package com.ehr.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ehr.common.api.ApiResponse;
import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysRole;
import com.ehr.domain.SysUser;
import com.ehr.dto.UserInfoDto;
import com.ehr.mapper.SysRoleMapper;
import com.ehr.mapper.SysUserRoleMapper;
import com.ehr.service.SysUserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;

@RestController
@RequestMapping("/user")
public class UserController {
    private final SysUserService userService;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;

    public UserController(SysUserService userService, SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper) {
        this.userService = userService;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    @GetMapping("/info")
    public ApiResponse<UserInfoDto> info(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new ApiException(401, "Unauthorized");
        }

        Number uid = jwt.getClaim("uid");
        Long userId = uid == null ? null : uid.longValue();
        SysUser user = userService.getById(userId);
        if (user == null) {
            throw new ApiException(401, "Unauthorized");
        }

        String token = jwt.getTokenValue();

        UserInfoDto dto = new UserInfoDto();
        dto.setUserId(String.valueOf(user.getId()));
        dto.setUsername(user.getUsername());
        dto.setRealName(user.getRealName());
        dto.setAvatar(user.getAvatar() == null ? "" : user.getAvatar());
        dto.setHomePath(user.getHomePath() == null ? "/workspace" : user.getHomePath());
        dto.setToken(token == null ? "" : token);
        dto.setDesc("E-HR demo user");

        // roles: use sys_role.code (immutable) instead of role name
        List<Long> roleIds = userRoleMapper.selectRoleIdsByUserId(user.getId());
        List<Long> safeIds = roleIds == null ? List.of() : roleIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (safeIds.isEmpty()) {
            dto.setRoles(List.of());
            return ApiResponse.ok(dto);
        }

        Map<Long, String> codeById = new HashMap<>();
        for (SysRole r : roleMapper.selectByIds(safeIds)) {
            if (r.getId() == null || !StringUtils.hasText(r.getCode())) {
                continue;
            }
            if (r.getStatus() != null && r.getStatus() != 1) {
                continue;
            }
            codeById.put(r.getId(), r.getCode());
        }
        dto.setRoles(safeIds.stream()
                .map(codeById::get)
                .filter(StringUtils::hasText)
                .toList());
        return ApiResponse.ok(dto);
    }
}
