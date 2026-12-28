package com.smartstock.module.ai.service;

import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema.ExtractedInvoiceItem;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema.ExtractedSupplier;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.ExtractedMeta;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.MatchStatus;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.MatchedItem;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.MatchedProduct;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.MatchedSupplier;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.ProductCandidate;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.SupplierCandidate;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse.SupplierMatch;
import com.smartstock.module.ai.entity.AiScanStatus;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.entity.Supplier;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.catalog.repository.ProductRepository.ProductSimilarityProjection;
import com.smartstock.module.catalog.repository.SupplierRepository;
import com.smartstock.module.catalog.repository.SupplierRepository.SupplierSimilarityProjection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Performs deterministic arithmetic verification and PostgreSQL exact/trigram matching
 * against active suppliers and products for Vision AI invoice extractions.
 */
@Service
public class ReceiptMatchingService {

    private static final BigDecimal RELATIVE_MISMATCH_THRESHOLD = new BigDecimal("0.01");
    private static final BigDecimal LOW_CONFIDENCE_THRESHOLD = new BigDecimal("0.75");
    private static final double SUPPLIER_SUGGESTED_THRESHOLD = 0.45;
    private static final double SUPPLIER_CANDIDATE_THRESHOLD = 0.25;
    private static final double PRODUCT_SUGGESTED_THRESHOLD = 0.65;
    private static final double PRODUCT_CANDIDATE_THRESHOLD = 0.35;
    private static final double MIN_QUERY_SCORE = 0.01;
    private static final int TOP_CANDIDATE_LIMIT = 3;

    private static final String WARNING_LINE_TOTAL_MISMATCH = "LINE_TOTAL_MISMATCH";
    private static final String WARNING_GRAND_TOTAL_MISMATCH = "GRAND_TOTAL_MISMATCH";
    private static final String WARNING_LOW_CONFIDENCE = "LOW_CONFIDENCE";
    private static final String WARNING_PRODUCT_UNMATCHED = "PRODUCT_UNMATCHED";

    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;

