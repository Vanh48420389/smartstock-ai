package com.smartstock.module.auth.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Admin request payload for activating or deactivating a user account.
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "Trạng thái kích hoạt không được để trống")
        Boolean isActive
) {
}
