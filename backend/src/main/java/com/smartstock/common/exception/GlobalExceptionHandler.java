package com.smartstock.common.exception;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.FieldErrorDetail;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Centralized REST exception translator returning standard {@link ApiResponse} payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AiInvalidDocumentException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleAiInvalidDocument(AiInvalidDocumentException ex) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("scanLogId", ex.getScanLogId());
        payload.put("status", ex.getScanStatus());
        return ResponseEntity
                .status(ErrorCode.AI_INVALID_DOCUMENT.getHttpStatus())
                .body(ApiResponse.errorWithData(ErrorCode.AI_INVALID_DOCUMENT.getCode(), ex.getMessage(), payload));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(ApiResponse.error(errorCode.getCode(), ex.getMessage(), ex.getErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        List<FieldErrorDetail> details = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::toFieldErrorDetail)
                .toList();
        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.getCode(), "Dữ liệu đầu vào không hợp lệ", details));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldErrorDetail> details = ex.getConstraintViolations()
                .stream()
                .map(violation -> new FieldErrorDetail(
                        violation.getPropertyPath().toString(),
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        violation.getMessage()
                ))
                .toList();
        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.getCode(), "Dữ liệu đầu vào không hợp lệ", details));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.getCode(), "Tham số yêu cầu không hợp lệ"));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleMalformedRequest(Exception ex) {
        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.VALIDATION_ERROR.getCode(), "Yêu cầu không đúng định dạng hoặc thiếu tham số"));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingServletRequestPart(MissingServletRequestPartException ex) {
        List<FieldErrorDetail> details = List.of(new FieldErrorDetail(
                ex.getRequestPartName(),
                ErrorCode.VALIDATION_ERROR.getCode(),
                "Thiếu phần dữ liệu bắt buộc"
        ));
        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                .body(ApiResponse.error(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        "Thiếu phần dữ liệu tải lên bắt buộc",
                        details
                ));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity
                .status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.error("METHOD_NOT_ALLOWED", "Phương thức HTTP không được hỗ trợ cho endpoint này"));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity
                .status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResponse.error("UNSUPPORTED_MEDIA_TYPE", "Định dạng Content-Type không được hỗ trợ"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity
                .status(ErrorCode.INVALID_FILE_FORMAT.getHttpStatus())
                .body(ApiResponse.error(
                        ErrorCode.INVALID_FILE_FORMAT.getCode(),
                        "Dung lượng tệp tải lên vượt quá giới hạn cho phép (tối đa 10MB)"
                ));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthenticationException(AuthenticationException ex) {
        return ResponseEntity
                .status(ErrorCode.UNAUTHORIZED.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.UNAUTHORIZED.getCode(), "Chưa xác thực hoặc phiên đăng nhập đã hết hạn"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDeniedException(AccessDeniedException ex) {
        return ResponseEntity
                .status(ErrorCode.FORBIDDEN.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.FORBIDDEN.getCode(), "Bạn không có quyền thực hiện thao tác này"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        return ResponseEntity
                .status(ErrorCode.RESOURCE_NOT_FOUND.getHttpStatus())
                .body(ApiResponse.error(ErrorCode.RESOURCE_NOT_FOUND.getCode(), "Không tìm thấy tài nguyên yêu cầu"));
    }

    @ExceptionHandler({
            ObjectOptimisticLockingFailureException.class,
            OptimisticLockException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleOptimisticLockingFailure(Exception ex) {
        log.warn("Optimistic locking conflict: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.INVALID_STATE_TRANSITION.getHttpStatus())
                .body(ApiResponse.error(
                        ErrorCode.INVALID_STATE_TRANSITION.getCode(),
                        "Dữ liệu vừa được cập nhật bởi thao tác khác. Vui lòng tải lại và thử lại."
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        SqlIntegrityMetadata metadata = extractSqlIntegrityMetadata(ex);
        String sqlState = metadata.sqlState();
        String constraint = metadata.constraintName();

        log.warn("Data integrity violation (sqlState={}, constraint={})", sqlState, constraint);

        if ("23505".equals(sqlState)) {
            return ResponseEntity
                    .status(ErrorCode.DUPLICATE_RESOURCE.getHttpStatus())
                    .body(ApiResponse.error(
                            ErrorCode.DUPLICATE_RESOURCE.getCode(),
                            "Dữ liệu bị trùng lặp với bản ghi đã tồn tại"
                    ));
        }

        if ("23514".equals(sqlState)) {
            String constraintLower = constraint != null ? constraint.toLowerCase(Locale.ROOT) : "";
            String messageLower = metadata.message() != null ? metadata.message().toLowerCase(Locale.ROOT) : "";
            if (constraintLower.contains("current_stock") || messageLower.contains("current_stock")) {
                return ResponseEntity
                        .status(ErrorCode.INSUFFICIENT_STOCK.getHttpStatus())
                        .body(ApiResponse.error(
                                ErrorCode.INSUFFICIENT_STOCK.getCode(),
                                "Không đủ tồn kho để thực hiện giao dịch"
                        ));
            }
            return ResponseEntity
                    .status(ErrorCode.VALIDATION_ERROR.getHttpStatus())
                    .body(ApiResponse.error(
                            ErrorCode.VALIDATION_ERROR.getCode(),
                            "Dữ liệu vi phạm ràng buộc kiểm tra hợp lệ"
                    ));
        }

        if ("23503".equals(sqlState)) {
            return ResponseEntity
                    .status(ErrorCode.INVALID_STATE_TRANSITION.getHttpStatus())
                    .body(ApiResponse.error(
                            ErrorCode.INVALID_STATE_TRANSITION.getCode(),
                            "Không thể thực hiện thao tác do dữ liệu đang được tham chiếu hoặc tham chiếu không hợp lệ"
                    ));
        }

        return ResponseEntity
                .status(ErrorCode.INVALID_STATE_TRANSITION.getHttpStatus())
                .body(ApiResponse.error(
                        ErrorCode.INVALID_STATE_TRANSITION.getCode(),
                        "Thao tác xung đột với dữ liệu hiện tại. Vui lòng tải lại và thử lại."
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception ex) {
        log.error("Unhandled exception while processing request", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("INTERNAL_SERVER_ERROR", "Đã xảy ra lỗi hệ thống, vui lòng thử lại sau"));
    }

    private SqlIntegrityMetadata extractSqlIntegrityMetadata(Throwable root) {
        String sqlState = null;
        String constraintName = null;
        String message = null;

        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = root;
        while (current != null && visited.add(current)) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException hibernateCve) {
                if (hibernateCve.getSQLState() != null && !hibernateCve.getSQLState().isBlank()) {
                    sqlState = hibernateCve.getSQLState();
                }
                if (hibernateCve.getConstraintName() != null && !hibernateCve.getConstraintName().isBlank()) {
                    constraintName = hibernateCve.getConstraintName();
                }
                SQLException nestedSql = hibernateCve.getSQLException();
                if (nestedSql != null) {
                    if (nestedSql.getSQLState() != null && !nestedSql.getSQLState().isBlank()) {
                        sqlState = nestedSql.getSQLState();
                    }
                    if (nestedSql.getMessage() != null) {
                        message = nestedSql.getMessage();
                    }
                }
            } else if (current instanceof SQLException sqlEx) {
                if (sqlEx.getSQLState() != null && !sqlEx.getSQLState().isBlank()) {
                    sqlState = sqlEx.getSQLState();
                }
                if (sqlEx.getMessage() != null) {
                    message = sqlEx.getMessage();
                }
            }
            current = current.getCause();
        }
        return new SqlIntegrityMetadata(sqlState, constraintName, message);
    }

    private record SqlIntegrityMetadata(String sqlState, String constraintName, String message) {}

    private FieldErrorDetail toFieldErrorDetail(FieldError fieldError) {
        String message = fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage()
                : "Giá trị không hợp lệ";
        return new FieldErrorDetail(fieldError.getField(), ErrorCode.VALIDATION_ERROR.getCode(), message);
    }
}
