package com.ehr.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 可配置 CORS：
 * <p>生产环境通常同域同站点无需开启；测试/子域名（跨源）联调时可通过配置开启。</p>
 *
 * <p>配置示例：</p>
 * <pre>
 * ehr.web.cors.allowed-origins[0]=https://test.example.com
 * ehr.web.cors.allowed-origins[1]=https://*.test.example.com
 * </pre>
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConfigurationProperties(prefix = "ehr.web.cors")
public class WebCorsConfig implements WebMvcConfigurer {
    /**
     * 允许的 Origin 列表（支持 patterns）。为空表示不配置 CORS（默认同源）。
     */
    private List<String> allowedOrigins = new ArrayList<>();

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? new ArrayList<>() : allowedOrigins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> patterns = allowedOrigins.stream()
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        if (patterns.isEmpty()) {
            return;
        }

        registry.addMapping("/**")
                .allowedOriginPatterns(patterns.toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
