package com.smartstock.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Unified REST API response envelope wrapping single objects, paginated results, and errors.
 */
public record ApiResponse<T>(
        boolean success,
        String code,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) T data,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<FieldErrorDetail> errors,
        OffsetDateTime timestamp,
        String traceId
) {
    public static final String SUCCESS_CODE = "SUCCESS";
    public static final String TRACE_ID_MDC_KEY = "traceId";

    public static <T> ApiResponse<T> ok(T data, String message) {
        return new ApiResponse<>(
                true,
                SUCCESS_CODE,
                message,
                data,
                null,
                OffsetDateTime.now(),
                MDC.get(TRACE_ID_MDC_KEY)
        );
    }

    public static <T> ApiResponse<T> ok(T data) {
        return ok(data, "Thao tác thành công");
    }

    public static <T> ApiResponse<T> error(String code, String message, List<FieldErrorDetail> errors) {
        List<FieldErrorDetail> safeErrors = errors == null ? List.of() : List.copyOf(errors);
        return new ApiResponse<>(
                false,
                code,
                message,
                null,
                safeErrors,
                OffsetDateTime.now(),
                MDC.get(TRACE_ID_MDC_KEY)
        );
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        return error(code, message, List.of());
    }

    public static <T> ApiResponse<T> errorWithData(String code, String message, T data) {
        return new ApiResponse<>(
                false,
                code,
                message,
                data,
                null,
                OffsetDateTime.now(),
                MDC.get(TRACE_ID_MDC_KEY)
        );
    }
}
