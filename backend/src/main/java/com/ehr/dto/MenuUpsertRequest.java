package com.ehr.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class MenuUpsertRequest {
    @NotBlank(message = "name is required")
    @Size(max = 64, message = "name is too long")
    @Pattern(regexp = "^\\S(.*\\S)?$", message = "name must not be blank")
    private String name;
    @NotBlank(message = "type is required")
    @Size(max = 16, message = "type is too long")
    @Pattern(regexp = "^\\S+$", message = "type must not be blank")
    private String type;
    @Size(max = 255, message = "path is too long")
    @Pattern(regexp = "^$|^/.*$", message = "path must start with /")
    private String path;
    @Positive(message = "pid must be positive")
    private Long pid;
    @Size(max = 255, message = "redirect is too long")
    private String redirect;
    @Min(value = 0, message = "status must be 0 or 1")
    @Max(value = 1, message = "status must be 0 or 1")
    private Integer status;
    @Size(max = 255, message = "component is too long")
    private String component;
    @Size(max = 128, message = "authCode is too long")
    private String authCode;
    private Map<String, Object> meta;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Long getPid() {
        return pid;
    }

    public void setPid(Long pid) {
        this.pid = pid;
    }

    public String getRedirect() {
        return redirect;
    }

    public void setRedirect(String redirect) {
        this.redirect = redirect;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public String getComponent() {
        return component;
    }

    public void setComponent(String component) {
        this.component = component;
    }

    public String getAuthCode() {
        return authCode;
    }

    public void setAuthCode(String authCode) {
        this.authCode = authCode;
    }

    public Map<String, Object> getMeta() {
        return meta;
    }

    public void setMeta(Map<String, Object> meta) {
        this.meta = meta;
    }
}
