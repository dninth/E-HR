package com.ehr.mapper;

import com.ehr.domain.SysRefreshToken;
import org.apache.ibatis.annotations.Param;

public interface SysRefreshTokenMapper {
    SysRefreshToken selectByTokenId(@Param("tokenId") String tokenId);

    int insert(SysRefreshToken token);

    int revoke(@Param("tokenId") String tokenId, @Param("revokedAt") java.time.LocalDateTime revokedAt, @Param("replacedBy") String replacedBy);

    int deleteByTokenId(@Param("tokenId") String tokenId);

    int deleteExpired(@Param("now") java.time.LocalDateTime now);
}
