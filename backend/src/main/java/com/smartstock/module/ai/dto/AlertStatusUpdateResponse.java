package com.smartstock.module.ai.dto;

import com.smartstock.module.ai.entity.AlertStatus;

import java.time.OffsetDateTime;

/**
 * Response payload for {@code PATCH /api/v1/ai/stock-alerts/{alertId}/status}.
 */
public record AlertStatusUpdateResponse(
        Long alertId,
        AlertStatus alertStatus,
        String handledBy,
        OffsetDateTime handledAt
) {
}
