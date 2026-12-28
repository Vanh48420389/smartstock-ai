package com.smartstock.common.storage;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.util.FileValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileValidatorAndStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void validateInvoiceImage_acceptsValidJpegIgnoringUntrustedClientMimeAndExtension() {
        byte[] jpegBytes = new byte[]{
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0,
                0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01
        };
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "../../evil/invoice.txt",
                "text/plain",
                jpegBytes
        );

        FileValidator.ValidatedImage validated = FileValidator.validateInvoiceImage(file);

        assertThat(validated.bytes()).isEqualTo(jpegBytes);
        assertThat(validated.mimeType()).isEqualTo("image/jpeg");
        assertThat(validated.extension()).isEqualTo("jpg");
        assertThat(validated.sizeBytes()).isEqualTo(jpegBytes.length);
        assertThat(validated.originalFileName()).isEqualTo("invoice.txt");
    }

    @Test
    void validateInvoiceImage_acceptsValidPngIgnoringUntrustedClientMime() {
        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "receipt.bin",
                "application/octet-stream",
                pngBytes
        );

        FileValidator.ValidatedImage validated = FileValidator.validateInvoiceImage(file);

        assertThat(validated.bytes()).isEqualTo(pngBytes);
        assertThat(validated.mimeType()).isEqualTo("image/png");
        assertThat(validated.extension()).isEqualTo("png");
        assertThat(validated.sizeBytes()).isEqualTo(pngBytes.length);
        assertThat(validated.originalFileName()).isEqualTo("receipt.bin");
    }

    @Test
    void validateInvoiceImage_acceptsValidWebp() {
        byte[] webpBytes = new byte[]{
                'R', 'I', 'F', 'F',
                0x24, 0x00, 0x00, 0x00,
                'W', 'E', 'B', 'P',
                'V', 'P', '8', ' '
        };
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "hoa-don.webp",
                "image/webp",
                webpBytes
        );

        FileValidator.ValidatedImage validated = FileValidator.validateInvoiceImage(file);

        assertThat(validated.bytes()).isEqualTo(webpBytes);
        assertThat(validated.mimeType()).isEqualTo("image/webp");
        assertThat(validated.extension()).isEqualTo("webp");
        assertThat(validated.sizeBytes()).isEqualTo(webpBytes.length);
        assertThat(validated.originalFileName()).isEqualTo("hoa-don.webp");
    }

    @Test
    void validateInvoiceImage_rejectsEmptyOrNullFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(empty))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);
    }

    @Test
    void validateInvoiceImage_rejectsFileLargerThan10Mb() {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        MockMultipartFile file = new MockMultipartFile("file", "huge.jpg", "image/jpeg", oversized);

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);
    }

    @Test
    void validateInvoiceImage_rejectsFakeJpgContainingHtmlOrExeOrIncompleteRiff() {
        MockMultipartFile fakeHtml = new MockMultipartFile(
                "file",
                "fake.jpg",
                "image/jpeg",
                "<html>not an image</html>".getBytes(StandardCharsets.UTF_8)
        );
        MockMultipartFile fakeExe = new MockMultipartFile(
                "file",
                "malware.png",
                "image/png",
                new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00}
        );
        MockMultipartFile fakeRiff = new MockMultipartFile(
                "file",
                "audio.webp",
                "image/webp",
                new byte[]{'R', 'I', 'F', 'F', 0x00, 0x00, 0x00, 0x00, 'W', 'A', 'V', 'E'}
        );

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(fakeHtml))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(fakeExe))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> FileValidator.validateInvoiceImage(fakeRiff))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);
    }

    @Test
    void localFileStorageService_storesWithUuidAndLoadsAndDeletesCleanly() {
        LocalFileStorageService storage = new LocalFileStorageService(new StorageProperties("LOCAL", tempDir.toString()));
        byte[] content = "sample-image-binary".getBytes(StandardCharsets.UTF_8);

        String storagePath = storage.store(content, "png");

        assertThat(storagePath).matches("^[0-9a-f\\-]{36}\\.png$");
        assertThat(Files.exists(tempDir.resolve(storagePath))).isTrue();
        assertThat(storage.load(storagePath)).isEqualTo(content);

        storage.deleteIfExists(storagePath);
        assertThat(Files.exists(tempDir.resolve(storagePath))).isFalse();

        // Deleting an already removed valid path should be a no-op
        storage.deleteIfExists(storagePath);
    }

    @Test
    void localFileStorageService_rejectsPathTraversalAndAbsolutePaths() {
        LocalFileStorageService storage = new LocalFileStorageService(new StorageProperties("LOCAL", tempDir.toString()));
        Path outsideAbsolute = tempDir.getParent().resolve("secret.txt").toAbsolutePath();

        assertThatThrownBy(() -> storage.load("../secret.txt"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storage.load("..\\secret.txt"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storage.load(outsideAbsolute.toString()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storage.deleteIfExists("../secret.txt"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storage.deleteIfExists(outsideAbsolute.toString()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storage.store(new byte[]{1, 2, 3}, "../jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);
    }

    @Test
    void localFileStorageService_throwsNotFoundForMissingFileInsideRoot() {
        LocalFileStorageService storage = new LocalFileStorageService(new StorageProperties("LOCAL", tempDir.toString()));

        assertThatThrownBy(() -> storage.load("00000000-0000-0000-0000-000000000000.jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }
}
