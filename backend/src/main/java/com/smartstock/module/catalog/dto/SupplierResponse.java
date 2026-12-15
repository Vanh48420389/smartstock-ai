package com.smartstock.module.catalog.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartstock.module.catalog.entity.Supplier;

import java.time.OffsetDateTime;

/**
 * Supplier response DTO exposed by catalog REST endpoints.
 */
public record SupplierResponse(
        Long id,
        String code,
        String name,
        String phone,
        String email,
        String address,
        String taxCode,
        String note,
        @JsonProperty("isActive") boolean isActive,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static SupplierResponse from(Supplier supplier) {
        return new SupplierResponse(
                supplier.getId(),
                supplier.getCode(),
                supplier.getName(),
                supplier.getPhone(),
                supplier.getEmail(),
                supplier.getAddress(),
                supplier.getTaxCode(),
                supplier.getNote(),
                supplier.isActive(),
                supplier.getCreatedAt(),
                supplier.getUpdatedAt()
        );
    }
}
