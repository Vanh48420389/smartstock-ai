package com.smartstock.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

/**
 * Configuration properties bound from {@code app.storage.*}.
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String provider,
        String localDir
) {
    public StorageProperties {
        provider = (provider == null || provider.isBlank()) ? "LOCAL" : provider.trim().toUpperCase(Locale.ROOT);
        localDir = (localDir == null || localDir.isBlank()) ? "./uploads" : localDir.trim();
    }
}
