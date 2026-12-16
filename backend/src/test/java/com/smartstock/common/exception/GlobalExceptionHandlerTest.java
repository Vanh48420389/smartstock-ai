package com.smartstock.common.exception;

import com.smartstock.common.config.TraceIdFilter;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.sql.SQLException;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    void insufficientStockException_returns409WithShortfallMeta() throws Exception {
        mockMvc.perform(get("/test/shortfall").header("X-Trace-Id", "trace-shortfall-1"))
                .andExpect(status().isConflict())
                .andExpect(header().string("X-Trace-Id", "trace-shortfall-1"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.traceId").value("trace-shortfall-1"))
                .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"))
                .andExpect(jsonPath("$.errors[0].meta.productId").value(12))
                .andExpect(jsonPath("$.errors[0].meta.sku").value("COCA-330ML"))
                .andExpect(jsonPath("$.errors[0].meta.availableStock").value(5))
                .andExpect(jsonPath("$.errors[0].meta.requestedQuantity").value(12));
    }

    @Test
    void businessException_mapsHttpStatusFromErrorCode() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy sản phẩm"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void methodArgumentNotValid_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void missingServletRequestPart_returns400ValidationError() throws Exception {
        mockMvc.perform(multipart("/test/upload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("file"));
    }

    @Test
    void methodNotSupported_returns405MethodNotAllowed() throws Exception {
        mockMvc.perform(delete("/test/validate"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void mediaTypeNotSupported_returns415UnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain text"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void unexpectedException_returns500WithoutLeakingInternalDetails() throws Exception {
        mockMvc.perform(get("/test/internal-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message", not(containsString("jdbc"))));
    }

    @Test
    void optimisticLockingFailure_returns409InvalidStateTransition() throws Exception {
        mockMvc.perform(get("/test/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(get("/test/jpa-optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void dataIntegrityViolation_mapsSqlState23505_23514_23503_andFallbackWithoutLeakingSql() throws Exception {
        mockMvc.perform(get("/test/integrity-unique"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        mockMvc.perform(get("/test/integrity-check-stock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        mockMvc.perform(get("/test/integrity-check-other"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/test/integrity-fk"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(get("/test/integrity-fallback"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.message", not(containsString("jdbc"))))
                .andExpect(jsonPath("$.message", not(containsString("SELECT"))));
    }

    record DummyPayload(@NotBlank(message = "Tên không được trống") String name) {}

    @RestController
    static class TestController {
        @GetMapping("/test/shortfall")
        void throwShortfall() {
            throw new InsufficientStockException(List.of(
                    new InsufficientStockException.StockShortfall("items[0].quantity", 12L, "COCA-330ML", 5, 12)
            ));
        }

        @GetMapping("/test/not-found")
        void throwNotFound() {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy sản phẩm");
        }

        @PostMapping("/test/validate")
        String validate(@Valid @RequestBody DummyPayload payload) {
            return payload.name();
        }

        @PostMapping(value = "/test/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        String upload(@RequestPart("file") MultipartFile file) {
            return file.getOriginalFilename();
        }

        @GetMapping("/test/internal-error")
        void throwInternal() {
            throw new IllegalStateException("jdbc:postgresql://internal-secret-host/db");
        }

        @GetMapping("/test/optimistic-lock")
        void throwOptimisticLock() {
            throw new ObjectOptimisticLockingFailureException("Product", 1L);
        }

        @GetMapping("/test/jpa-optimistic-lock")
        void throwJpaOptimisticLock() {
            throw new OptimisticLockException("Row updated concurrently");
        }

        @GetMapping("/test/integrity-unique")
        void throwUniqueViolation() {
            SQLException sqlEx = new SQLException("ERROR: duplicate key value violates unique constraint \"uq_products_sku\"", "23505");
            throw new DataIntegrityViolationException("could not execute statement",
                    new ConstraintViolationException("unique", sqlEx, "uq_products_sku"));
        }

        @GetMapping("/test/integrity-check-stock")
        void throwCurrentStockCheckViolation() {
            SQLException sqlEx = new SQLException("ERROR: new row for relation \"products\" violates check constraint \"ck_products_current_stock\"", "23514");
            throw new DataIntegrityViolationException("could not execute statement",
                    new ConstraintViolationException("check", sqlEx, "ck_products_current_stock"));
        }

        @GetMapping("/test/integrity-check-other")
        void throwOtherCheckViolation() {
            SQLException sqlEx = new SQLException("ERROR: new row for relation \"products\" violates check constraint \"ck_products_sell_price\"", "23514");
            throw new DataIntegrityViolationException("could not execute statement",
                    new ConstraintViolationException("check", sqlEx, "ck_products_sell_price"));
        }

        @GetMapping("/test/integrity-fk")
        void throwForeignKeyViolation() {
            SQLException sqlEx = new SQLException("ERROR: update or delete on table \"suppliers\" violates foreign key constraint", "23503");
            throw new DataIntegrityViolationException("could not execute statement", sqlEx);
        }

        @GetMapping("/test/integrity-fallback")
        void throwFallbackIntegrityViolation() {
            SQLException sqlEx = new SQLException("jdbc:postgresql://secret-db SELECT * FROM users", "XX000");
            throw new DataIntegrityViolationException("could not execute statement", sqlEx);
        }
    }
}
