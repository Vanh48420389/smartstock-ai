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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fallback {@link AiProviderClient} calling OpenRouter OpenAI-compatible {@code /chat/completions}
 * with {@code response_format: { type: "json_schema", strict: true }}.
 */
@Component
public class OpenRouterAiClient implements AiProviderClient {

    static final String PROVIDER_NAME = "OPENROUTER";
    private static final Logger log = LoggerFactory.getLogger(OpenRouterAiClient.class);
    private static final BigDecimal VISION_TEMPERATURE = new BigDecimal("0.1");
    private static final BigDecimal ALERT_TEMPERATURE = new BigDecimal("0.2");

    private final AiProperties aiProperties;
    private final AiPromptLoader promptLoader;
    private final ObjectMapper objectMapper;
    private final RestClient visionRestClient;
    private final RestClient alertRestClient;

    @Autowired
    public OpenRouterAiClient(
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

    OpenRouterAiClient(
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
        AiProperties.OpenRouterProperties openRouter = aiProperties.openrouter();
        AiClientSupport.requireApiKey(openRouter.apiKey(), PROVIDER_NAME, "OPENROUTER_API_KEY");

        if (imageBytes == null || imageBytes.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE_FORMAT, "Dữ liệu ảnh gửi tới AI không được để trống");
        }

        String dataUrl = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(imageBytes);
        List<Map<String, Object>> userContent = List.of(
                Map.of("type", "text", "text", AiClientSupport.buildVisionUserPrompt(userNote)),
                Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))
        );

        Map<String, Object> payload = buildChatCompletionsPayload(
                openRouter.model(),
                promptLoader.getReceiptVisionSystemPrompt(),
                userContent,
                VISION_TEMPERATURE,
                "extracted_invoice",
                promptLoader.getReceiptVisionSchema()
        );

        return invokeAndParse(
                visionRestClient,
                openRouter,
                "vision-extract",
                payload,
                ExtractedInvoiceSchema.class
        );
    }

    @Override
    public AiCallResult<LowStockAiOutputSchema> analyzeLowStock(LowStockAiInput input) {
        AiProperties.OpenRouterProperties openRouter = aiProperties.openrouter();
        AiClientSupport.requireApiKey(openRouter.apiKey(), PROVIDER_NAME, "OPENROUTER_API_KEY");

        String inputJson = AiClientSupport.serializeInput(objectMapper, input, PROVIDER_NAME);

        Map<String, Object> payload = buildChatCompletionsPayload(
                openRouter.model(),
                promptLoader.getLowStockAlertSystemPrompt(),
                inputJson,
                ALERT_TEMPERATURE,
                "low_stock_alert_output",
                promptLoader.getLowStockAlertSchema()
        );

        return invokeAndParse(
                alertRestClient,
                openRouter,
                "low-stock-alert",
                payload,
                LowStockAiOutputSchema.class
        );
    }

    private <T> AiCallResult<T> invokeAndParse(
            RestClient restClient,
            AiProperties.OpenRouterProperties openRouter,
            String operation,
            Map<String, Object> payload,
            Class<T> responseType
    ) {
        String endpoint = openRouter.baseUrl() + "/chat/completions";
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
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + openRouter.apiKey())
                        .body(requestBody)
                        .retrieve()
                        .body(String.class)
        );

        JsonNode envelope = AiClientSupport.parseEnvelope(objectMapper, rawResponseBody, PROVIDER_NAME, log);
        String assistantText = extractAssistantText(envelope);
        T parsed = AiClientSupport.parseAndValidate(objectMapper, assistantText, responseType, PROVIDER_NAME, log);

        JsonNode usage = envelope.path("usage");
        Integer promptTokens = AiClientSupport.readNullableInt(usage.path("prompt_tokens"));
        Integer completionTokens = AiClientSupport.readNullableInt(usage.path("completion_tokens"));
        String responseModel = envelope.path("model").asText(openRouter.model());
        if (responseModel == null || responseModel.isBlank()) {
            responseModel = openRouter.model();
        }
        int latencyMs = AiClientSupport.elapsedMs(startNanos);

        return new AiCallResult<>(
                parsed,
                assistantText,
                PROVIDER_NAME,
                responseModel,
                promptTokens,
                completionTokens,
                latencyMs
        );
    }

    private Map<String, Object> buildChatCompletionsPayload(
            String model,
            String systemPrompt,
            Object userContent,
            BigDecimal temperature,
            String schemaName,
            JsonNode schema
    ) {
        Map<String, Object> jsonSchema = new LinkedHashMap<>();
        jsonSchema.put("name", schemaName);
        jsonSchema.put("strict", true);
        jsonSchema.put("schema", schema);

        Map<String, Object> responseFormat = new LinkedHashMap<>();
        responseFormat.put("type", "json_schema");
        responseFormat.put("json_schema", jsonSchema);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("temperature", temperature);
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userContent)
        ));
        payload.put("response_format", responseFormat);
        return payload;
    }

    private String extractAssistantText(JsonNode envelope) {
        JsonNode choices = envelope.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "OPENROUTER không trả về lựa chọn phản hồi hợp lệ"
            );
        }

        JsonNode content = choices.get(0).path("message").path("content");
        if (content.isTextual() && !content.asText().isBlank()) {
            return content.asText();
        }

        throw new BusinessException(
                ErrorCode.AI_PROVIDER_ERROR,
                "OPENROUTER không trả về nội dung văn bản JSON"
        );
    }
}
