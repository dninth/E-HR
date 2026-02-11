package com.ehr.dto;

/**
 * 用于下拉选项的角色简化 DTO。
 *
 * <p>注意：角色名允许修改，因此前端表单应使用 id 作为 value。</p>
 */
public class RoleOptionDto {
    private Long id;
    private String name;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}

