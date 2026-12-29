package com.smartstock.module.ai.client;

import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;

/**
 * Provider-agnostic AI gateway contract supporting Vision invoice OCR and LLM low-stock analysis.
 */
public interface AiProviderClient {

    /**
     * Extracts structured invoice draft fields from raw image bytes using Native Structured Output.
     */
    AiCallResult<ExtractedInvoiceSchema> extractInvoiceFromImage(byte[] imageBytes, String mimeType, String userNote);

    /**
     * Explains precomputed 30-day low-stock metrics and recommends reorder quantities under a strict schema.
     */
    AiCallResult<LowStockAiOutputSchema> analyzeLowStock(LowStockAiInput input);
}
