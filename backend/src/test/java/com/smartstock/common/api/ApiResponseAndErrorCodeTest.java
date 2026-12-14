package com.smartstock.common.api;

import com.smartstock.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ApiResponseAndErrorCodeTest {

    @Test
    void errorCode_mapsAll11SpecErrorCodesToExpectedHttpStatus() {
        assertThat(ErrorCode.values()).hasSize(11);
        assertThat(ErrorCode.VALIDATION_ERROR.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ErrorCode.INVALID_FILE_FORMAT.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ErrorCode.UNAUTHORIZED.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.FORBIDDEN.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.RESOURCE_NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ErrorCode.DUPLICATE_RESOURCE.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.INSUFFICIENT_STOCK.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.INVALID_STATE_TRANSITION.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.AI_INVALID_DOCUMENT.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(ErrorCode.AI_RATE_LIMITED.getHttpStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(ErrorCode.AI_PROVIDER_ERROR.getHttpStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void apiResponseOk_populatesSuccessFieldsAndMdcTraceId() {
        MDC.put("traceId", "trace-ok-123");
        try {
            ApiResponse<String> response = ApiResponse.ok("payload", "Thao tác thành công");

            assertThat(response.success()).isTrue();
            assertThat(response.code()).isEqualTo("SUCCESS");
            assertThat(response.message()).isEqualTo("Thao tác thành công");
            assertThat(response.data()).isEqualTo("payload");
            assertThat(response.errors()).isNull();
            assertThat(response.timestamp()).isNotNull();
            assertThat(response.traceId()).isEqualTo("trace-ok-123");
        } finally {
            MDC.remove("traceId");
        }
    }

    @Test
    void apiResponseError_populatesErrorFieldsAndMdcTraceId() {
        MDC.put("traceId", "trace-err-456");
        try {
            FieldErrorDetail detail = new FieldErrorDetail(
                    "sku",
                    "VALIDATION_ERROR",
                    "SKU không được để trống",
                    Map.of("rejectedValue", "")
            );
            ApiResponse<Void> response = ApiResponse.error("VALIDATION_ERROR", "Dữ liệu không hợp lệ", List.of(detail));

            assertThat(response.success()).isFalse();
            assertThat(response.code()).isEqualTo("VALIDATION_ERROR");
            assertThat(response.message()).isEqualTo("Dữ liệu không hợp lệ");
            assertThat(response.data()).isNull();
            assertThat(response.errors()).containsExactly(detail);
            assertThat(response.timestamp()).isNotNull();
            assertThat(response.traceId()).isEqualTo("trace-err-456");
        } finally {
            MDC.remove("traceId");
        }
    }

    @Test
    void pageResponseFrom_mapsSpringPageMetadata() {
        Page<String> page = new PageImpl<>(List.of("item-1", "item-2"), PageRequest.of(0, 2), 5);

        PageResponse<String> pageResponse = PageResponse.from(page);

        assertThat(pageResponse.items()).containsExactly("item-1", "item-2");
        assertThat(pageResponse.page()).isZero();
        assertThat(pageResponse.size()).isEqualTo(2);
        assertThat(pageResponse.totalElements()).isEqualTo(5);
        assertThat(pageResponse.totalPages()).isEqualTo(3);
        assertThat(pageResponse.hasNext()).isTrue();
    }
}
