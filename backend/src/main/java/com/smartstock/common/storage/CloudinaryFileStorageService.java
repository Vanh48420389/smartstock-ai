package com.smartstock.common.storage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cloudinary REST API implementation of {@link FileStorageService} using pure Spring {@link RestClient}
 * with signed SHA-1 uploads/deletions and strict SSRF host/path validation on downloads.
 */
public class CloudinaryFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryFileStorageService.class);

    static final String STORAGE_PREFIX = "cloudinary:";
    private static final String API_BASE_URL = "https://api.cloudinary.com/v1_1";
    private static final String ALLOWED_DELIVERY_HOST = "res.cloudinary.com";
    private static final int MAX_STORAGE_PATH_LENGTH = 500;
    private static final int CONNECT_TIMEOUT_SECONDS = 10;
    private static final int READ_TIMEOUT_SECONDS = 30;
    private static final Pattern SAFE_EXTENSION_PATTERN = Pattern.compile("^[a-z0-9]{1,10}$");
    private static final Pattern SAFE_CLOUD_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,100}$");

    private final StorageProperties.Cloudinary cloudinary;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public CloudinaryFileStorageService(StorageProperties storageProperties, ObjectMapper objectMapper) {
        this(storageProperties, createRestClient(), objectMapper);
    }

    CloudinaryFileStorageService(
            StorageProperties storageProperties,
            RestClient restClient,
            ObjectMapper objectMapper
    ) {
        this.cloudinary = storageProperties.cloudinary();
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        requireConfiguredCredentials();
    }

    private static RestClient createRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(READ_TIMEOUT_SECONDS));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public String store(byte[] content, String extension) {
        if (content == null || content.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Nội dung file lưu trữ không được để trống");
        }
        String safeExtension = normalizeExtension(extension);
        requireConfiguredCredentials();

        String fileId = UUID.randomUUID().toString();
        String folder = cloudinary.folder();
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        Map<String, String> signedParams = new TreeMap<>();
        if (!folder.isEmpty()) {
            signedParams.put("folder", folder);
        }
        signedParams.put("public_id", fileId);
        signedParams.put("timestamp", timestamp);
        String signature = sign(signedParams, cloudinary.apiSecret());

        ByteArrayResource fileResource = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileId + "." + safeExtension;
            }
        };

        MultiValueMap<String, Object> multipartBody = new LinkedMultiValueMap<>();
        multipartBody.add("file", fileResource);
        multipartBody.add("api_key", cloudinary.apiKey());
        if (!folder.isEmpty()) {
            multipartBody.add("folder", folder);
        }
        multipartBody.add("public_id", fileId);
        multipartBody.add("timestamp", timestamp);
        multipartBody.add("signature", signature);

        String uploadUrl = API_BASE_URL + "/" + cloudinary.cloudName() + "/image/upload";
        String responseBody;
        try {
            responseBody = restClient.post()
                    .uri(uploadUrl)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(multipartBody)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException ex) {
            log.warn("Cloudinary upload failed with HTTP {}", ex.getStatusCode().value());
            throw new UncheckedIOException(
                    "Không thể tải file hóa đơn lên Cloudinary (HTTP " + ex.getStatusCode().value() + ")",
                    new IOException("Cloudinary HTTP error")
            );
        } catch (ResourceAccessException ex) {
            log.warn("Cloudinary upload network error: {}", ex.getClass().getSimpleName());
            throw new UncheckedIOException("Không thể kết nối tới Cloudinary để lưu file hóa đơn", new IOException(ex));
        }

        if (responseBody == null || responseBody.isBlank()) {
            throw new UncheckedIOException(
                    "Cloudinary trả về phản hồi rỗng khi tải file",
                    new IOException("Empty Cloudinary response")
            );
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(responseBody);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to parse Cloudinary upload JSON response");
            throw new UncheckedIOException("Phản hồi Cloudinary không hợp lệ", new IOException(ex));
        }

        String defaultPublicId = folder.isEmpty() ? fileId : folder + "/" + fileId;
        String publicId = root.path("public_id").asText("").trim();
        if (publicId.isEmpty()) {
            publicId = defaultPublicId;
        }

        String secureUrl = root.path("secure_url").asText("").trim();
        try {
            validateCloudinaryUrl(secureUrl, cloudinary.cloudName());
        } catch (RuntimeException ex) {
            cleanupUploadedAssetBestEffort(publicId);
            throw ex;
        }

        if (!isSafePublicId(publicId)) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Mã định danh Cloudinary trả về không hợp lệ");
        }

        String storageRef = STORAGE_PREFIX + publicId + "|" + secureUrl;
        if (storageRef.length() > MAX_STORAGE_PATH_LENGTH) {
            cleanupUploadedAssetBestEffort(publicId);
            throw new UncheckedIOException(
                    "Đường dẫn lưu trữ Cloudinary vượt quá giới hạn cho phép",
                    new IOException("Storage reference exceeds " + MAX_STORAGE_PATH_LENGTH + " chars")
            );
        }
        return storageRef;
    }

    @Override
    public byte[] load(String storagePath) {
        requireConfiguredCredentials();
        CloudinaryRef ref = parseStorageRef(storagePath);
        URI validatedUri = validateCloudinaryUrl(ref.secureUrl(), cloudinary.cloudName());

        try {
            byte[] content = restClient.get()
                    .uri(validatedUri)
                    .retrieve()
                    .body(byte[].class);
            if (content == null || content.length == 0) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy file hóa đơn");
            }
            return content;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy file hóa đơn");
            }
            log.warn("Cloudinary download failed with HTTP {} for publicId={}", ex.getStatusCode().value(), ref.publicId());
            throw new UncheckedIOException(
                    "Không thể tải file hóa đơn từ Cloudinary (HTTP " + ex.getStatusCode().value() + ")",
                    new IOException("Cloudinary download error")
            );
        } catch (ResourceAccessException ex) {
            log.warn("Cloudinary download network error for publicId={}: {}", ref.publicId(), ex.getClass().getSimpleName());
            throw new UncheckedIOException("Không thể kết nối tới Cloudinary để đọc file hóa đơn", new IOException(ex));
        }
    }

    @Override
    public void deleteIfExists(String storagePath) {
        requireConfiguredCredentials();
        CloudinaryRef ref = parseStorageRef(storagePath);
        destroyAsset(ref.publicId());
    }

    private void cleanupUploadedAssetBestEffort(String publicId) {
        if (!isSafePublicId(publicId)) {
            log.warn("Skipping Cloudinary orphan cleanup for unsafe public_id");
            return;
        }
        try {
            destroyAsset(publicId);
        } catch (RuntimeException ex) {
            log.warn("Failed best-effort Cloudinary orphan cleanup for '{}': {}", publicId, ex.getClass().getSimpleName());
        }
    }

    private void destroyAsset(String publicId) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        Map<String, String> signedParams = new TreeMap<>();
        signedParams.put("public_id", publicId);
        signedParams.put("timestamp", timestamp);
        String signature = sign(signedParams, cloudinary.apiSecret());

        MultiValueMap<String, String> formBody = new LinkedMultiValueMap<>();
        formBody.add("public_id", publicId);
        formBody.add("timestamp", timestamp);
        formBody.add("api_key", cloudinary.apiKey());
        formBody.add("signature", signature);

        String destroyUrl = API_BASE_URL + "/" + cloudinary.cloudName() + "/image/destroy";
        try {
            restClient.post()
                    .uri(destroyUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formBody)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException ex) {
            log.warn("Failed to delete Cloudinary asset '{}' (HTTP {})", publicId, ex.getStatusCode().value());
        } catch (ResourceAccessException ex) {
            log.warn("Failed to delete Cloudinary asset '{}': {}", publicId, ex.getClass().getSimpleName());
        }
    }

    private void requireConfiguredCredentials() {
        if (cloudinary.cloudName().isEmpty()
                || cloudinary.apiKey().isEmpty()
                || cloudinary.apiSecret().isEmpty()) {
            throw new IllegalStateException(
                    "Cloudinary storage requires CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, and CLOUDINARY_API_SECRET"
            );
        }
        if (!SAFE_CLOUD_NAME_PATTERN.matcher(cloudinary.cloudName()).matches()) {
            throw new IllegalStateException("Invalid CLOUDINARY_CLOUD_NAME format");
        }
    }

    private CloudinaryRef parseStorageRef(String storagePath) {
        if (storagePath == null || !storagePath.startsWith(STORAGE_PREFIX)) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ Cloudinary không hợp lệ");
        }
        String remainder = storagePath.substring(STORAGE_PREFIX.length());
        int separatorIndex = remainder.indexOf('|');
        if (separatorIndex <= 0 || separatorIndex >= remainder.length() - 1) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ Cloudinary không hợp lệ");
        }
        if (remainder.indexOf('|', separatorIndex + 1) >= 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Đường dẫn lưu trữ Cloudinary không hợp lệ");
        }

        String publicId = remainder.substring(0, separatorIndex).trim();
        String secureUrl = remainder.substring(separatorIndex + 1).trim();
        if (!isSafePublicId(publicId)) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Mã định danh Cloudinary không hợp lệ");
        }
        return new CloudinaryRef(publicId, secureUrl);
    }

    private URI validateCloudinaryUrl(String rawUrl, String expectedCloudName) {
        if (rawUrl == null || rawUrl.isBlank() || rawUrl.indexOf('\0') >= 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "URL lưu trữ Cloudinary không hợp lệ");
        }

        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "URL lưu trữ Cloudinary không hợp lệ", ex);
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        int port = uri.getPort();
        String rawPath = uri.getRawPath();

        if (scheme == null || !"https".equalsIgnoreCase(scheme)
                || uri.getRawUserInfo() != null
                || host == null || !ALLOWED_DELIVERY_HOST.equalsIgnoreCase(host)
                || (port != -1 && port != 443)
                || rawPath == null || rawPath.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "URL lưu trữ Cloudinary không được phép");
        }

        String lowerPath = rawPath.toLowerCase(Locale.ROOT);
        String expectedPrefix = "/" + expectedCloudName.toLowerCase(Locale.ROOT) + "/";
        if (!lowerPath.startsWith(expectedPrefix)
                || rawPath.contains("..")
                || rawPath.contains("\\")
                || lowerPath.contains("%2e")
                || lowerPath.contains("%2f")
                || lowerPath.contains("%5c")
                || !uri.normalize().getRawPath().equals(rawPath)) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "URL lưu trữ Cloudinary không thuộc tài khoản đã cấu hình");
        }

        return uri;
    }

    private static boolean isSafePublicId(String publicId) {
        return publicId != null
                && !publicId.isBlank()
                && publicId.indexOf('\0') < 0
                && !publicId.contains("..")
                && !publicId.contains("\\")
                && !publicId.contains("|")
                && !publicId.startsWith("/")
                && !publicId.endsWith("/");
    }

    private static String normalizeExtension(String extension) {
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

    private static String sign(Map<String, String> sortedParams, String apiSecret) {
        String stringToSign = sortedParams.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&")) + apiSecret;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(stringToSign.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 algorithm unavailable", ex);
        }
    }

    private record CloudinaryRef(String publicId, String secureUrl) {
    }
}
