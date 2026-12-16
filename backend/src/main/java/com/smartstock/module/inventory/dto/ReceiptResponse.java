package com.smartstock.module.inventory.dto;

import com.smartstock.module.catalog.entity.Supplier;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.entity.StockReceipt;
import com.smartstock.module.inventory.entity.StockReceiptItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Response DTO for a stock receipt header and its line items.
 */
public record ReceiptResponse(
        Long id,
        String receiptCode,
        Long supplierId,
        String supplierCode,
        String supplierName,
        String invoiceNumber,
        LocalDate receiptDate,
        DocumentStatus status,
        ReceiptSource source,
        Long aiScanLogId,
        BigDecimal totalAmount,
        String note,
        Long createdById,
        String createdBy,
        String confirmedBy,
        OffsetDateTime confirmedAt,
        String cancelledBy,
        OffsetDateTime cancelledAt,
        String cancelReason,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<ReceiptItemResponse> items
) {
    public static ReceiptResponse from(StockReceipt receipt) {
        return from(receipt, receipt.getItems());
    }

    public static ReceiptResponse from(StockReceipt receipt, List<StockReceiptItem> receiptItems) {
        Supplier supplier = receipt.getSupplier();
        List<ReceiptItemResponse> itemResponses = receiptItems == null
                ? List.of()
                : receiptItems.stream().map(ReceiptItemResponse::from).toList();

        return new ReceiptResponse(
                receipt.getId(),
                receipt.getReceiptCode(),
                supplier.getId(),
                supplier.getCode(),
                supplier.getName(),
                receipt.getInvoiceNumber(),
                receipt.getReceiptDate(),
                receipt.getStatus(),
                receipt.getSource(),
                receipt.getAiScanLogId(),
                scaleMoney(receipt.getTotalAmount()),
                receipt.getNote(),
                receipt.getCreatedBy() != null ? receipt.getCreatedBy().getId() : null,
                receipt.getCreatedBy() != null ? receipt.getCreatedBy().getFullName() : null,
                receipt.getConfirmedBy() != null ? receipt.getConfirmedBy().getFullName() : null,
                receipt.getConfirmedAt(),
                receipt.getCancelledBy() != null ? receipt.getCancelledBy().getFullName() : null,
                receipt.getCancelledAt(),
                receipt.getCancelReason(),
                receipt.getCreatedAt(),
                receipt.getUpdatedAt(),
                itemResponses
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
