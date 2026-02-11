package com.ehr.controller;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.ehr.common.api.ApiResponse;
import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysUser;
import com.ehr.dto.LoginRequest;
import com.ehr.dto.LoginResponse;
import com.ehr.service.SysUserService;
import jakarta.validation.Valid;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.ehr.security.BruteforceProtectionService;
import com.ehr.security.EhrSecurityProperties;
import com.ehr.security.JwtTokenService;
import com.ehr.security.PasswordService;
import com.ehr.security.RefreshTokenService;
import com.ehr.security.UserAuthorityService;
import com.ehr.config.WebRequestProperties;
import com.ehr.util.ClientIpUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private final SysUserService userService;
    private final PasswordService passwordService;
    private final UserAuthorityService authorityService;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final EhrSecurityProperties securityProperties;
    private final BruteforceProtectionService bruteforceProtectionService;
    private final WebRequestProperties webRequestProperties;

    public AuthController(
            SysUserService userService,
            PasswordService passwordService,
            UserAuthorityService authorityService,
            JwtTokenService jwtTokenService,
            RefreshTokenService refreshTokenService,
            EhrSecurityProperties securityProperties,
            BruteforceProtectionService bruteforceProtectionService,
            WebRequestProperties webRequestProperties
    ) {
        this.userService = userService;
        this.passwordService = passwordService;
        this.authorityService = authorityService;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.securityProperties = securityProperties;
        this.bruteforceProtectionService = bruteforceProtectionService;
        this.webRequestProperties = webRequestProperties;
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(
            @Valid @RequestBody LoginRequest req,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        String ip = ClientIpUtils.resolve(request, webRequestProperties.isTrustForwardedHeaders());
        bruteforceProtectionService.checkLoginAllowed(req.getUsername(), ip);

        SysUser user = userService.getByUsername(req.getUsername());
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            bruteforceProtectionService.onLoginFailure(req.getUsername(), ip);
            throw new ApiException(401, "Invalid username or password");
        }

        if (!passwordService.matches(req.getPassword(), user.getPassword())) {
            bruteforceProtectionService.onLoginFailure(req.getUsername(), ip);
            throw new ApiException(401, "Invalid username or password");
        }

        bruteforceProtectionService.onLoginSuccess(req.getUsername(), ip);

        UserAuthorityService.ResolvedAuthorities resolved = authorityService.resolve(user);

        String accessToken = jwtTokenService.issueAccessToken(user, resolved.roles(), resolved.authorities());

        RefreshTokenService.IssuedRefreshToken refresh = refreshTokenService.issue(user.getId());
        response.addHeader(HttpHeaders.SET_COOKIE, buildRefreshCookie(refresh.cookieValue()).toString());

        return ApiResponse.ok(new LoginResponse(accessToken));
    }

    @PostMapping("/logout")
    public ApiResponse<Boolean> logout(HttpServletRequest request, HttpServletResponse response) {
        String refreshCookie = readCookie(request, securityProperties.getRefresh().getCookieName());
        refreshTokenService.revoke(refreshCookie);
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
        return ApiResponse.ok(true);
    }

    /**
     * 刷新 accessToken：
     * - refresh token 通过 HttpOnly Cookie 传递
     * - 成功后会旋转 refresh token，并返回新的 accessToken（纯字符串）
     */
    @PostMapping("/refresh")
    public ResponseEntity<String> refresh(HttpServletRequest request, HttpServletResponse response) {
        String ip = ClientIpUtils.resolve(request, webRequestProperties.isTrustForwardedHeaders());
        bruteforceProtectionService.checkRefreshAllowed(ip);

        String refreshCookie = readCookie(request, securityProperties.getRefresh().getCookieName());

        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotate(refreshCookie);
        SysUser user = userService.getById(rotated.userId());
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new ApiException(401, "Unauthorized");
        }

        UserAuthorityService.ResolvedAuthorities resolved = authorityService.resolve(user);
        String accessToken = jwtTokenService.issueAccessToken(user, resolved.roles(), resolved.authorities());

        response.addHeader(HttpHeaders.SET_COOKIE, buildRefreshCookie(rotated.issued().cookieValue()).toString());
        return ResponseEntity.ok(accessToken);
    }

    @GetMapping("/codes")
    public ApiResponse<List<String>> accessCodes(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new ApiException(401, "Unauthorized");
        }

        List<String> auth = jwt.getClaimAsStringList(securityProperties.getJwt().getAuthoritiesClaim());
        if (auth == null) {
            return ApiResponse.ok(List.of());
        }

        Set<String> distinct = new LinkedHashSet<>();
        for (String a : auth) {
            if (a == null || a.isBlank()) {
                continue;
            }
            if (a.startsWith("ROLE_")) {
                continue;
            }
            if (a.startsWith("menu:")) {
                continue;
            }
            distinct.add(a);
        }

        return ApiResponse.ok(distinct.stream().toList());
    }

    private ResponseCookie buildRefreshCookie(String value) {
        return ResponseCookie.from(securityProperties.getRefresh().getCookieName(), value == null ? "" : value)
                .httpOnly(true)
                .secure(securityProperties.getRefresh().isCookieSecure())
                .path(securityProperties.getRefresh().getCookiePath())
                .maxAge(securityProperties.getRefresh().getTtl())
                .sameSite(securityProperties.getRefresh().getCookieSameSite())
                .build();
    }

    private ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(securityProperties.getRefresh().getCookieName(), "")
                .httpOnly(true)
                .secure(securityProperties.getRefresh().isCookieSecure())
                .path(securityProperties.getRefresh().getCookiePath())
                .maxAge(0)
                .sameSite(securityProperties.getRefresh().getCookieSameSite())
                .build();
    }

    private String readCookie(HttpServletRequest request, String name) {
        if (request == null || name == null || name.isBlank()) {
            return null;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (c != null && name.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}
