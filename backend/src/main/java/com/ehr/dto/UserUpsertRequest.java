package com.ehr.dto;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class UserUpsertRequest {
    @NotBlank(message = "username is required")
    @Size(max = 64, message = "username is too long")
    @Pattern(regexp = "^\\S+$", message = "username must not be blank")
    private String username;
    @NotBlank(message = "realName is required")
    @Size(max = 64, message = "realName is too long")
    @Pattern(regexp = "^\\S(.*\\S)?$", message = "realName must not be blank")
    private String realName;
    @Email(message = "email is invalid")
    @Size(max = 128, message = "email is too long")
    private String email;
    @Size(max = 128, message = "homePath is too long")
    @Pattern(regexp = "^$|^/.*$", message = "homePath must start with /")
    private String homePath;
    @Size(max = 255, message = "remark is too long")
    private String remark;
    private List<@Positive(message = "roleIds must be positive") Long> roleIds;
    @Min(value = 0, message = "status must be 0 or 1")
    @Max(value = 1, message = "status must be 0 or 1")
    private Integer status;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getHomePath() {
        return homePath;
    }

    public void setHomePath(String homePath) {
        this.homePath = homePath;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public List<Long> getRoleIds() {
        return roleIds;
    }

    public void setRoleIds(List<Long> roleIds) {
        this.roleIds = roleIds;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
