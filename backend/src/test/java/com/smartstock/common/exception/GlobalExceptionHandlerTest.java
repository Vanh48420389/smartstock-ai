package com.smartstock.common.exception;

import com.smartstock.common.config.TraceIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    void unexpectedException_returns500WithoutLeakingInternalDetails() throws Exception {
        mockMvc.perform(get("/test/internal-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message", not(containsString("jdbc"))));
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

        @GetMapping("/test/internal-error")
        void throwInternal() {
            throw new IllegalStateException("jdbc:postgresql://internal-secret-host/db");
        }
    }
}
