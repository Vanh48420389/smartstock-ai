package com.smartstock.common.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageConfigTest {

    private final FileStorageConfig config = new FileStorageConfig();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"local", "LOCAL", " Local "})
    void fileStorageService_selectsLocalCaseInsensitively(String provider) {
        StorageProperties properties = new StorageProperties(provider, "./uploads");

        FileStorageService service = config.fileStorageService(properties, objectMapper);

        assertThat(service).isInstanceOf(LocalFileStorageService.class);
    }

    @Test
    void fileStorageService_defaultsBlankProviderToLocal() {
        StorageProperties properties = new StorageProperties("   ", "./uploads");

        FileStorageService service = config.fileStorageService(properties, objectMapper);

        assertThat(service).isInstanceOf(LocalFileStorageService.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cloudinary", "CLOUDINARY", " cloudinary "})
    void fileStorageService_selectsCloudinaryCaseInsensitively(String provider) {
        StorageProperties properties = new StorageProperties(
                provider,
                "./uploads",
                new StorageProperties.Cloudinary("MyShop", "api-key", "api-secret", "smartstock/receipts")
        );

        FileStorageService service = config.fileStorageService(properties, objectMapper);

        assertThat(service).isInstanceOf(CloudinaryFileStorageService.class);
    }

    @Test
    void fileStorageService_failsFastOnUnknownProvider() {
        StorageProperties properties = new StorageProperties("S3", "./uploads");

        assertThatThrownBy(() -> config.fileStorageService(properties, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported app.storage.provider: S3");
    }

    @Test
    void fileStorageService_failsFastWhenCloudinarySelectedWithoutCredentials() {
        StorageProperties properties = new StorageProperties(" cloudinary ", "./uploads");

        assertThatThrownBy(() -> config.fileStorageService(properties, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_CLOUD_NAME");
    }
}
