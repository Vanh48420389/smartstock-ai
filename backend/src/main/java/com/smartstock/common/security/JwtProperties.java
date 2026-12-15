package com.smartstock.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * Strongly-typed JWT configuration properties bound from {@code app.jwt.*}.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        long accessExpirationSeconds,
        long refreshExpirationSeconds
) {
    private static final int MIN_HMAC_KEY_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_HMAC_KEY_BYTES) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes (256 bits) for HS256 signing");
        }
        if (accessExpirationSeconds <= 0) {
            throw new IllegalStateException("app.jwt.access-expiration-seconds must be positive");
        }
        if (refreshExpirationSeconds <= 0) {
            throw new IllegalStateException("app.jwt.refresh-expiration-seconds must be positive");
        }
    }
}
