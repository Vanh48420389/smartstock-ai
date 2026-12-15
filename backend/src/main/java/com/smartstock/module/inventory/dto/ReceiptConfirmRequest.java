package com.smartstock.module.inventory.dto;

/**
 * Optional options when confirming a {@code DRAFT} stock receipt.
 */
public record ReceiptConfirmRequest(
        Boolean updateProductImportPrice
) {
    public boolean shouldUpdateProductImportPrice() {
        return Boolean.TRUE.equals(updateProductImportPrice);
    }
}
