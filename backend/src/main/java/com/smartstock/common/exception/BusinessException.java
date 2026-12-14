package com.smartstock.common.exception;

import com.smartstock.common.api.FieldErrorDetail;

import java.util.List;

/**
 * Base domain exception mapped cleanly to standardized {@link com.smartstock.common.api.ApiResponse} errors.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<FieldErrorDetail> errors;

    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, List.of());
    }

    public BusinessException(ErrorCode errorCode, String message, List<FieldErrorDetail> errors) {
        super(message);
        this.errorCode = errorCode;
        this.errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public BusinessException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.errors = List.of();
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public List<FieldErrorDetail> getErrors() {
        return errors;
    }
}
