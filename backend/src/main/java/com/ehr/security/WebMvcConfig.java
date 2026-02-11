package com.ehr.security;

import com.ehr.audit.AuditInterceptor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class WebMvcConfig implements WebMvcConfigurer {
    private final RbacInterceptor rbacInterceptor;
    private final AuditInterceptor auditInterceptor;

    public WebMvcConfig(RbacInterceptor rbacInterceptor, AuditInterceptor auditInterceptor) {
        this.rbacInterceptor = rbacInterceptor;
        this.auditInterceptor = auditInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rbacInterceptor).addPathPatterns("/**");
        registry.addInterceptor(auditInterceptor).addPathPatterns("/**");
    }
}
