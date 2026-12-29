package com.smartstock.module.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;

import java.time.OffsetDateTime;

/**
 * Public user representation returned in authentication and user management endpoints.
 */
public record UserDto(
        Long id,
        String username,
        String fullName,
        String email,
        Role role,
        @JsonProperty("isActive") boolean isActive,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt
) {
    public static UserDto from(User user) {
        return new UserDto(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getLastLoginAt(),
                user.getCreatedAt()
        );
    }
}
