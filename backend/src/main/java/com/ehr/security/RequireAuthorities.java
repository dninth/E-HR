package com.ehr.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 统一 RBAC 注解：用于声明当前接口需要的 authorities。
 *
 * <p>authority 由 JWT 下发（见 {@link UserAuthorityService}）。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireAuthorities {
    String[] value();

    Mode mode() default Mode.ALL;

    enum Mode {
        /** 必须同时拥有 value 中的全部 authority */
        ALL,
        /** 拥有 value 中任意一个 authority 即可 */
        ANY
    }
}

