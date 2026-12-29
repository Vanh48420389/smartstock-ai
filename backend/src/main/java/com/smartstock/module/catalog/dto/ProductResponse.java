package com.smartstock.module.catalog.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartstock.module.catalog.entity.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;

/**
 * Product response DTO with scale-2 currency prices and computed low-stock flag.
 */
public record ProductResponse(
        Long id,
        String sku,
        String barcode,
        String name,
        String category,
        String unit,
        BigDecimal importPrice,
        BigDecimal sellPrice,
        Integer currentStock,
        Integer minStockThreshold,
        String description,
        @JsonProperty("isLowStock") boolean isLowStock,
        @JsonProperty("isActive") boolean isActive,
        Long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getBarcode(),
                product.getName(),
                product.getCategory(),
                product.getUnit(),
                formatMoney(product.getImportPrice()),
                formatMoney(product.getSellPrice()),
                product.getCurrentStock(),
                product.getMinStockThreshold(),
                product.getDescription(),
                product.isLowStock(),
                product.isActive(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }

    private static BigDecimal formatMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
