package com.ehr.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.ehr.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 应用内防暴力（限流 + 锁定）。
 *
 * <p>注意：该实现为单实例内存存储。生产多实例建议前置网关/WAF 统一限流，
 * 或改造为 Redis 等分布式存储实现一致性。</p>
 */
@Service
public class BruteforceProtectionService {
    private static final String MSG_TOO_MANY = "Too many attempts, please try later";

    private final EhrBruteforceProperties props;
    private final Clock clock;

    // login: lockout per username
    private final Map<String, LoginFailureState> loginFailuresByUser = new ConcurrentHashMap<>();

    // generic fixed-window counters
    private final Map<String, FixedWindowCounter> counters = new ConcurrentHashMap<>();

    @Autowired
    public BruteforceProtectionService(EhrBruteforceProperties props) {
        this(props, Clock.systemUTC());
    }

    BruteforceProtectionService(EhrBruteforceProperties props, Clock clock) {
        this.props = props;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 登录入口检查：
     * - per IP / per username 限流
     * - per username 锁定（失败次数达到阈值）
     */
    public void checkLoginAllowed(String username, String ip) {
        if (!props.isEnabled()) {
            return;
        }

        Instant now = clock.instant();

        // 1) lockout (per user)
        String userKey = normalizeUser(username);
        if (StringUtils.hasText(userKey)) {
            LoginFailureState state = loginFailuresByUser.get(userKey);
            if (state != null && state.lockedUntil != null && now.isBefore(state.lockedUntil)) {
                throw new ApiException(429, MSG_TOO_MANY);
            }
        }

        // 2) rate limit (per ip + per user)
        String ipKey = normalizeIp(ip);
        EhrBruteforceProperties.Login login = props.getLogin();
        if (login.getMaxRequestsPerIp() > 0 && login.getIpWindow() != null && StringUtils.hasText(ipKey)) {
            consumeOrThrow("login:ip:" + ipKey, login.getMaxRequestsPerIp(), login.getIpWindow(), now);
        }
        if (login.getMaxRequestsPerUser() > 0 && login.getUserWindow() != null && StringUtils.hasText(userKey)) {
            consumeOrThrow("login:user:" + userKey, login.getMaxRequestsPerUser(), login.getUserWindow(), now);
        }
    }

    /**
     * 登录失败：累积失败次数，达到阈值后锁定。
     */
    public void onLoginFailure(String username) {
        onLoginFailure(username, null);
    }

    public void onLoginFailure(String username, String ip) {
        if (!props.isEnabled()) {
            return;
        }

        String userKey = normalizeUser(username);
        if (!StringUtils.hasText(userKey)) {
            return;
        }

        Instant now = clock.instant();
        EhrBruteforceProperties.Login login = props.getLogin();
        int maxFailures = Math.max(1, login.getMaxFailures());
        Duration window = login.getFailureWindow() == null ? Duration.ofMinutes(15) : login.getFailureWindow();
        Duration lockDuration = login.getLockDuration() == null ? Duration.ofMinutes(15) : login.getLockDuration();

        loginFailuresByUser.compute(userKey, (k, old) -> {
            LoginFailureState st = old == null ? new LoginFailureState() : old;
            st.lastSeen = now;

            // expired / reset window
            if (st.firstFailureAt == null || now.isAfter(st.firstFailureAt.plus(window))) {
                st.firstFailureAt = now;
                st.failures = 0;
                st.lockedUntil = null;
            }

            // if previously locked but already expired, reset
            if (st.lockedUntil != null && now.isAfter(st.lockedUntil)) {
                st.lockedUntil = null;
                st.firstFailureAt = now;
                st.failures = 0;
            }

            st.failures++;
            if (st.failures >= maxFailures) {
                st.lockedUntil = now.plus(lockDuration);
                // reset counters after locking to avoid long-lived state
                st.failures = 0;
                st.firstFailureAt = now;
            }

            // best-effort cleanup to prevent unbounded growth
            cleanupLoginMap(now);
            return st;
        });
    }

    /**
     * 登录成功：清除该用户失败状态（避免后续误锁）。
     */
    public void onLoginSuccess(String username) {
        onLoginSuccess(username, null);
    }

    public void onLoginSuccess(String username, String ip) {
        if (!props.isEnabled()) {
            return;
        }
        String userKey = normalizeUser(username);
        if (!StringUtils.hasText(userKey)) {
            return;
        }
        loginFailuresByUser.remove(userKey);
    }

    /**
     * refresh 入口检查：按 IP 限流。
     */
    public void checkRefreshAllowed(String ip) {
        if (!props.isEnabled()) {
            return;
        }
        Instant now = clock.instant();
        String ipKey = normalizeIp(ip);
        if (!StringUtils.hasText(ipKey)) {
            return;
        }
        EhrBruteforceProperties.Refresh refresh = props.getRefresh();
        if (refresh.getMaxRequestsPerIp() > 0 && refresh.getIpWindow() != null) {
            consumeOrThrow("refresh:ip:" + ipKey, refresh.getMaxRequestsPerIp(), refresh.getIpWindow(), now);
        }
    }

    private void consumeOrThrow(String key, int maxRequests, Duration window, Instant now) {
        if (maxRequests <= 0) {
            return;
        }
        Duration safeWindow = window == null ? Duration.ofMinutes(1) : window;

        FixedWindowCounter counter = counters.compute(key, (k, old) -> {
            FixedWindowCounter c = old == null ? new FixedWindowCounter(now, 0) : old;
            if (c.windowStart == null || now.isAfter(c.windowStart.plus(safeWindow))) {
                c.windowStart = now;
                c.count = 0;
            }
            c.count++;
            c.lastSeen = now;
            // best-effort cleanup
            cleanupCounters(now);
            return c;
        });

        if (counter.count > maxRequests) {
            throw new ApiException(429, MSG_TOO_MANY);
        }
    }

    private void cleanupLoginMap(Instant now) {
        // O(n) best-effort cleanup; triggered only on failures.
        // Keep it simple: remove entries idle for > 24h and not locked.
        Instant cutoff = now.minus(Duration.ofHours(24));
        if (loginFailuresByUser.size() < 2000) {
            for (Map.Entry<String, LoginFailureState> e : loginFailuresByUser.entrySet()) {
                LoginFailureState st = e.getValue();
                if (st == null) {
                    loginFailuresByUser.remove(e.getKey());
                    continue;
                }
                if (st.lockedUntil != null && now.isBefore(st.lockedUntil)) {
                    continue;
                }
                if (st.lastSeen != null && st.lastSeen.isBefore(cutoff)) {
                    loginFailuresByUser.remove(e.getKey());
                }
            }
        }
    }

    private void cleanupCounters(Instant now) {
        Instant cutoff = now.minus(Duration.ofHours(24));
        if (counters.size() < 5000) {
            for (Map.Entry<String, FixedWindowCounter> e : counters.entrySet()) {
                FixedWindowCounter c = e.getValue();
                if (c == null) {
                    counters.remove(e.getKey());
                    continue;
                }
                if (c.lastSeen != null && c.lastSeen.isBefore(cutoff)) {
                    counters.remove(e.getKey());
                }
            }
        }
    }

    private String normalizeIp(String ip) {
        if (!StringUtils.hasText(ip)) {
            return null;
        }
        return ip.trim();
    }

    private String normalizeUser(String username) {
        if (!StringUtils.hasText(username)) {
            return null;
        }
        return username.trim().toLowerCase();
    }

    private static final class LoginFailureState {
        Instant firstFailureAt;
        int failures;
        Instant lockedUntil;
        Instant lastSeen;
    }

    private static final class FixedWindowCounter {
        Instant windowStart;
        int count;
        Instant lastSeen;

        FixedWindowCounter(Instant windowStart, int count) {
            this.windowStart = windowStart;
            this.count = count;
            this.lastSeen = windowStart;
        }
    }
}

