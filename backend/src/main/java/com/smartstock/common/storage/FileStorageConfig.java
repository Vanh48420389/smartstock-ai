package com.smartstock.common.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selects the active {@link FileStorageService} implementation using the normalized
 * {@link StorageProperties#provider()} value so {@code STORAGE_PROVIDER} matching is
 * case-insensitive and whitespace-tolerant.
 */
@Configuration
public class FileStorageConfig {

    @Bean
    public FileStorageService fileStorageService(
            StorageProperties storageProperties,
            ObjectMapper objectMapper
    ) {
        return switch (storageProperties.provider()) {
            case "LOCAL" -> new LocalFileStorageService(storageProperties);
            case "CLOUDINARY" -> new CloudinaryFileStorageService(storageProperties, objectMapper);
            default -> throw new IllegalStateException(
                    "Unsupported app.storage.provider: " + storageProperties.provider()
                            + " (supported values: LOCAL, CLOUDINARY)"
            );
        };
    }
}
