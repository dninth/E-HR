package com.ehr.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 防暴力配置（应用内）。
 *
 * <p>说明：</p>
 * <ul>
 *   <li>该实现为“单实例内存级”防护，适合开发/单机部署。</li>
 *   <li>生产多实例建议在网关/WAF 或 Redis 等分布式存储上实现统一限流/锁定。</li>
 * </ul>
 */
@Component
@ConfigurationProperties(prefix = "ehr.security.bruteforce")
public class EhrBruteforceProperties {
    /** 是否启用 */
    private boolean enabled = true;

    private final Login login = new Login();
    private final Refresh refresh = new Refresh();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Login getLogin() {
        return login;
    }

    public Refresh getRefresh() {
        return refresh;
    }

    public static class Login {
        /** 失败次数阈值（在 failureWindow 内）达到后锁定 */
        private int maxFailures = 10;
        /** 统计失败次数的时间窗 */
        private Duration failureWindow = Duration.ofMinutes(15);
        /** 锁定时长 */
        private Duration lockDuration = Duration.ofMinutes(15);

        /** 登录请求按 IP 限流（固定窗口） */
        private int maxRequestsPerIp = 60;
        private Duration ipWindow = Duration.ofMinutes(1);

        /** 登录请求按用户名限流（固定窗口） */
        private int maxRequestsPerUser = 30;
        private Duration userWindow = Duration.ofMinutes(1);

        public int getMaxFailures() {
            return maxFailures;
        }

        public void setMaxFailures(int maxFailures) {
            this.maxFailures = maxFailures;
        }

        public Duration getFailureWindow() {
            return failureWindow;
        }

        public void setFailureWindow(Duration failureWindow) {
            this.failureWindow = failureWindow;
        }

        public Duration getLockDuration() {
            return lockDuration;
        }

        public void setLockDuration(Duration lockDuration) {
            this.lockDuration = lockDuration;
        }

        public int getMaxRequestsPerIp() {
            return maxRequestsPerIp;
        }

        public void setMaxRequestsPerIp(int maxRequestsPerIp) {
            this.maxRequestsPerIp = maxRequestsPerIp;
        }

        public Duration getIpWindow() {
            return ipWindow;
        }

        public void setIpWindow(Duration ipWindow) {
            this.ipWindow = ipWindow;
        }

        public int getMaxRequestsPerUser() {
            return maxRequestsPerUser;
        }

        public void setMaxRequestsPerUser(int maxRequestsPerUser) {
            this.maxRequestsPerUser = maxRequestsPerUser;
        }

        public Duration getUserWindow() {
            return userWindow;
        }

        public void setUserWindow(Duration userWindow) {
            this.userWindow = userWindow;
        }
    }

    public static class Refresh {
        /** refresh 请求按 IP 限流（固定窗口） */
        private int maxRequestsPerIp = 120;
        private Duration ipWindow = Duration.ofMinutes(1);

        public int getMaxRequestsPerIp() {
            return maxRequestsPerIp;
        }

        public void setMaxRequestsPerIp(int maxRequestsPerIp) {
            this.maxRequestsPerIp = maxRequestsPerIp;
        }

        public Duration getIpWindow() {
            return ipWindow;
        }

        public void setIpWindow(Duration ipWindow) {
            this.ipWindow = ipWindow;
        }
    }
}

