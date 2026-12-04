package com.localflow.global.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "localflow.auth")
public record AuthProperties(boolean required, String jwtSecret, Duration accessTokenTtl) {
    public AuthProperties {
        accessTokenTtl = accessTokenTtl == null ? Duration.ofHours(12) : accessTokenTtl;
        if (jwtSecret == null || jwtSecret.length() < 32) {
            throw new IllegalArgumentException("JWT_SECRET은 32자 이상이어야 합니다.");
        }
    }
}
