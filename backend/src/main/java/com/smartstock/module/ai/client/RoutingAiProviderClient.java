package com.smartstock.module.ai.client;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * Primary {@link AiProviderClient} delegating requests to {@link GeminiAiClient} or
 * {@link OpenRouterAiClient} based on {@code app.ai.provider}.
 */
@Primary
@Service
public class RoutingAiProviderClient implements AiProviderClient {

    private final AiProperties aiProperties;
    private final GeminiAiClient geminiAiClient;
    private final OpenRouterAiClient openRouterAiClient;

    public RoutingAiProviderClient(
            AiProperties aiProperties,
            GeminiAiClient geminiAiClient,
            OpenRouterAiClient openRouterAiClient
    ) {
        this.aiProperties = aiProperties;
        this.geminiAiClient = geminiAiClient;
        this.openRouterAiClient = openRouterAiClient;
    }

    @Override
    public AiCallResult<ExtractedInvoiceSchema> extractInvoiceFromImage(
            byte[] imageBytes,
            String mimeType,
            String userNote
    ) {
        return resolveDelegate().extractInvoiceFromImage(imageBytes, mimeType, userNote);
    }

    @Override
    public AiCallResult<LowStockAiOutputSchema> analyzeLowStock(LowStockAiInput input) {
        return resolveDelegate().analyzeLowStock(input);
    }

    private AiProviderClient resolveDelegate() {
        return switch (aiProperties.provider()) {
            case GeminiAiClient.PROVIDER_NAME -> geminiAiClient;
            case OpenRouterAiClient.PROVIDER_NAME -> openRouterAiClient;
            default -> throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Nhà cung cấp AI không được hỗ trợ: " + aiProperties.provider()
            );
        };
    }
}
