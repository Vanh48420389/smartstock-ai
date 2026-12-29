package com.smartstock.common.storage;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Local filesystem implementation of {@link FileStorageService} with UUID filenames
 * and strict path-traversal protection against escaping the configured root directory.
 */
@Service
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "LOCAL", matchIfMissing = true)
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);
    private static final Pattern SAFE_EXTENSION_PATTERN = Pattern.compile("^[a-z0-9]{1,10}$");

    private final Path baseDir;

    public LocalFileStorageService(StorageProperties storageProperties) {
        this.baseDir = Paths.get(storageProperties.localDir()).toAbsolutePath().normalize();
    }

    @Override
    public String store(byte[] content, String extension) {
        if (content == null || content.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Nội dung file lưu trữ không được để trống");
        }
        String safeExtension = normalizeExtension(extension);
        String filename = UUID.randomUUID() + "." + safeExtension;
        Path target = resolveSafePath(filename);

        try {
            Files.createDirectories(baseDir);
            Files.write(target, content);
            return filename;
        } catch (IOException ex) {
            throw new UncheckedIOException("Không thể lưu file hóa đơn vào thư mục lưu trữ", ex);
        }
    }

    @Override
    public byte[] load(String storagePath) {
        Path target = resolveSafePath(storagePath);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy file hóa đơn");
        }

        try {
            Path realBase = baseDir.toRealPath();
            Path realTarget = target.toRealPath();
            if (!realTarget.startsWith(realBase) || realTarget.equals(realBase)) {
                throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ");
            }
            return Files.readAllBytes(realTarget);
        } catch (IOException ex) {
            throw new UncheckedIOException("Không thể đọc file hóa đơn từ thư mục lưu trữ", ex);
        }
    }

    @Override
    public void deleteIfExists(String storagePath) {
        Path target = resolveSafePath(storagePath);
        try {
            Path parent = target.getParent();
            if (Files.exists(baseDir) && parent != null && Files.exists(parent)) {
                Path realBase = baseDir.toRealPath();
                Path realParent = parent.toRealPath();
                if (!realParent.startsWith(realBase)) {
                    throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ");
                }
            }
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("Failed to delete stored file '{}': {}", storagePath, ex.getClass().getSimpleName());
        }
    }

    private String normalizeExtension(String extension) {
        if (extension == null || extension.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Phần mở rộng file không hợp lệ");
        }
        String normalized = extension.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith(".")) {
            normalized = normalized.substring(1);
        }
        if (!SAFE_EXTENSION_PATTERN.matcher(normalized).matches()) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Phần mở rộng file không hợp lệ");
        }
        return normalized;
    }

    private Path resolveSafePath(String storagePath) {
        if (storagePath == null || storagePath.isBlank()
                || storagePath.indexOf('\0') >= 0
                || storagePath.contains("\\")
                || storagePath.contains("..")) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ");
        }

        Path candidate;
        try {
            candidate = Paths.get(storagePath);
        } catch (InvalidPathException ex) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ", ex);
        }

        if (candidate.isAbsolute()) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ");
        }

        Path resolved = baseDir.resolve(candidate).normalize();
        if (!resolved.startsWith(baseDir) || resolved.equals(baseDir)) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ không hợp lệ");
        }
        return resolved;
    }
}