    public ReceiptMatchingService(
            SupplierRepository supplierRepository,
            ProductRepository productRepository
    ) {
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public ReceiptScanPreviewResponse buildPreview(
            Long scanLogId,
            String providerName,
            String modelName,
            Integer latencyMs,
            ExtractedInvoiceSchema extracted
    ) {
        SupplierMatch supplierMatch = matchSupplier(extracted.supplier());
        List<ExtractedInvoiceItem> rawItems = extracted.items() != null ? extracted.items() : List.of();

        List<MatchedItem> matchedItems = new ArrayList<>(rawItems.size());
        BigDecimal computedGrandTotal = scaleMoney(BigDecimal.ZERO);

        for (int i = 0; i < rawItems.size(); i++) {
            MatchedItem matchedItem = matchAndVerifyItem(i, rawItems.get(i));
            computedGrandTotal = computedGrandTotal.add(matchedItem.computedLineTotal());
            matchedItems.add(matchedItem);
        }
        computedGrandTotal = scaleMoney(computedGrandTotal);

        BigDecimal extractedGrandTotal = extracted.grandTotal() != null ? scaleMoney(extracted.grandTotal()) : null;
        List<String> metaWarnings = new ArrayList<>();
        if (isMismatchExceedingOnePercent(computedGrandTotal, extractedGrandTotal)) {
            metaWarnings.add(WARNING_GRAND_TOTAL_MISMATCH);
        }

        String currency = normalizeNullable(extracted.currency());
        ExtractedMeta extractedMeta = new ExtractedMeta(
                normalizeNullable(extracted.invoiceNumber()),
                normalizeNullable(extracted.invoiceDate()),
                currency != null ? currency : "VND",
                extractedGrandTotal,
                computedGrandTotal,
                List.copyOf(metaWarnings)
        );

        return new ReceiptScanPreviewResponse(
                scanLogId,
                AiScanStatus.EXTRACTED,
                "/api/v1/ai/receipts/" + scanLogId + "/image",
                providerName,
                modelName,
                latencyMs,
                normalizeConfidence(extracted.overallConfidence()),
                extractedMeta,
                supplierMatch,
                List.copyOf(matchedItems)
        );
    }

    private SupplierMatch matchSupplier(ExtractedSupplier rawSupplier) {
        String rawName = rawSupplier != null ? normalizeNullable(rawSupplier.name()) : null;
        String rawPhone = rawSupplier != null ? normalizeNullable(rawSupplier.phone()) : null;
        String rawTaxCode = rawSupplier != null ? normalizeNullable(rawSupplier.taxCode()) : null;
        String rawAddress = rawSupplier != null ? normalizeNullable(rawSupplier.address()) : null;

        if (rawTaxCode != null) {
            List<Supplier> matches = supplierRepository.findActiveByExactTaxCode(rawTaxCode);
            if (!matches.isEmpty()) {
                return exactSupplierMatch(rawName, rawPhone, rawTaxCode, rawAddress, matches.get(0));
            }
        }

        String normalizedPhone = digitsOnly(rawPhone);
        if (normalizedPhone != null) {
            Optional<Supplier> phoneMatch = supplierRepository.findFirstActiveByNormalizedPhone(normalizedPhone);
            if (phoneMatch.isPresent()) {
                return exactSupplierMatch(rawName, rawPhone, rawTaxCode, rawAddress, phoneMatch.get());
            }
        }

        if (rawName != null) {
            List<SupplierSimilarityProjection> rows = supplierRepository.findTopActiveByNameSimilarity(
                    rawName,
                    MIN_QUERY_SCORE,
                    TOP_CANDIDATE_LIMIT
            );
            if (!rows.isEmpty()) {
                SupplierSimilarityProjection top = rows.get(0);
                double topScore = roundScore(top.getScore());
                if (topScore >= SUPPLIER_SUGGESTED_THRESHOLD) {
                    List<SupplierCandidate> candidates = rows.stream()
                            .filter(r -> roundScore(r.getScore()) >= SUPPLIER_CANDIDATE_THRESHOLD)
                            .map(r -> new SupplierCandidate(r.getId(), r.getCode(), r.getName(), roundScore(r.getScore())))
                            .toList();
                    return new SupplierMatch(
                            rawName,
                            rawPhone,
                            rawTaxCode,
                            rawAddress,
                            MatchStatus.SUGGESTED_MATCH,
                            topScore,
                            new MatchedSupplier(top.getId(), top.getCode(), top.getName()),
                            candidates
                    );
                }

                List<SupplierCandidate> candidates = rows.stream()
                        .filter(r -> roundScore(r.getScore()) >= SUPPLIER_CANDIDATE_THRESHOLD)
                        .map(r -> new SupplierCandidate(r.getId(), r.getCode(), r.getName(), roundScore(r.getScore())))
                        .toList();
                return new SupplierMatch(
                        rawName,
                        rawPhone,
                        rawTaxCode,
                        rawAddress,
                        MatchStatus.UNMATCHED,
                        topScore,
                        null,
                        candidates
                );
            }
        }

        return new SupplierMatch(
                rawName,
                rawPhone,
                rawTaxCode,
                rawAddress,
                MatchStatus.UNMATCHED,
                0.0,
                null,
                List.of()
        );
    }

    private SupplierMatch exactSupplierMatch(
            String rawName,
            String rawPhone,
            String rawTaxCode,
            String rawAddress,
            Supplier supplier
    ) {
        return new SupplierMatch(
                rawName,
                rawPhone,
                rawTaxCode,
                rawAddress,
                MatchStatus.EXACT_MATCH,
                1.0,
                new MatchedSupplier(supplier.getId(), supplier.getCode(), supplier.getName()),
                List.of(new SupplierCandidate(supplier.getId(), supplier.getCode(), supplier.getName(), 1.0))
        );
    }

    private MatchedItem matchAndVerifyItem(int lineIndex, ExtractedInvoiceItem item) {
        String rawSku = normalizeNullable(item.rawSku());
        String rawName = normalizeNullable(item.rawName());
        String rawUnit = normalizeNullable(item.unit());
        String note = normalizeNullable(item.note());

        int quantity = item.quantity() != null ? item.quantity() : 0;
        BigDecimal unitPrice = scaleMoney(item.unitPrice());
        BigDecimal extractedLineTotal = item.lineTotal() != null ? scaleMoney(item.lineTotal()) : null;
        BigDecimal computedLineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal confidence = normalizeConfidence(item.confidence());

        List<String> warnings = new ArrayList<>();
        if (isMismatchExceedingOnePercent(computedLineTotal, extractedLineTotal)) {
            warnings.add(WARNING_LINE_TOTAL_MISMATCH);
        }
        if (confidence != null && confidence.compareTo(LOW_CONFIDENCE_THRESHOLD) < 0) {
            warnings.add(WARNING_LOW_CONFIDENCE);
        }

        MatchStatus matchStatus = MatchStatus.UNMATCHED;
        MatchedProduct matchedProduct = null;
        List<ProductCandidate> candidates = List.of();

        Optional<Product> exactProduct = findExactProduct(rawSku);
        if (exactProduct.isPresent()) {
            Product product = exactProduct.get();
            matchStatus = MatchStatus.EXACT_MATCH;
            matchedProduct = new MatchedProduct(
                    product.getId(),
                    product.getSku(),
                    product.getName(),
                    product.getUnit(),
                    product.getCurrentStock(),
                    scaleMoney(product.getImportPrice())
            );
            candidates = List.of(new ProductCandidate(
                    product.getId(),
                    product.getSku(),
                    product.getName(),
                    product.getUnit(),
                    1.0
            ));
        } else if (rawName != null) {
            List<ProductSimilarityProjection> rows = productRepository.findTopActiveByNameSimilarity(
                    rawName,
                    MIN_QUERY_SCORE,
                    TOP_CANDIDATE_LIMIT
            );
            if (!rows.isEmpty()) {
                ProductSimilarityProjection top = rows.get(0);
                double topScore = roundScore(top.getScore());
                if (topScore >= PRODUCT_SUGGESTED_THRESHOLD) {
                    matchStatus = MatchStatus.SUGGESTED_MATCH;
                    matchedProduct = new MatchedProduct(
                            top.getId(),
                            top.getSku(),
                            top.getName(),
                            top.getUnit(),
                            top.getCurrentStock(),
                            scaleMoney(top.getImportPrice())
                    );
                    candidates = rows.stream()
                            .filter(r -> roundScore(r.getScore()) >= PRODUCT_CANDIDATE_THRESHOLD)
                            .map(r -> new ProductCandidate(
                                    r.getId(), r.getSku(), r.getName(), r.getUnit(), roundScore(r.getScore())
                            ))
                            .toList();
                } else {
                    candidates = rows.stream()
                            .filter(r -> roundScore(r.getScore()) >= PRODUCT_CANDIDATE_THRESHOLD)
                            .map(r -> new ProductCandidate(
                                    r.getId(), r.getSku(), r.getName(), r.getUnit(), roundScore(r.getScore())
                            ))
                            .toList();
                    warnings.add(WARNING_PRODUCT_UNMATCHED);
                }
            } else {
                warnings.add(WARNING_PRODUCT_UNMATCHED);
            }
        } else {
            warnings.add(WARNING_PRODUCT_UNMATCHED);
        }

        return new MatchedItem(
                lineIndex,
                rawSku,
                rawName,
                rawUnit,
                quantity,
                unitPrice,
                extractedLineTotal,
                computedLineTotal,
                confidence,
                List.copyOf(warnings),
                note,
                matchStatus,
                matchedProduct,
                candidates
        );
    }

    private Optional<Product> findExactProduct(String rawSkuOrBarcode) {
        if (rawSkuOrBarcode == null) {
            return Optional.empty();
        }
        Optional<Product> bySku = productRepository.findActiveBySkuIgnoreCase(rawSkuOrBarcode);
        if (bySku.isPresent()) {
            return bySku;
        }
        return productRepository.findActiveByBarcode(rawSkuOrBarcode);
    }

    static boolean isMismatchExceedingOnePercent(BigDecimal computed, BigDecimal extracted) {
        if (extracted == null) {
            return false;
        }
        BigDecimal delta = computed.subtract(extracted).abs();
        BigDecimal threshold = computed.max(extracted).multiply(RELATIVE_MISMATCH_THRESHOLD);
        return delta.compareTo(threshold) > 0;
    }

    static BigDecimal normalizeConfidence(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        BigDecimal scaled = value.setScale(4, RoundingMode.HALF_UP);
        if (scaled.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        if (scaled.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
        }
        return scaled;
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static double roundScore(Double value) {
        if (value == null || value.isNaN() || value.isInfinite()) {
            return 0.0;
        }
        double clamped = Math.max(0.0, Math.min(1.0, value));
        return Math.round(clamped * 10000.0) / 10000.0;
    }

    private static String digitsOnly(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits;
    }

    private static String normalizeNullable(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
