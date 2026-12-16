package com.smartstock.module.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for creating a manual or AI-confirmed stock receipt.
 */
public record ReceiptCreateRequest(
        @NotNull(message = "Nhà cung cấp không được để trống")
        Long supplierId,

        @Size(max = 100, message = "Số hóa đơn tối đa 100 ký tự")
        String invoiceNumber,

        LocalDate receiptDate,

        Boolean confirmImmediately,

        Boolean updateProductImportPrice,

        String note,

        @NotEmpty(message = "Danh sách mặt hàng nhập không được để trống")
        List<@NotNull(message = "Chi tiết mặt hàng không được để trống") @Valid ReceiptItemRequest> items
) {
    public boolean shouldConfirmImmediately() {
        return Boolean.TRUE.equals(confirmImmediately);
    }

    public boolean shouldUpdateProductImportPrice() {
        return Boolean.TRUE.equals(updateProductImportPrice);
    }
}
