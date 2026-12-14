package com.smartstock.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Standardized per-field or per-item error detail included in error responses.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldErrorDetail(
        String field,
        String code,
        String message,
        Map<String, Object> meta
) {
    public FieldErrorDetail(String field, String code, String message) {
        this(field, code, message, null);
    }
}
