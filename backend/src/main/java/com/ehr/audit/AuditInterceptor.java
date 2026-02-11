package com.ehr.audit;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.stream.Collectors;

import com.ehr.domain.SysAuditLog;
import com.ehr.mapper.SysAuditLogMapper;
import com.ehr.security.RequireAuthorities;
import com.ehr.config.WebRequestProperties;
import com.ehr.util.ClientIpUtils;
import com.ehr.util.DateTimeUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 写操作审计拦截器：
 * <ul>
 *   <li>仅记录 /system/** 的 POST/PUT/DELETE</li>
 *   <li>action 取自方法上的 {@link RequireAuthorities}（过滤掉 ROLE_ 与 menu:*）</li>
 *   <li>落库到 sys_audit_log（失败不影响主流程，避免因审计写入异常导致业务不可用）</li>
 * </ul>
 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AuditInterceptor implements HandlerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(AuditInterceptor.class);

    private final SysAuditLogMapper auditLogMapper;
    private final WebRequestProperties webRequestProperties;

    public AuditInterceptor(SysAuditLogMapper auditLogMapper, WebRequestProperties webRequestProperties) {
        this.auditLogMapper = auditLogMapper;
        this.webRequestProperties = webRequestProperties;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        try {
            if (!(handler instanceof HandlerMethod hm)) {
                return;
            }

            String method = request == null ? null : request.getMethod();
            if (!isWriteMethod(method)) {
                return;
            }

            String path = request == null ? null : request.getRequestURI();
            if (!StringUtils.hasText(path) || !path.contains("/system/")) {
                return;
            }

            RequireAuthorities methodAnn = hm.getMethodAnnotation(RequireAuthorities.class);
            if (methodAnn == null) {
                return;
            }

            String action = resolveAction(methodAnn.value());
            if (!StringUtils.hasText(action)) {
                return;
            }

            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            Long uid = null;
            String username = null;
            if (authentication != null) {
                username = authentication.getName();
                Object principal = authentication.getPrincipal();
                if (principal instanceof Jwt jwt) {
                    Number n = jwt.getClaim("uid");
                    if (n != null) {
                        uid = n.longValue();
                    }
                    if (StringUtils.hasText(jwt.getSubject())) {
                        username = jwt.getSubject();
                    }
                }
            }

            int status = response == null ? 0 : response.getStatus();
            boolean success = status > 0 && status < 400;

            SysAuditLog row = new SysAuditLog();
            row.setAction(action);
            row.setUserId(uid);
            row.setUsername(trimTo(username, 64));
            row.setRequestMethod(trimTo(method, 16));
            row.setRequestPath(trimTo(path, 255));
            row.setIp(trimTo(ClientIpUtils.resolve(request, webRequestProperties.isTrustForwardedHeaders()), 64));
            row.setUserAgent(trimTo(request == null ? null : request.getHeader("User-Agent"), 255));
            row.setSuccess(success ? 1 : 0);
            row.setStatusCode(status);
            row.setErrorMessage(trimTo(ex == null ? null : ex.getMessage(), 255));

            LocalDateTime now = DateTimeUtils.nowUtc();
            row.setCreateTime(now);

            auditLogMapper.insert(row);
        } catch (Exception auditEx) {
            // Do NOT fail the request due to audit issue.
            log.error("Audit log write failed", auditEx);
        }
    }

    private boolean isWriteMethod(String method) {
        if (!StringUtils.hasText(method)) {
            return false;
        }
        return "POST".equalsIgnoreCase(method)
                || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method);
    }

    private String resolveAction(String[] requiredAuthorities) {
        if (requiredAuthorities == null || requiredAuthorities.length == 0) {
            return null;
        }
        return Arrays.stream(requiredAuthorities)
                .filter(StringUtils::hasText)
                .map(String::trim)
                .filter(s -> !s.startsWith("ROLE_"))
                .filter(s -> !s.startsWith("menu:"))
                .distinct()
                .collect(Collectors.joining(","));
    }

    private String trimTo(String value, int maxLen) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String v = value.trim();
        if (v.length() <= maxLen) {
            return v;
        }
        return v.substring(0, maxLen);
    }
}
