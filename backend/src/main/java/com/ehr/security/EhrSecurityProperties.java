package com.ehr.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "ehr.security")
public class EhrSecurityProperties {
    private final Jwt jwt = new Jwt();
    private final Refresh refresh = new Refresh();

    public Jwt getJwt() {
        return jwt;
    }

    public Refresh getRefresh() {
        return refresh;
    }

    public static class Jwt {
        /**
         * HMAC secret（建议通过环境变量注入，不要硬编码在仓库里）。
         * <p>HS256 至少需要 32 bytes。</p>
         */
        private String secret = "change-me-change-me-change-me-change-me";

        /** token issuer（可选） */
        private String issuer = "ehr";

        /** access token 过期时间（建议 10-30 分钟） */
        private Duration accessTokenTtl = Duration.ofMinutes(15);

        /** JWT 里存储 authorities 的 claim 名 */
        private String authoritiesClaim = "auth";

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public Duration getAccessTokenTtl() {
            return accessTokenTtl;
        }

        public void setAccessTokenTtl(Duration accessTokenTtl) {
            this.accessTokenTtl = accessTokenTtl;
        }

        public String getAuthoritiesClaim() {
            return authoritiesClaim;
        }

        public void setAuthoritiesClaim(String authoritiesClaim) {
            this.authoritiesClaim = authoritiesClaim;
        }
    }

    public static class Refresh {
        /** refresh token 有效期（建议 7-30 天） */
        private Duration ttl = Duration.ofDays(7);

        /** refresh token cookie 名称 */
        private String cookieName = "ehr_refresh_token";

        /** refresh cookie path（与 context-path 对齐） */
        private String cookiePath = "/api";

        /** 生产环境建议 true（HTTPS） */
        private boolean cookieSecure = false;

        /** SameSite: Lax/Strict/None */
        private String cookieSameSite = "Lax";

        public Duration getTtl() {
            return ttl;
        }

        public void setTtl(Duration ttl) {
            this.ttl = ttl;
        }

        public String getCookieName() {
            return cookieName;
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public String getCookiePath() {
            return cookiePath;
        }

        public void setCookiePath(String cookiePath) {
            this.cookiePath = cookiePath;
        }

        public boolean isCookieSecure() {
            return cookieSecure;
        }

        public void setCookieSecure(boolean cookieSecure) {
            this.cookieSecure = cookieSecure;
        }

        public String getCookieSameSite() {
            return cookieSameSite;
        }

        public void setCookieSameSite(String cookieSameSite) {
            this.cookieSameSite = cookieSameSite;
        }
    }
}

