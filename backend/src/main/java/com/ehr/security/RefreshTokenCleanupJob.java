package com.ehr.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!init & !test & !bootstrap")
public class RefreshTokenCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);

    private final RefreshTokenService refreshTokenService;

    public RefreshTokenCleanupJob(RefreshTokenService refreshTokenService) {
        this.refreshTokenService = refreshTokenService;
    }

    @Scheduled(
            fixedDelayString = "${ehr.security.refresh.cleanup.fixed-delay-ms:3600000}",
            initialDelayString = "${ehr.security.refresh.cleanup.initial-delay-ms:300000}"
    )
    public void cleanupExpiredRefreshTokens() {
        try {
            int deleted = refreshTokenService.cleanupExpiredTokens();
            if (deleted > 0) {
                log.info("Cleaned up {} expired refresh tokens", deleted);
            }
        } catch (Exception ex) {
            // Never fail the scheduler thread; just log for ops.
            log.error("Refresh token cleanup failed", ex);
        }
    }
}
