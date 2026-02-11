package com.ehr.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 一次性 bootstrap 配置（仅在 bootstrap profile 下使用）。
 */
@Component
@ConfigurationProperties(prefix = "ehr.bootstrap")
public class EhrBootstrapProperties {
    private final Admin admin = new Admin();

    public Admin getAdmin() {
        return admin;
    }

    public static class Admin {
        /** 首个管理员用户名（默认 admin） */
        private String username = "admin";
        /** 首个管理员密码（必须提供；会被 BCrypt 后落库） */
        private String password;
        private String realName = "Super Admin";
        private String email = "admin@example.com";
        private String homePath = "/workspace";

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getRealName() {
            return realName;
        }

        public void setRealName(String realName) {
            this.realName = realName;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getHomePath() {
            return homePath;
        }

        public void setHomePath(String homePath) {
            this.homePath = homePath;
        }
    }
}

