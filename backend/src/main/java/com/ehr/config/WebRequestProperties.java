package com.ehr.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Web 请求相关配置。
 *
 * <p>注意：仅当你在反向代理/负载均衡后，并且代理已正确清洗并设置转发头时，
 * 才建议开启 trustForwardedHeaders；否则客户端可伪造头部导致审计/限流失真。</p>
 */
@Configuration
@ConfigurationProperties(prefix = "ehr.web.request")
public class WebRequestProperties {
    /**
     * 是否信任 X-Forwarded-For / X-Real-IP 等转发头来解析客户端 IP。
     * <p>默认 false：使用 request.getRemoteAddr()。</p>
     */
    private boolean trustForwardedHeaders = false;

    public boolean isTrustForwardedHeaders() {
        return trustForwardedHeaders;
    }

    public void setTrustForwardedHeaders(boolean trustForwardedHeaders) {
        this.trustForwardedHeaders = trustForwardedHeaders;
    }
}
