package com.ehr.util;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public final class DateTimeUtils {
    private static final DateTimeFormatter DEFAULT_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DateTimeUtils() {
    }

    /**
     * 统一使用 UTC 时间写入数据库，避免 JVM 时区与数据库连接时区不一致导致时间偏移。
     */
    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    public static String format(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        // DB / JDBC 约定：TIMESTAMP 在 session time_zone=UTC 下读取为“UTC 的 LocalDateTime”。
        // 对外展示时按 JVM 默认时区转换为本地时间，并统一输出 YYYY-MM-DD HH:mm:ss。
        LocalDateTime local = LocalDateTime.ofInstant(value.atOffset(ZoneOffset.UTC).toInstant(), ZoneId.systemDefault());
        return DEFAULT_FORMATTER.format(local);
    }
}
