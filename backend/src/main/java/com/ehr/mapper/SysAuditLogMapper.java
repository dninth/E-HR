package com.ehr.mapper;

import com.ehr.domain.SysAuditLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SysAuditLogMapper {
    int insert(SysAuditLog row);
}

