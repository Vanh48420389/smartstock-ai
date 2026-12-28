package com.smartstock.module.ai.dto;

/**
 * Request body for {@code POST /api/v1/ai/stock-alerts/analyze}.
 * Values are safely defaulted and clamped inside the analytics service.
 */
public record AnalyzeStockAlertsRequest(
        Integer targetCoverDays,
        Integer maxItems,
        Boolean forceRefresh
) {
    public static final int DEFAULT_TARGET_COVER_DAYS = 14;
    public static final int DEFAULT_MAX_ITEMS = 20;

    public static AnalyzeStockAlertsRequest defaults() {
        return new AnalyzeStockAlertsRequest(DEFAULT_TARGET_COVER_DAYS, DEFAULT_MAX_ITEMS, Boolean.FALSE);
    }

    public boolean isForceRefresh() {
        return Boolean.TRUE.equals(forceRefresh);
    }
}
