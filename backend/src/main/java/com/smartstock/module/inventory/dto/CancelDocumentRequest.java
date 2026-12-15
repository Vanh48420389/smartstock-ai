package com.smartstock.module.inventory.dto;

import jakarta.validation.constraints.Size;

/**
 * Request payload providing an optional reason when cancelling a stock receipt or stock issue.
 */
public record CancelDocumentRequest(
        @Size(max = 1000, message = "Lý do hủy phiếu tối đa 1000 ký tự")
        String cancelReason
) {
}
