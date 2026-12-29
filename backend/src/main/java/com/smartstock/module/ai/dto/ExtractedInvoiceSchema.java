package com.smartstock.module.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.util.List;

/**
 * Typed structured-output contract for AI Vision invoice extraction matching
 * {@code prompts/receipt-vision-schema.json}.
 */
public record ExtractedInvoiceSchema(
        @NotNull Boolean isValidInvoice,
        String rejectionReason,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") BigDecimal overallConfidence,
        @NotNull @Valid ExtractedSupplier supplier,
        String invoiceNumber,
        String invoiceDate,
        @NotBlank @Pattern(regexp = "VND|USD") String currency,
        @DecimalMin("0.00") BigDecimal grandTotal,
        @NotNull List<@NotNull @Valid ExtractedInvoiceItem> items
) {
    public record ExtractedSupplier(
            String name,
            String phone,
            String taxCode,
            String address
    ) {
    }

    public record ExtractedInvoiceItem(
            String rawSku,
            @NotBlank String rawName,
            String unit,
            @NotNull @Min(1) Integer quantity,
            @NotNull @DecimalMin("0.00") BigDecimal unitPrice,
            @DecimalMin("0.00") BigDecimal lineTotal,
            @NotNull @DecimalMin("0.0") @DecimalMax("1.0") BigDecimal confidence,
            String note
    ) {
    }
}
