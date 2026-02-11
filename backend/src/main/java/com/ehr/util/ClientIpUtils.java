package com.ehr.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * 客户端 IP 解析工具。
 *
 * <p>默认使用 {@link HttpServletRequest#getRemoteAddr()}。</p>
 *
 * <p>当处于反向代理后，可选择性信任转发头：
 * <ul>
 *   <li>X-Forwarded-For: 取第一个 IP（客户端 IP）</li>
 *   <li>X-Real-IP: 作为兜底</li>
 * </ul>
 * 仅建议在代理已清洗这些头部时启用，否则客户端可伪造。</p>
 */
public final class ClientIpUtils {
    private ClientIpUtils() {
    }

    public static String resolve(HttpServletRequest request, boolean trustForwardedHeaders) {
        if (request == null) {
            return null;
        }

        if (trustForwardedHeaders) {
            String xff = request.getHeader("X-Forwarded-For");
            if (StringUtils.hasText(xff)) {
                // format: client, proxy1, proxy2...
                String first = xff.split(",")[0].trim();
                if (StringUtils.hasText(first)) {
                    return first;
                }
            }

            String realIp = request.getHeader("X-Real-IP");
            if (StringUtils.hasText(realIp)) {
                return realIp.trim();
            }
        }

        String remoteAddr = request.getRemoteAddr();
        return StringUtils.hasText(remoteAddr) ? remoteAddr.trim() : null;
    }
}

