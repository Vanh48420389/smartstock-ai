package com.smartstock.common.exception;

import com.smartstock.common.api.FieldErrorDetail;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Raised when outbound stock or receipt reversal would drive any product's stock below zero.
 */
public class InsufficientStockException extends BusinessException {

    public static final String DETAIL_CODE = "STOCK_NOT_ENOUGH";

    private final List<StockShortfall> shortfalls;

    public InsufficientStockException(List<StockShortfall> shortfalls) {
        this(shortfalls, buildSummaryMessage(shortfalls));
    }

    private InsufficientStockException(List<StockShortfall> shortfalls, String summaryMessage) {
        super(ErrorCode.INSUFFICIENT_STOCK, summaryMessage, toFieldErrors(shortfalls));
        this.shortfalls = shortfalls == null ? List.of() : List.copyOf(shortfalls);
    }

    public List<StockShortfall> getShortfalls() {
        return shortfalls;
    }

    private static String buildSummaryMessage(List<StockShortfall> shortfalls) {
        int count = shortfalls == null ? 0 : shortfalls.size();
        return "Không đủ tồn kho để xuất hàng cho " + count + " sản phẩm";
    }

    private static List<FieldErrorDetail> toFieldErrors(List<StockShortfall> shortfalls) {
        if (shortfalls == null || shortfalls.isEmpty()) {
            return List.of();
        }
        return shortfalls.stream()
                .map(InsufficientStockException::toFieldError)
                .toList();
    }

    private static FieldErrorDetail toFieldError(StockShortfall shortfall) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("productId", shortfall.productId());
        meta.put("sku", shortfall.sku());
        meta.put("availableStock", shortfall.availableStock());
        meta.put("requestedQuantity", shortfall.requestedQuantity());

        String detailMessage = String.format(
                "Sản phẩm %s chỉ còn %d, không thể xuất %d",
                shortfall.sku(),
                shortfall.availableStock(),
                shortfall.requestedQuantity()
        );
        return new FieldErrorDetail(shortfall.field(), DETAIL_CODE, detailMessage, Map.copyOf(meta));
    }

    /**
     * Captures the exact stock shortage for one line/product.
     */
    public record StockShortfall(
            String field,
            Long productId,
            String sku,
            int availableStock,
            int requestedQuantity
    ) {
    }
}
