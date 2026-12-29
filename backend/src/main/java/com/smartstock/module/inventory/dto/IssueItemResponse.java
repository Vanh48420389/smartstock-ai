package com.smartstock.module.inventory.dto;

import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.inventory.entity.StockIssueItem;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Response DTO representing one line item in a stock issue.
 */
public record IssueItemResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        String unit,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        String note
) {
    public static IssueItemResponse from(StockIssueItem item) {
        Product product = item.getProduct();
        return new IssueItemResponse(
                item.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getUnit(),
                item.getQuantity(),
                scaleMoney(item.getUnitPrice()),
                scaleMoney(item.getLineTotal()),
                item.getNote()
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
