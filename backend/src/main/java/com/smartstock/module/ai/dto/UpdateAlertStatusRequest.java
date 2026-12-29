package com.smartstock.module.ai.dto;

import com.smartstock.module.ai.entity.AlertStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for {@code PATCH /api/v1/ai/stock-alerts/{alertId}/status}.
 */
public record UpdateAlertStatusRequest(
        @NotNull(message = "Trạng thái cảnh báo không được để trống")
        AlertStatus alertStatus
) {
}
