package com.smartstock.module.inventory.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Line-item payload when creating a stock receipt.
 */
public record ReceiptItemRequest(
        @NotNull(message = "Sản phẩm không được để trống")
        Long productId,

        @NotNull(message = "Số lượng không được để trống")
        @Positive(message = "Số lượng phải lớn hơn 0")
        Integer quantity,

        @NotNull(message = "Đơn giá nhập không được để trống")
        @DecimalMin(value = "0.00", message = "Đơn giá nhập phải lớn hơn hoặc bằng 0")
        @DecimalMax(value = "9999999999999.99", message = "Đơn giá nhập vượt quá giới hạn cho phép")
        BigDecimal unitPrice,

        @Size(max = 255, message = "Tên gốc trích xuất tối đa 255 ký tự")
        String rawExtractedName,

        @Size(max = 255, message = "Ghi chú dòng hàng tối đa 255 ký tự")
        String note
) {
}
