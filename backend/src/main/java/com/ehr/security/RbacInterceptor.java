package com.ehr.security;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import com.ehr.common.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RbacInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) {
            return true;
        }

        RequireAuthorities classAnn = hm.getBeanType().getAnnotation(RequireAuthorities.class);
        RequireAuthorities methodAnn = hm.getMethodAnnotation(RequireAuthorities.class);

        if (classAnn == null && methodAnn == null) {
            return true;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ApiException(401, "Unauthorized");
        }

        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        if (classAnn != null) {
            requireAuthorities(authorities, classAnn);
        }
        if (methodAnn != null) {
            requireAuthorities(authorities, methodAnn);
        }
        return true;
    }

    private void requireAuthorities(Set<String> granted, RequireAuthorities ann) {
        String[] required = ann.value();
        if (required == null || required.length == 0) {
            return;
        }

        if (ann.mode() == RequireAuthorities.Mode.ANY) {
            boolean ok = Arrays.stream(required).anyMatch(granted::contains);
            if (!ok) {
                throw new ApiException(403, "Forbidden");
            }
            return;
        }

        // ALL
        for (String r : required) {
            if (r == null || r.isBlank()) {
                continue;
            }
            if (!granted.contains(r)) {
                throw new ApiException(403, "Forbidden");
            }
        }
    }
}

