package com.smartstock.module.ai.dto;

import com.smartstock.module.ai.entity.AiScanStatus;

import java.math.BigDecimal;
import java.util.List;

/**
 * Preview draft payload returned by Vision AI invoice extraction and matching endpoints,
 * aligned with {@code docs/04-API-SPEC.md} §2.6.
 */
public record ReceiptScanPreviewResponse(
        Long scanLogId,
        AiScanStatus status,
        String imageUrl,
        String providerName,
        String modelName,
        Integer latencyMs,
        BigDecimal overallConfidence,
        ExtractedMeta extractedMeta,
        SupplierMatch supplierMatch,
        List<MatchedItem> items
) {
    public ReceiptScanPreviewResponse withStatus(AiScanStatus updatedStatus) {
        return new ReceiptScanPreviewResponse(
                scanLogId,
                updatedStatus,
                imageUrl,
                providerName,
                modelName,
                latencyMs,
                overallConfidence,
                extractedMeta,
                supplierMatch,
                items
        );
    }

    public record ExtractedMeta(
            String invoiceNumber,
            String invoiceDate,
            String currency,
            BigDecimal extractedGrandTotal,
            BigDecimal computedGrandTotal,
            List<String> warnings
    ) {
    }

    public record SupplierMatch(
            String rawName,
            String rawPhone,
            String rawTaxCode,
            String rawAddress,
            MatchStatus matchStatus,
            Double matchScore,
            MatchedSupplier matchedSupplier,
            List<SupplierCandidate> candidates
    ) {
    }

    public record MatchedSupplier(Long id, String code, String name) {
    }

    public record SupplierCandidate(Long id, String code, String name, Double score) {
    }

    public record MatchedItem(
            int lineIndex,
            String rawSku,
            String rawName,
            String rawUnit,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal extractedLineTotal,
            BigDecimal computedLineTotal,
            BigDecimal confidence,
            List<String> warnings,
            String note,
            MatchStatus matchStatus,
            MatchedProduct matchedProduct,
            List<ProductCandidate> candidates
    ) {
    }

    public record MatchedProduct(
            Long id,
            String sku,
            String name,
            String unit,
            Integer currentStock,
            BigDecimal currentImportPrice
    ) {
    }

    public record ProductCandidate(
            Long id,
            String sku,
            String name,
            String unit,
            Double score
    ) {
    }

    public enum MatchStatus {
        EXACT_MATCH,
        SUGGESTED_MATCH,
        UNMATCHED
    }
}
