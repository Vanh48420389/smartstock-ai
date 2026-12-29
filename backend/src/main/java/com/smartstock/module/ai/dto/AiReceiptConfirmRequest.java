package com.smartstock.module.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request payload confirming a human-reviewed AI Vision receipt draft into a stock receipt.
 */
public record AiReceiptConfirmRequest(
        @NotNull(message = "Nhà cung cấp không được để trống")
        Long supplierId,

        @Size(max = 100, message = "Số hóa đơn tối đa 100 ký tự")
        String invoiceNumber,

        LocalDate receiptDate,

        Boolean saveAsDraft,

        Boolean updateProductImportPrice,

        String note,

        @NotEmpty(message = "Danh sách mặt hàng nhập không được để trống")
        List<@NotNull(message = "Chi tiết mặt hàng không được để trống") @Valid AiReceiptConfirmItemRequest> items
) {
    public record AiReceiptConfirmItemRequest(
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
}
