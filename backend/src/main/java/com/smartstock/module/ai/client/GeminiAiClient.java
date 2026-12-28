package com.smartstock.module.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Primary {@link AiProviderClient} calling Google Gemini {@code generateContent} API
 * with {@code x-goog-api-key} header authentication and Native Structured Output ({@code responseSchema}).
 */
@Component
public class GeminiAiClient implements AiProviderClient {

    static final String PROVIDER_NAME = "GEMINI";
    private static final Logger log = LoggerFactory.getLogger(GeminiAiClient.class);
    private static final String API_KEY_HEADER = "x-goog-api-key";
    private static final BigDecimal VISION_TEMPERATURE = new BigDecimal("0.1");
    private static final BigDecimal ALERT_TEMPERATURE = new BigDecimal("0.2");

    private final AiProperties aiProperties;
    private final AiPromptLoader promptLoader;
    private final ObjectMapper objectMapper;
    private final RestClient visionRestClient;
    private final RestClient alertRestClient;

    @Autowired
    public GeminiAiClient(
            AiProperties aiProperties,
            AiPromptLoader promptLoader,
            ObjectMapper objectMapper
    ) {
        this(
                aiProperties,
                promptLoader,
                objectMapper,
                AiClientSupport.createRestClient(aiProperties.visionTimeoutSeconds()),
                AiClientSupport.createRestClient(aiProperties.alertTimeoutSeconds())
        );
    }

    GeminiAiClient(
            AiProperties aiProperties,
            AiPromptLoader promptLoader,
            ObjectMapper objectMapper,
            RestClient visionRestClient,
            RestClient alertRestClient
    ) {
        this.aiProperties = aiProperties;
        this.promptLoader = promptLoader;
        this.objectMapper = objectMapper;
        this.visionRestClient = visionRestClient;
        this.alertRestClient = alertRestClient;
    }

    @Override
    public AiCallResult<ExtractedInvoiceSchema> extractInvoiceFromImage(
            byte[] imageBytes,
            String mimeType,
            String userNote
    ) {
        AiProperties.GeminiProperties gemini = aiProperties.gemini();
        AiClientSupport.requireApiKey(gemini.apiKey(), PROVIDER_NAME, "GEMINI_API_KEY");

        if (imageBytes == null || imageBytes.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Dữ liệu ảnh gửi tới AI không được để trống");
        }

        Map<String, Object> inlineData = Map.of(
                "mimeType", mimeType,
                "data", Base64.getEncoder().encodeToString(imageBytes)
        );
        List<Map<String, Object>> userParts = List.of(
                Map.of("text", AiClientSupport.buildVisionUserPrompt(userNote)),
                Map.of("inlineData", inlineData)
        );

        Map<String, Object> payload = buildGenerateContentPayload(
                promptLoader.getReceiptVisionSystemPrompt(),
                userParts,
                VISION_TEMPERATURE,
                promptLoader.getReceiptVisionGeminiSchema()
        );

        return invokeAndParse(
                visionRestClient,
                gemini,
                "vision-extract",
                payload,
                ExtractedInvoiceSchema.class
        );
    }

    @Override
    public AiCallResult<LowStockAiOutputSchema> analyzeLowStock(LowStockAiInput input) {
        AiProperties.GeminiProperties gemini = aiProperties.gemini();
        AiClientSupport.requireApiKey(gemini.apiKey(), PROVIDER_NAME, "GEMINI_API_KEY");

        String inputJson = AiClientSupport.serializeInput(objectMapper, input, PROVIDER_NAME);
        List<Map<String, Object>> userParts = List.of(Map.of("text", inputJson));

        Map<String, Object> payload = buildGenerateContentPayload(
                promptLoader.getLowStockAlertSystemPrompt(),
                userParts,
                ALERT_TEMPERATURE,
                promptLoader.getLowStockAlertGeminiSchema()
        );

        return invokeAndParse(
                alertRestClient,
                gemini,
                "low-stock-alert",
                payload,
                LowStockAiOutputSchema.class
        );
    }

    private <T> AiCallResult<T> invokeAndParse(
            RestClient restClient,
            AiProperties.GeminiProperties gemini,
            String operation,
            Map<String, Object> payload,
            Class<T> responseType
    ) {
        String endpoint = gemini.baseUrl() + "/v1beta/models/" + gemini.model() + ":generateContent";
        String requestBody = AiClientSupport.serializeInput(objectMapper, payload, PROVIDER_NAME);
        long startNanos = System.nanoTime();

        String rawResponseBody = AiClientSupport.executeWithRetry(
                PROVIDER_NAME,
                operation,
                aiProperties.retryMaxAttempts(),
                aiProperties.retryBackoffMs(),
                log,
                () -> restClient.post()
                        .uri(endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(API_KEY_HEADER, gemini.apiKey())
                        .body(requestBody)
                        .retrieve()
                        .body(String.class)
        );

        JsonNode envelope = AiClientSupport.parseEnvelope(objectMapper, rawResponseBody, PROVIDER_NAME, log);
        String candidateText = extractCandidateText(envelope);
        T parsed = AiClientSupport.parseAndValidate(objectMapper, candidateText, responseType, PROVIDER_NAME, log);

        JsonNode usage = envelope.path("usageMetadata");
        Integer promptTokens = AiClientSupport.readNullableInt(usage.path("promptTokenCount"));
        Integer completionTokens = AiClientSupport.readNullableInt(usage.path("candidatesTokenCount"));
        int latencyMs = AiClientSupport.elapsedMs(startNanos);

        return new AiCallResult<>(
                parsed,
                candidateText,
                PROVIDER_NAME,
                gemini.model(),
                promptTokens,
                completionTokens,
                latencyMs
        );
    }

    private Map<String, Object> buildGenerateContentPayload(
            String systemPrompt,
            List<Map<String, Object>> userParts,
            BigDecimal temperature,
            JsonNode responseSchema
    ) {
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", temperature);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", responseSchema);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        payload.put("contents", List.of(Map.of("role", "user", "parts", userParts)));
        payload.put("generationConfig", generationConfig);
        return payload;
    }

    private String extractCandidateText(JsonNode envelope) {
        JsonNode candidates = envelope.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "GEMINI không trả về kết quả phân tích hợp lệ"
            );
        }

        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "GEMINI không trả về nội dung văn bản JSON"
            );
        }

        for (JsonNode part : parts) {
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            JsonNode textNode = part.path("text");
            if (textNode.isTextual() && !textNode.asText().isBlank()) {
                return textNode.asText();
            }
        }

        throw new BusinessException(
                ErrorCode.AI_PROVIDER_ERROR,
                "GEMINI không trả về nội dung văn bản JSON"
        );
    }
}
