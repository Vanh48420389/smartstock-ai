package com.smartstock.module.ai.dto;

import com.smartstock.module.ai.entity.AiScanLog;
import com.smartstock.module.ai.entity.AiScanStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Summary DTO representing a persisted AI Vision invoice scan log entry.
 */
public record AiScanLogSummaryResponse(
        Long scanLogId,
        String originalFileName,
        String imageUrl,
        String providerName,
        String modelName,
        AiScanStatus status,
        BigDecimal overallConfidence,
        Integer promptTokens,
        Integer completionTokens,
        Integer latencyMs,
        String errorMessage,
        Long linkedReceiptId,
        Long createdById,
        String createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static AiScanLogSummaryResponse from(AiScanLog log) {
        return new AiScanLogSummaryResponse(
                log.getId(),
                log.getOriginalFileName(),
                "/api/v1/ai/receipts/" + log.getId() + "/image",
                log.getProviderName(),
                log.getModelName(),
                log.getStatus(),
                log.getOverallConfidence(),
                log.getPromptTokens(),
                log.getCompletionTokens(),
                log.getLatencyMs(),
                log.getErrorMessage(),
                log.getLinkedReceiptId(),
                log.getCreatedBy() != null ? log.getCreatedBy().getId() : null,
                log.getCreatedBy() != null ? log.getCreatedBy().getFullName() : null,
                log.getCreatedAt(),
                log.getUpdatedAt()
        );
    }
}
