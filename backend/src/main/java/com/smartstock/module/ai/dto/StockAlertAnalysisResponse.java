package com.smartstock.module.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartstock.module.ai.entity.AlertReasonCode;
import com.smartstock.module.ai.entity.AlertStatus;
import com.smartstock.module.ai.entity.UrgencyLevel;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Response contract for AI Feature 2 low-stock analysis matching {@code docs/04-API-SPEC.md} §2.7.
 */
public record StockAlertAnalysisResponse(
        UUID analysisBatchId,
        OffsetDateTime analyzedAt,
        int targetCoverDays,
        boolean fromCache,
        @JsonProperty("isFallback") boolean isFallback,
        String providerName,
        String modelName,
        String executiveSummary,
        SummaryCounts summaryCounts,
        List<AlertItemResponse> alerts
) {
    public record SummaryCounts(
            int critical,
            int high,
            int medium
    ) {
        public static SummaryCounts empty() {
            return new SummaryCounts(0, 0, 0);
        }
    }

    public record AlertItemResponse(
            Long alertId,
            Long productId,
            String sku,
            String productName,
            String unit,
            int currentStock,
            int minStockThreshold,
            AlertMetrics metrics,
            UrgencyLevel urgencyLevel,
            AlertReasonCode reasonCode,
            String aiExplanation,
            int suggestedReorderQty,
            String actionAdvice,
            AlertStatus alertStatus
    ) {
    }

    public record AlertMetrics(
            int soldLast7d,
            int soldLast30d,
            BigDecimal avgDaily7d,
            BigDecimal avgDailyPrev23d,
            BigDecimal avgDaily30d,
            BigDecimal velocityChangePct,
            BigDecimal estimatedDaysLeft
    ) {
    }
}
