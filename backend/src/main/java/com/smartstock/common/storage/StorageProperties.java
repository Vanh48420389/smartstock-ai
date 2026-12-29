package com.smartstock.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

import java.util.Locale;

/**
 * Configuration properties bound from {@code app.storage.*}.
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String provider,
        String localDir,
        Cloudinary cloudinary
) {
    private static final String DEFAULT_CLOUDINARY_FOLDER = "smartstock/receipts";

    @ConstructorBinding
    public StorageProperties {
        provider = (provider == null || provider.isBlank()) ? "LOCAL" : provider.trim().toUpperCase(Locale.ROOT);
        localDir = (localDir == null || localDir.isBlank()) ? "./uploads" : localDir.trim();
        cloudinary = cloudinary == null
                ? new Cloudinary("", "", "", DEFAULT_CLOUDINARY_FOLDER)
                : cloudinary;
    }

    public StorageProperties(String provider, String localDir) {
        this(provider, localDir, null);
    }

    public record Cloudinary(
            String cloudName,
            String apiKey,
            String apiSecret,
            String folder
    ) {
        public Cloudinary {
            cloudName = cloudName == null ? "" : cloudName.trim();
            apiKey = apiKey == null ? "" : apiKey.trim();
            apiSecret = apiSecret == null ? "" : apiSecret.trim();
            folder = normalizeFolder(folder);
        }

        private static String normalizeFolder(String rawFolder) {
            if (rawFolder == null || rawFolder.isBlank()) {
                return DEFAULT_CLOUDINARY_FOLDER;
            }
            String normalized = rawFolder.trim().replace('\\', '/');
            while (normalized.startsWith("/")) {
                normalized = normalized.substring(1);
            }
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            return normalized.isEmpty() ? DEFAULT_CLOUDINARY_FOLDER : normalized;
        }

        @Override
        public String toString() {
            return "Cloudinary[cloudName=" + cloudName
                    + ", apiKey=***, apiSecret=***, folder=" + folder + "]";
        }
    }
}
