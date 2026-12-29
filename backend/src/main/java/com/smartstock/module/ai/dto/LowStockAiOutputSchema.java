package com.smartstock.module.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Typed structured-output contract for AI low-stock analysis matching
 * {@code prompts/low-stock-alert-schema.json}.
 */
public record LowStockAiOutputSchema(
        @NotBlank String executiveSummary,
        @NotNull List<@NotNull @Valid LowStockAiAlertItem> alerts
) {
    public record LowStockAiAlertItem(
            @NotNull Long productId,
            @NotBlank @Pattern(regexp = "CRITICAL|HIGH|MEDIUM") String urgencyLevel,
            @NotBlank @Pattern(regexp = "OUT_OF_STOCK|SALES_SPIKE|PROJECTED_STOCKOUT|BELOW_THRESHOLD_STEADY|SLOW_MOVING_LOW_STOCK") String reasonCode,
            @NotBlank @Size(min = 20, max = 500) String explanation,
            @NotNull @Min(0) Integer suggestedReorderQty,
            @NotBlank @Size(min = 10, max = 250) String actionAdvice
    ) {
    }
}
