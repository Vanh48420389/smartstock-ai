package com.smartstock.module.inventory.dto;

import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.inventory.entity.StockReceiptItem;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Response DTO representing one line item in a stock receipt.
 */
public record ReceiptItemResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        String unit,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        String rawExtractedName,
        String note
) {
    public static ReceiptItemResponse from(StockReceiptItem item) {
        Product product = item.getProduct();
        return new ReceiptItemResponse(
                item.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getUnit(),
                item.getQuantity(),
                scaleMoney(item.getUnitPrice()),
                scaleMoney(item.getLineTotal()),
                item.getRawExtractedName(),
                item.getNote()
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
