package com.smartstock.module.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Loads and caches externalized Vietnamese system prompts and JSON Schemas from
 * {@code classpath:prompts/}.
 */
@Component
public class AiPromptLoader {

    private static final String RECEIPT_VISION_PROMPT_PATH = "prompts/receipt-vision-system.txt";
    private static final String RECEIPT_VISION_SCHEMA_PATH = "prompts/receipt-vision-schema.json";
    private static final String LOW_STOCK_ALERT_PROMPT_PATH = "prompts/low-stock-alert-system.txt";
    private static final String LOW_STOCK_ALERT_SCHEMA_PATH = "prompts/low-stock-alert-schema.json";

    private final String receiptVisionSystemPrompt;
    private final JsonNode receiptVisionSchema;
    private final JsonNode receiptVisionGeminiSchema;
    private final String lowStockAlertSystemPrompt;
    private final JsonNode lowStockAlertSchema;
    private final JsonNode lowStockAlertGeminiSchema;

    public AiPromptLoader(ObjectMapper objectMapper) {
        this.receiptVisionSystemPrompt = readUtf8Resource(RECEIPT_VISION_PROMPT_PATH);
        this.receiptVisionSchema = readJsonResource(objectMapper, RECEIPT_VISION_SCHEMA_PATH);
        this.receiptVisionGeminiSchema = GeminiSchemaAdapter.toGeminiSchema(this.receiptVisionSchema);

        this.lowStockAlertSystemPrompt = readUtf8Resource(LOW_STOCK_ALERT_PROMPT_PATH);
        this.lowStockAlertSchema = readJsonResource(objectMapper, LOW_STOCK_ALERT_SCHEMA_PATH);
        this.lowStockAlertGeminiSchema = GeminiSchemaAdapter.toGeminiSchema(this.lowStockAlertSchema);
    }

    public String getReceiptVisionSystemPrompt() {
        return receiptVisionSystemPrompt;
    }

    public JsonNode getReceiptVisionSchema() {
        return receiptVisionSchema.deepCopy();
    }

    public JsonNode getReceiptVisionGeminiSchema() {
        return receiptVisionGeminiSchema.deepCopy();
    }

    public String getLowStockAlertSystemPrompt() {
        return lowStockAlertSystemPrompt;
    }

    public JsonNode getLowStockAlertSchema() {
        return lowStockAlertSchema.deepCopy();
    }

    public JsonNode getLowStockAlertGeminiSchema() {
        return lowStockAlertGeminiSchema.deepCopy();
    }

    private static String readUtf8Resource(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load AI prompt resource: " + path, ex);
        }
    }

    private static JsonNode readJsonResource(ObjectMapper objectMapper, String path) {
        String content = readUtf8Resource(path);
        try {
            return objectMapper.readTree(content);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to parse AI schema resource: " + path, ex);
        }
    }
}
