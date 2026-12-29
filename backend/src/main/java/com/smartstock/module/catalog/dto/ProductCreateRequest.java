package com.smartstock.module.catalog.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request payload for creating a product (initial stock always starts at 0).
 */
public record ProductCreateRequest(
        @NotBlank(message = "Mã SKU không được để trống")
        @Size(max = 64, message = "Mã SKU tối đa 64 ký tự")
        String sku,

        @Size(max = 64, message = "Mã vạch tối đa 64 ký tự")
        String barcode,

        @NotBlank(message = "Tên sản phẩm không được để trống")
        @Size(max = 255, message = "Tên sản phẩm tối đa 255 ký tự")
        String name,

        @Size(max = 100, message = "Danh mục tối đa 100 ký tự")
        String category,

        @NotBlank(message = "Đơn vị tính không được để trống")
        @Size(max = 30, message = "Đơn vị tính tối đa 30 ký tự")
        String unit,

        @DecimalMin(value = "0.00", message = "Giá nhập phải lớn hơn hoặc bằng 0")
        @DecimalMax(value = "9999999999999.99", message = "Giá nhập vượt quá giới hạn cho phép")
        BigDecimal importPrice,

        @DecimalMin(value = "0.00", message = "Giá bán phải lớn hơn hoặc bằng 0")
        @DecimalMax(value = "9999999999999.99", message = "Giá bán vượt quá giới hạn cho phép")
        BigDecimal sellPrice,

        @Min(value = 0, message = "Ngưỡng tồn tối thiểu phải lớn hơn hoặc bằng 0")
        Integer minStockThreshold,

        String description
) {
}
