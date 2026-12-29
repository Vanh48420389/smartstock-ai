package com.smartstock.common.util;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Arrays;

/**
 * Validates uploaded invoice images by file size and actual file signature (magic bytes),
 * ignoring untrusted client-provided MIME types and file extensions.
 */
public final class FileValidator {

    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;
    private static final int MAX_FILENAME_LENGTH = 255;

    private static final byte[] PNG_MAGIC = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };
    private static final byte[] RIFF_MAGIC = new byte[]{'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_MAGIC = new byte[]{'W', 'E', 'B', 'P'};

    private FileValidator() {
    }

    /**
     * Verified invoice image payload with canonical MIME type and extension derived from magic bytes.
     */
    public record ValidatedImage(
            byte[] bytes,
            String mimeType,
            String extension,
            long sizeBytes,
            String originalFileName
    ) {
    }

    /**
     * Validates that the uploaded multipart file is a non-empty JPEG, PNG, or WEBP image within 10MB.
     */
    public static ValidatedImage validateInvoiceImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "File ảnh hóa đơn không được để trống");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Kích thước file ảnh vượt quá giới hạn 10MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Không thể đọc nội dung file ảnh", ex);
        }

        if (bytes.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "File ảnh hóa đơn không được để trống");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Kích thước file ảnh vượt quá giới hạn 10MB");
        }

        ImageType detected = detectImageType(bytes);
        if (detected == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_FILE_FORMAT,
                    "Định dạng ảnh không hợp lệ. Chỉ chấp nhận JPEG, PNG hoặc WEBP"
            );
        }

        String sanitizedName = sanitizeFileName(file.getOriginalFilename(), detected.extension());
        return new ValidatedImage(bytes, detected.mimeType(), detected.extension(), bytes.length, sanitizedName);
    }

    private static ImageType detectImageType(byte[] bytes) {
        if (isJpeg(bytes)) {
            return new ImageType("image/jpeg", "jpg");
        }
        if (isPng(bytes)) {
            return new ImageType("image/png", "png");
        }
        if (isWebp(bytes)) {
            return new ImageType("image/webp", "webp");
        }
        return null;
    }

    private static boolean isJpeg(byte[] bytes) {
        return bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
    }

    private static boolean isPng(byte[] bytes) {
        if (bytes.length < PNG_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (bytes[i] != PNG_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isWebp(byte[] bytes) {
        return bytes.length >= 12
                && Arrays.equals(bytes, 0, 4, RIFF_MAGIC, 0, 4)
                && Arrays.equals(bytes, 8, 12, WEBP_MAGIC, 0, 4);
    }

    private static String sanitizeFileName(String rawName, String fallbackExtension) {
        String fallback = "invoice." + fallbackExtension;
        if (rawName == null || rawName.isBlank()) {
            return fallback;
        }

        String trimmed = rawName.trim();
        int lastSlash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String baseName = lastSlash >= 0 ? trimmed.substring(lastSlash + 1) : trimmed;

        StringBuilder cleaned = new StringBuilder(baseName.length());
        for (int i = 0; i < baseName.length(); i++) {
            char ch = baseName.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                cleaned.append(ch);
            }
        }

        String result = cleaned.toString().trim();
        if (result.isEmpty() || result.equals(".") || result.equals("..")) {
            return fallback;
        }
        if (result.length() > MAX_FILENAME_LENGTH) {
            return result.substring(0, MAX_FILENAME_LENGTH);
        }
        return result;
    }

    private record ImageType(String mimeType, String extension) {
    }
}
