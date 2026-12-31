package com.smartstock.module.inventory.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Read-only payload powering the full-screen 3D Warehouse Digital Twin ({@code /warehouse-3d}).
 * Intentionally omits all cost/price fields so it is safe for both {@code ADMIN} and {@code STAFF}.
 */
public record WarehouseReplayResponse(
        int days,
        LocalDate startDate,
        LocalDate endDate,
        List<LocalDate> timelineDates,
        List<ReplayProductItem> products,
        List<DailyProductDelta> dailyDeltas
) {
    public record ReplayProductItem(
            Long id,
            String sku,
            String name,
            String category,
            String unit,
            int currentStock,
            int minStockThreshold
    ) {
    }

    public record DailyProductDelta(
            LocalDate date,
            Long productId,
            int netChange,
            int inQty,
            int outQty
    ) {
    }
}
