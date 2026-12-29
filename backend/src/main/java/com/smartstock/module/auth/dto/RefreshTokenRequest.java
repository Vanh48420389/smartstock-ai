package com.smartstock.module.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for {@code POST /api/v1/auth/refresh}.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token không được để trống")
        String refreshToken
) {
}
