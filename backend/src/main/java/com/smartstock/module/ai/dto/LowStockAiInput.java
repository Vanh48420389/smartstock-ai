package com.smartstock.module.ai.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Deterministic analytics payload sent to the LLM for AI Feature 2 low-stock explanations
 * matching {@code docs/03-ARCHITECTURE.md} §4.3B.
 */
public record LowStockAiInput(
        LocalDate analysisDate,
        int targetCoverDays,
        List<LowStockProductMetrics> products
) {
    public record LowStockProductMetrics(
            Long productId,
            String sku,
            String name,
            String unit,
            int currentStock,
            int minStockThreshold,
            int soldLast7d,
            int soldLast30d,
            BigDecimal avgDaily7d,
            BigDecimal avgDailyPrev23d,
            BigDecimal avgDaily30d,
            BigDecimal velocityChangePct,
            BigDecimal effectiveDailyRate,
            BigDecimal estimatedDaysLeft,
            int baselineReorderQty
    ) {
    }
}
