package com.ehr.service.impl;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysRole;
import com.ehr.domain.SysUser;
import com.ehr.domain.SysUserRole;
import com.ehr.dto.PageResult;
import com.ehr.dto.SystemUserDto;
import com.ehr.dto.UserUpsertRequest;
import com.ehr.dto.UserUpdateRequest;
import com.ehr.mapper.SysRoleMapper;
import com.ehr.mapper.SysUserMapper;
import com.ehr.mapper.SysUserRoleMapper;
import com.ehr.security.PasswordService;
import com.ehr.service.SysUserService;
import com.ehr.util.DateTimeUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SysUserServiceImpl implements SysUserService {
    private final SysUserMapper userMapper;
    private final PasswordService passwordService;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;

    public SysUserServiceImpl(
            SysUserMapper userMapper,
            PasswordService passwordService,
            SysRoleMapper roleMapper,
            SysUserRoleMapper userRoleMapper
    ) {
        this.userMapper = userMapper;
        this.passwordService = passwordService;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    @Override
    public SysUser getById(Long id) {
        return userMapper.selectById(id);
    }

    @Override
    public SysUser getByUsername(String username) {
        return userMapper.selectByUsername(username);
    }

    @Override
    public PageResult<SystemUserDto> list(long page, long pageSize, String username, String realName, String email, Integer status) {
        long safePage = Math.max(1, page);
        long safePageSize = Math.min(Math.max(1, pageSize), 200);
        long offset = (safePage - 1) * safePageSize;

        long total = userMapper.count(username, realName, email, status);
        List<SysUser> rows = userMapper.selectPage(offset, safePageSize, username, realName, email, status);

        UserRoleMaps maps = buildUserRoleMaps(rows);
        List<SystemUserDto> items = rows.stream().map(u -> toDto(u, maps)).toList();
        return new PageResult<>(items, total);
    }

    @Override
    @Transactional
    public Long create(UserUpsertRequest req) {
        if (userMapper.selectByUsername(req.getUsername()) != null) {
            throw new ApiException(400, "Username already exists");
        }

        LocalDateTime now = DateTimeUtils.nowUtc();
        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setRealName(req.getRealName());
        user.setEmail(req.getEmail());
        user.setAvatar("");
        user.setHomePath(StringUtils.hasText(req.getHomePath()) ? req.getHomePath() : "/workspace");
        user.setRemark(req.getRemark());
        user.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        user.setCreateTime(now);
        user.setUpdateTime(now);

        // 默认密码：123456（BCrypt）
        user.setPassword(passwordService.encode("123456"));

        userMapper.insert(user);

        List<Long> roleIds = req.getRoleIds() == null ? List.of() : req.getRoleIds().stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (!roleIds.isEmpty()) {
            userRoleMapper.insertBatch(user.getId(), roleIds);
        }
        return user.getId();
    }

    @Override
    @Transactional
    public void update(Long id, UserUpdateRequest req) {
        SysUser existing = userMapper.selectById(id);
        if (existing == null) {
            throw new ApiException(404, "User not found");
        }

        if (req.getUsername() != null && !req.getUsername().equals(existing.getUsername())) {
            SysUser other = userMapper.selectByUsername(req.getUsername());
            if (other != null && !other.getId().equals(id)) {
                throw new ApiException(400, "Username already exists");
            }
            existing.setUsername(req.getUsername());
        }

        if (req.getRealName() != null) {
            existing.setRealName(req.getRealName());
        }
        if (req.getEmail() != null) {
            existing.setEmail(req.getEmail());
        }
        if (req.getHomePath() != null && StringUtils.hasText(req.getHomePath())) {
            existing.setHomePath(req.getHomePath());
        }
        if (req.getRemark() != null) {
            existing.setRemark(req.getRemark());
        }
        if (req.getStatus() != null) {
            existing.setStatus(req.getStatus());
        }
        existing.setUpdateTime(DateTimeUtils.nowUtc());

        userMapper.update(existing);

        if (req.getRoleIds() != null) {
            userRoleMapper.deleteByUserId(id);
            List<Long> roleIds = req.getRoleIds().stream()
                    .filter(rid -> rid != null && rid > 0)
                    .distinct()
                    .toList();
            if (!roleIds.isEmpty()) {
                userRoleMapper.insertBatch(id, roleIds);
            }
        }
    }

    @Override
    @Transactional
    public void delete(Long id) {
        userRoleMapper.deleteByUserId(id);
        int affected = userMapper.deleteById(id);
        if (affected <= 0) {
            throw new ApiException(404, "User not found");
        }
    }

    private SystemUserDto toDto(SysUser user, UserRoleMaps maps) {
        SystemUserDto dto = new SystemUserDto();
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setRealName(user.getRealName());
        dto.setEmail(user.getEmail());
        dto.setHomePath(user.getHomePath());

        List<Long> roleIds = maps.roleIdsByUserId.getOrDefault(user.getId(), List.of());
        dto.setRoleIds(roleIds);
        dto.setRoles(roleIds.stream()
                .map(id -> maps.roleNameById.get(id))
                .filter(name -> name != null && !name.isBlank())
                .toList());

        dto.setRemark(user.getRemark());
        dto.setStatus(user.getStatus());
        dto.setCreateTime(DateTimeUtils.format(user.getCreateTime()));
        return dto;
    }

    private UserRoleMaps buildUserRoleMaps(List<SysUser> users) {
        if (users == null || users.isEmpty()) {
            return new UserRoleMaps(Map.of(), Map.of());
        }

        List<Long> userIds = users.stream()
                .map(SysUser::getId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return new UserRoleMaps(Map.of(), Map.of());
        }

        List<SysUserRole> relations = userRoleMapper.selectByUserIds(userIds);

        Map<Long, List<Long>> roleIdsByUserId = new HashMap<>();
        Map<Long, Boolean> allRoleIdSet = new HashMap<>();
        for (SysUserRole ur : relations) {
            if (ur == null || ur.getUserId() == null || ur.getRoleId() == null) {
                continue;
            }
            roleIdsByUserId.computeIfAbsent(ur.getUserId(), k -> new java.util.ArrayList<>()).add(ur.getRoleId());
            allRoleIdSet.put(ur.getRoleId(), Boolean.TRUE);
        }
        // stable order (UI diff friendly)
        for (Map.Entry<Long, List<Long>> e : roleIdsByUserId.entrySet()) {
            e.setValue(e.getValue().stream().distinct().sorted().toList());
        }

        Map<Long, String> roleNameById = new HashMap<>();
        if (!allRoleIdSet.isEmpty()) {
            List<Long> roleIds = allRoleIdSet.keySet().stream().toList();
            List<SysRole> roles = roleMapper.selectByIds(roleIds);
            for (SysRole r : roles) {
                if (r.getId() != null && r.getName() != null) {
                    roleNameById.put(r.getId(), r.getName());
                }
            }
        }
        return new UserRoleMaps(roleIdsByUserId, roleNameById);
    }

    private record UserRoleMaps(Map<Long, List<Long>> roleIdsByUserId, Map<Long, String> roleNameById) {
    }
}
