package com.smartstock.module.inventory.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Aggregated dashboard KPI snapshot, daily stock movement chart series, and top urgent products.
 * Cost-valuation fields ({@code totalInventoryCostValue}, {@code dailyMovements[].totalInValue})
 * are populated exclusively for {@code ADMIN} and set to {@code null} for {@code STAFF}.
 */
public record DashboardSummaryResponse(
        long totalActiveProducts,
        long lowStockCount,
        long outOfStockCount,
        long totalInventoryUnits,
        BigDecimal totalInventoryCostValue,
        long todayReceiptsCount,
        long todayIssuesCount,
        long last7dReceiptsCount,
        long last7dIssuesCount,
        int chartDays,
        List<DailyMovementPoint> dailyMovements,
        List<UrgentProductItem> topUrgentProducts
) {
    /**
     * One day in the contiguous inventory movement chart series.
     */
    public record DailyMovementPoint(
            LocalDate date,
            int totalInQty,
            int totalOutQty,
            BigDecimal totalInValue,
            BigDecimal totalOutValue
    ) {
    }

    /**
     * Priority product item needing warehouse replenishment attention.
     */
    public record UrgentProductItem(
            Long productId,
            String sku,
            String name,
            String unit,
            int currentStock,
            int minStockThreshold,
            int soldLast7d,
            int soldLast30d
    ) {
    }
}
