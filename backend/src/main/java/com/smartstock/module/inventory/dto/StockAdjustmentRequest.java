package com.smartstock.module.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * ADMIN-only request payload for manual inventory count adjustments.
 */
public record StockAdjustmentRequest(
        @NotNull(message = "Sản phẩm không được để trống")
        Long productId,
        @NotNull(message = "Số lượng tồn kho thực tế không được để trống")
        @Min(value = 0, message = "Số lượng tồn kho thực tế không được âm")
        Integer actualStock,
        @NotBlank(message = "Lý do điều chỉnh kiểm kê không được để trống")
        @Size(max = 500, message = "Lý do điều chỉnh tối đa 500 ký tự")
        String note
) {
}
