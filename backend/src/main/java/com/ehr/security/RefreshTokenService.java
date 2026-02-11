package com.ehr.security;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysRefreshToken;
import com.ehr.mapper.SysRefreshTokenMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class RefreshTokenService {
    private final SysRefreshTokenMapper refreshTokenMapper;
    private final PasswordService passwordService;
    private final EhrSecurityProperties props;
    private final Clock clock;

    @Autowired
    public RefreshTokenService(SysRefreshTokenMapper refreshTokenMapper, PasswordService passwordService, EhrSecurityProperties props) {
        this(refreshTokenMapper, passwordService, props, Clock.systemUTC());
    }

    RefreshTokenService(SysRefreshTokenMapper refreshTokenMapper, PasswordService passwordService, EhrSecurityProperties props, Clock clock) {
        this.refreshTokenMapper = refreshTokenMapper;
        this.passwordService = passwordService;
        this.props = props;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public IssuedRefreshToken issue(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("userId is null");
        }

        String tokenId = randomId();
        String secret = randomId();

        LocalDateTime now = nowUtc();
        LocalDateTime expiresAt = now.plus(props.getRefresh().getTtl());

        SysRefreshToken row = new SysRefreshToken();
        row.setTokenId(tokenId);
        row.setUserId(userId);
        row.setSecretHash(passwordService.encode(secret));
        row.setExpiresAt(expiresAt);
        row.setRevokedAt(null);
        row.setReplacedBy(null);
        row.setCreateTime(now);
        row.setUpdateTime(now);

        refreshTokenMapper.insert(row);

        return new IssuedRefreshToken(tokenId, tokenId + "." + secret, expiresAt);
    }

    @Transactional
    public RotatedRefreshToken rotate(String cookieValue) {
        TokenParts parts = parseCookie(cookieValue);

        SysRefreshToken existing = refreshTokenMapper.selectByTokenId(parts.tokenId());
        if (existing == null) {
            throw new ApiException(401, "Unauthorized");
        }

        LocalDateTime now = nowUtc();
        if (existing.getRevokedAt() != null) {
            throw new ApiException(401, "Unauthorized");
        }
        if (existing.getExpiresAt() == null || now.isAfter(existing.getExpiresAt())) {
            refreshTokenMapper.deleteByTokenId(existing.getTokenId());
            throw new ApiException(401, "Unauthorized");
        }

        if (!passwordService.matches(parts.secret(), existing.getSecretHash())) {
            throw new ApiException(401, "Unauthorized");
        }

        IssuedRefreshToken next = issue(existing.getUserId());
        int affected = refreshTokenMapper.revoke(existing.getTokenId(), now, next.tokenId());
        if (affected <= 0) {
            throw new ApiException(401, "Unauthorized");
        }

        return new RotatedRefreshToken(existing.getUserId(), next);
    }

    public void revoke(String cookieValue) {
        if (!StringUtils.hasText(cookieValue)) {
            return;
        }
        TokenParts parts;
        try {
            parts = parseCookie(cookieValue);
        } catch (ApiException ex) {
            return;
        }
        refreshTokenMapper.revoke(parts.tokenId(), nowUtc(), null);
    }

    /**
     * 清理过期 refresh token（用于定时任务/运维脚本）。
     * <p>只按 expires_at 删除，避免长期运行表膨胀。</p>
     */
    public int cleanupExpiredTokens() {
        return refreshTokenMapper.deleteExpired(nowUtc());
    }

    private TokenParts parseCookie(String cookieValue) {
        if (!StringUtils.hasText(cookieValue)) {
            throw new ApiException(401, "Unauthorized");
        }
        int dot = cookieValue.indexOf('.');
        if (dot <= 0 || dot >= cookieValue.length() - 1) {
            throw new ApiException(401, "Unauthorized");
        }
        String tokenId = cookieValue.substring(0, dot).trim();
        String secret = cookieValue.substring(dot + 1).trim();
        if (!StringUtils.hasText(tokenId) || !StringUtils.hasText(secret)) {
            throw new ApiException(401, "Unauthorized");
        }
        return new TokenParts(tokenId, secret);
    }

    private String randomId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private record TokenParts(String tokenId, String secret) {
    }

    public record IssuedRefreshToken(String tokenId, String cookieValue, LocalDateTime expiresAt) {
    }

    public record RotatedRefreshToken(Long userId, IssuedRefreshToken issued) {
    }
}
