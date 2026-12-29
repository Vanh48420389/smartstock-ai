package com.smartstock.module.ai.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.slf4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Shared resilience, timeout {@link RestClient} construction, JSON deserialization, and
 * Jakarta Bean Validation helpers for AI provider clients.
 */
final class AiClientSupport {

    private static final int MAX_CONNECT_TIMEOUT_SECONDS = 10;
    private static final Validator VALIDATOR = buildValidator();

    private AiClientSupport() {
    }

    private static Validator buildValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        return factory.getValidator();
    }

    static RestClient createRestClient(int timeoutSeconds) {
        int safeTimeout = Math.max(1, timeoutSeconds);
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(MAX_CONNECT_TIMEOUT_SECONDS, safeTimeout)))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(safeTimeout));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    static String buildVisionUserPrompt(String userNote) {
        String basePrompt = "Hãy trích xuất toàn bộ dữ liệu từ ảnh hóa đơn nhập kho này theo đúng JSON Schema.";
        if (userNote == null || userNote.isBlank()) {
            return basePrompt;
        }
        return basePrompt + " Ghi chú từ người dùng: " + userNote.trim();
    }

    static void requireApiKey(String apiKey, String providerName, String envVarName) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Chưa cấu hình " + envVarName + " cho nhà cung cấp " + providerName
            );
        }
    }

    static String executeWithRetry(
            String providerName,
            String operation,
            int retryMaxAttempts,
            long retryBackoffMs,
            Logger log,
            Supplier<String> httpCall
    ) {
        int maxAttempts = 1 + Math.max(0, retryMaxAttempts);
        long backoffMs = Math.max(0L, retryBackoffMs);

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                String body = httpCall.get();
                if (body == null || body.isBlank()) {
                    throw new BusinessException(
                            ErrorCode.AI_PROVIDER_ERROR,
                            providerName + " trả về phản hồi rỗng"
                    );
                }
                return body;
            } catch (RestClientResponseException ex) {
                int statusCode = ex.getStatusCode().value();
                boolean retryable = statusCode == HttpStatus.TOO_MANY_REQUESTS.value()
                        || ex.getStatusCode().is5xxServerError();
                log.warn(
                        "AI call failed: provider={}, op={}, attempt={}/{}, status={}",
                        providerName, operation, attempt, maxAttempts, statusCode
                );
                if (!retryable || attempt == maxAttempts) {
                    throw new BusinessException(
                            ErrorCode.AI_PROVIDER_ERROR,
                            "Lỗi từ nhà cung cấp AI " + providerName + " (HTTP " + statusCode + ")"
                    );
                }
                sleepBeforeRetry(backoffMs, providerName);
            } catch (ResourceAccessException ex) {
                log.warn(
                        "AI network error: provider={}, op={}, attempt={}/{}, error={}",
                        providerName, operation, attempt, maxAttempts, ex.getClass().getSimpleName()
                );
                if (attempt == maxAttempts) {
                    throw new BusinessException(
                            ErrorCode.AI_PROVIDER_ERROR,
                            "Không thể kết nối hoặc quá thời gian chờ tới " + providerName
                    );
                }
                sleepBeforeRetry(backoffMs, providerName);
            }
        }

        throw new BusinessException(
                ErrorCode.AI_PROVIDER_ERROR,
                "Không thể hoàn tất yêu cầu tới nhà cung cấp AI " + providerName
        );
    }

    static <T> T parseAndValidate(
            ObjectMapper objectMapper,
            String rawJsonText,
            Class<T> targetClass,
            String providerName,
            Logger log
    ) {
        if (rawJsonText == null || rawJsonText.isBlank()) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    providerName + " trả về nội dung JSON rỗng"
            );
        }

        T parsed;
        try {
            parsed = objectMapper.readerFor(targetClass)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(rawJsonText);
        } catch (JsonProcessingException ex) {
            log.warn("AI JSON parse failure: provider={}, target={}", providerName, targetClass.getSimpleName());
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Dữ liệu JSON từ " + providerName + " không đúng định dạng yêu cầu"
            );
        }

        if (parsed == null) {
            log.warn("AI JSON null payload: provider={}, target={}", providerName, targetClass.getSimpleName());
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Dữ liệu JSON từ " + providerName + " rỗng (null)"
            );
        }

        Set<ConstraintViolation<T>> violations = VALIDATOR.validate(parsed);
        if (!violations.isEmpty()) {
            String invalidFields = violations.stream()
                    .map(v -> v.getPropertyPath().toString())
                    .sorted()
                    .collect(Collectors.joining(", "));
            log.warn("AI schema validation failure: provider={}, fields=[{}]", providerName, invalidFields);
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Dữ liệu từ " + providerName + " vi phạm ràng buộc kiểm tra: " + invalidFields
            );
        }

        return parsed;
    }

    static JsonNode parseEnvelope(ObjectMapper objectMapper, String rawBody, String providerName, Logger log) {
        try {
            return objectMapper.readTree(rawBody);
        } catch (JsonProcessingException ex) {
            log.warn("AI envelope parse failure: provider={}", providerName);
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Không thể đọc phản hồi từ " + providerName
            );
        }
    }

    static String serializeInput(ObjectMapper objectMapper, Object payload, String providerName) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Không thể chuẩn bị dữ liệu đầu vào gửi tới " + providerName
            );
        }
    }

    static Integer readNullableInt(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.canConvertToInt()) {
            return null;
        }
        return node.asInt();
    }

    static int elapsedMs(long startNanos) {
        long ms = (System.nanoTime() - startNanos) / 1_000_000L;
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, ms));
    }

    private static void sleepBeforeRetry(long backoffMs, String providerName) {
        if (backoffMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Yêu cầu tới " + providerName + " bị gián đoạn khi thử lại"
            );
        }
    }
}
