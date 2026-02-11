package com.ehr.security;

import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.stereotype.Service;

@Service
public class PasswordService {
    /**
     * 密码存储使用 BCrypt（单向哈希），数据库中不允许出现明文密码。
     */
    public boolean matches(String rawPassword, String storedPasswordHash) {
        if (rawPassword == null || storedPasswordHash == null) {
            return false;
        }

        if (!isBcryptHash(storedPasswordHash)) {
            return false;
        }
        return BCrypt.checkpw(rawPassword, storedPasswordHash);
    }

    public String encode(String rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("rawPassword is null");
        }
        return BCrypt.hashpw(rawPassword, BCrypt.gensalt(10));
    }

    private boolean isBcryptHash(String storedPasswordHash) {
        return storedPasswordHash.startsWith("$2a$")
                || storedPasswordHash.startsWith("$2b$")
                || storedPasswordHash.startsWith("$2y$");
    }
}
