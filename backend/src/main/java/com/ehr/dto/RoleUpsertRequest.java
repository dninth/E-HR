package com.ehr.dto;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class RoleUpsertRequest {
    @NotBlank(message = "code is required")
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9:_-]{0,63}$", message = "code format is invalid")
    private String code;

    @NotBlank(message = "name is required")
    @Size(max = 64, message = "name is too long")
    @Pattern(regexp = "^\\S(.*\\S)?$", message = "name must not be blank")
    private String name;
    @Size(max = 255, message = "remark is too long")
    private String remark;
    @Min(value = 0, message = "status must be 0 or 1")
    @Max(value = 1, message = "status must be 0 or 1")
    private Integer status;
    private List<@Positive(message = "permissions must be positive") Long> permissions;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public List<Long> getPermissions() {
        return permissions;
    }

    public void setPermissions(List<Long> permissions) {
        this.permissions = permissions;
    }
}
