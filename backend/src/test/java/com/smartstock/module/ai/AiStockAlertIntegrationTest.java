package com.smartstock.module.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.module.ai.client.AiCallResult;
import com.smartstock.module.ai.client.AiProviderClient;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema.LowStockAiAlertItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AiStockAlertIntegrationTest {

    @MockitoBean
    private AiProviderClient aiProviderClient;

    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;

    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> deactivatedExistingProductIds = new ArrayList<>();
    private final List<UUID> createdBatchIds = new ArrayList<>();

    @Autowired
    AiStockAlertIntegrationTest(
            MockMvc mockMvc,
            ObjectMapper objectMapper,
            JdbcTemplate jdbcTemplate
    ) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @BeforeEach
    void setUp() {
        reset(aiProviderClient);
        createdProductIds.clear();
        deactivatedExistingProductIds.clear();
        createdBatchIds.clear();

        // Isolate v_product_sales_velocity_30d & latest-batch cache from any leftover data
        List<Long> existingActive = jdbcTemplate.queryForList(
                "SELECT id FROM products WHERE is_active = TRUE",
                Long.class
        );
        deactivatedExistingProductIds.addAll(existingActive);
        for (Long id : existingActive) {
            jdbcTemplate.update("UPDATE products SET is_active = FALSE WHERE id = ?", id);
        }
        // Clear any existing alert rows? Only track created batches unless DB already had alerts:
        jdbcTemplate.update("DELETE FROM ai_stock_alerts");
    }

    @AfterEach
    void cleanup() {
        for (UUID batchId : createdBatchIds) {
            jdbcTemplate.update("DELETE FROM ai_stock_alerts WHERE analysis_batch_id = ?", batchId);
        }
        jdbcTemplate.update("DELETE FROM ai_stock_alerts");
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
        }
        for (Long id : deactivatedExistingProductIds) {
            jdbcTemplate.update("UPDATE products SET is_active = TRUE WHERE id = ?", id);
        }
    }

    @Test
    void analyze_withSalesHistory30d_callsLlmPersistsBatch_andCachesSubsequentCall() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        Long staffUserId = getUserId("staff");
        String suffix = shortId();

        // Aquafina doc vector: currentStock=18, min=30, sold7d=84, soldPrev23d=150 (sold30d=234)
        long aquaId = insertProduct("ALT-AQUA-" + suffix, "Nước suối Aquafina " + suffix, "chai", 18, 30);
        insertOutMovement(aquaId, 150, 18 + 84 + 150, Instant.now().minus(12, ChronoUnit.DAYS), staffUserId);
        insertOutMovement(aquaId, 84, 18 + 84, Instant.now().minus(2, ChronoUnit.DAYS), staffUserId);

        // Healthy product that must NOT appear in AI input
        long healthyId = insertProduct("ALT-HLTH-" + suffix, "Hàng ổn định " + suffix, "chai", 200, 10);
        insertOutMovement(healthyId, 30, 230, Instant.now().minus(5, ChronoUnit.DAYS), staffUserId);

        AtomicBoolean txActiveDuringAiCall = new AtomicBoolean(true);
        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class))).thenAnswer(invocation -> {
            txActiveDuringAiCall.set(TransactionSynchronizationManager.isActualTransactionActive());
            LowStockAiInput input = invocation.getArgument(0);
            assertThat(input.targetCoverDays()).isEqualTo(14);
            assertThat(input.products()).hasSize(1);
            LowStockAiInput.LowStockProductMetrics m = input.products().get(0);
            assertThat(m.productId()).isEqualTo(aquaId);
            assertThat(m.avgDaily7d()).isEqualByComparingTo("12.00");
            assertThat(m.avgDailyPrev23d()).isEqualByComparingTo("6.52");
            assertThat(m.avgDaily30d()).isEqualByComparingTo("7.80");
            assertThat(m.velocityChangePct()).isEqualByComparingTo("84.05");
            assertThat(m.effectiveDailyRate()).isEqualByComparingTo("10.74");
            assertThat(m.estimatedDaysLeft()).isEqualByComparingTo("1.7");
            assertThat(m.baselineReorderQty()).isEqualTo(133);

            LowStockAiOutputSchema output = new LowStockAiOutputSchema(
                    "Hiện có 1 mặt hàng cần ưu tiên nhập gấp do sức bán tăng mạnh.",
                    List.of(new LowStockAiAlertItem(
                            aquaId,
                            "CRITICAL",
                            "SALES_SPIKE",
                            "Tồn kho chỉ còn 18 chai (dưới ngưỡng 30). Tốc độ bán 7 ngày qua đạt 12.00 chai/ngày, tăng 84.05% so với mức 6.52 chai/ngày trước đó.",
                            150,
                            "Đặt nhập gấp tối thiểu 150 chai trong hôm nay để đảm bảo bán 14 ngày tới."
                    ))
            );
            return new AiCallResult<>(output, "{\"ok\":true}", "GEMINI", "gemini-2.5-flash", 250, 110, 1200);
        });

        // First call -> fresh LLM call
        MvcResult firstResult = mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetCoverDays": 14, "maxItems": 20, "forceRefresh": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.fromCache").value(false))
                .andExpect(jsonPath("$.data.isFallback").value(false))
                .andExpect(jsonPath("$.data.providerName").value("GEMINI"))
                .andExpect(jsonPath("$.data.modelName").value("gemini-2.5-flash"))
                .andExpect(jsonPath("$.data.targetCoverDays").value(14))
                .andExpect(jsonPath("$.data.summaryCounts.critical").value(1))
                .andExpect(jsonPath("$.data.summaryCounts.high").value(0))
                .andExpect(jsonPath("$.data.summaryCounts.medium").value(0))
                .andExpect(jsonPath("$.data.alerts.length()").value(1))
                .andExpect(jsonPath("$.data.alerts[0].productId").value(aquaId))
                .andExpect(jsonPath("$.data.alerts[0].urgencyLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.data.alerts[0].reasonCode").value("SALES_SPIKE"))
                .andExpect(jsonPath("$.data.alerts[0].suggestedReorderQty").value(150))
                .andExpect(jsonPath("$.data.alerts[0].alertStatus").value("OPEN"))
                .andExpect(jsonPath("$.data.alerts[0].metrics.soldLast7d").value(84))
                .andExpect(jsonPath("$.data.alerts[0].metrics.soldLast30d").value(234))
                .andExpect(jsonPath("$.data.alerts[0].metrics.avgDailyPrev23d").value(6.52))
                .andExpect(jsonPath("$.data.alerts[0].metrics.velocityChangePct").value(84.05))
                .andExpect(jsonPath("$.data.alerts[0].metrics.estimatedDaysLeft").value(1.7))
                .andReturn();

        assertThat(txActiveDuringAiCall.get()).isFalse();

        JsonNode firstRoot = objectMapper.readTree(firstResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        UUID batchId = UUID.fromString(firstRoot.path("data").path("analysisBatchId").asText());
        createdBatchIds.add(batchId);

        // Second call within 6h with same targetCoverDays & forceRefresh=false -> cache hit, LLM called ONCE
        mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetCoverDays": 14, "maxItems": 20, "forceRefresh": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.analysisBatchId").value(batchId.toString()))
                .andExpect(jsonPath("$.data.fromCache").value(true))
                .andExpect(jsonPath("$.data.isFallback").value(false))
                .andExpect(jsonPath("$.data.alerts.length()").value(1));

        verify(aiProviderClient, times(1)).analyzeLowStock(any(LowStockAiInput.class));

        // GET persisted batch filtered by status=OPEN
        mockMvc.perform(get("/api/v1/ai/stock-alerts?status=OPEN")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.analysisBatchId").value(batchId.toString()))
                .andExpect(jsonPath("$.data.fromCache").value(true))
                .andExpect(jsonPath("$.data.alerts.length()").value(1))
                .andExpect(jsonPath("$.data.alerts[0].productId").value(aquaId));
    }

    @Test
    void analyze_stripsHallucinatedProductId_andBackfillsOmittedCandidate() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        Long staffUserId = getUserId("staff");
        String suffix = shortId();

        long prodA = insertProduct("ALT-HAL-A-" + suffix, "Sản phẩm A " + suffix, "chai", 0, 15);
        long prodB = insertProduct("ALT-HAL-B-" + suffix, "Sản phẩm B " + suffix, "lon", 5, 20);
        insertOutMovement(prodB, 21, 26, Instant.now().minus(3, ChronoUnit.DAYS), staffUserId);

        LowStockAiOutputSchema output = new LowStockAiOutputSchema(
                "Tóm tắt kết quả phân tích từ LLM.",
                List.of(
                        new LowStockAiAlertItem(
                                999999L,
                                "CRITICAL",
                                "OUT_OF_STOCK",
                                "Sản phẩm ảo không có trong danh sách ứng viên gửi lên mô hình AI.",
                                50,
                                "Không nên giữ lại cảnh báo này trong hệ thống."
                        ),
                        new LowStockAiAlertItem(
                                prodA,
                                "CRITICAL",
                                "OUT_OF_STOCK",
                                "Sản phẩm A đã hết sạch tồn kho (0 chai, dưới ngưỡng 15 chai). Cần bổ sung khẩn cấp.",
                                30,
                                "Liên hệ nhà cung cấp đặt gấp 30 chai ngay hôm nay."
                        )
                        // prodB is intentionally omitted by LLM
                )
        );
        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class)))
                .thenReturn(new AiCallResult<>(output, "{}", "GEMINI", "gemini-2.5-flash", 200, 100, 900));

        MvcResult result = mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alerts.length()").value(2))
                .andReturn();

        JsonNode alerts = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("alerts");
        List<Long> returnedProductIds = new ArrayList<>();
        alerts.forEach(node -> returnedProductIds.add(node.path("productId").asLong()));

        assertThat(returnedProductIds).containsExactlyInAnyOrder(prodA, prodB);
        assertThat(returnedProductIds).doesNotContain(999999L);

        Integer hallucinatedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_stock_alerts WHERE product_id = 999999",
                Integer.class
        );
        assertThat(hallucinatedCount).isZero();

        Boolean prodBFallback = jdbcTemplate.queryForObject(
                "SELECT is_fallback FROM ai_stock_alerts WHERE product_id = ?",
                Boolean.class,
                prodB
        );
        assertThat(prodBFallback).isTrue();
    }

    @Test
    void analyze_whenLlmThrowsProviderError_degradesToRuleBasedFallback() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long prodId = insertProduct("ALT-FBK-" + suffix, "Sản phẩm Fallback " + suffix, "hộp", 0, 12);

        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_PROVIDER_ERROR, "Gemini upstream timeout"));

        MvcResult result = mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.isFallback").value(true))
                .andExpect(jsonPath("$.data.fromCache").value(false))
                .andExpect(jsonPath("$.data.providerName").value("RULE_BASED"))
                .andExpect(jsonPath("$.data.alerts.length()").value(1))
                .andExpect(jsonPath("$.data.alerts[0].productId").value(prodId))
                .andExpect(jsonPath("$.data.alerts[0].urgencyLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.data.alerts[0].reasonCode").value("OUT_OF_STOCK"))
                .andReturn();

        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        assertThat(data.path("executiveSummary").asText()).contains("Sản phẩm Fallback");
        assertThat(data.path("alerts").get(0).path("aiExplanation").asText()).contains("0 hộp");

        Boolean dbFallback = jdbcTemplate.queryForObject(
                "SELECT is_fallback FROM ai_stock_alerts WHERE product_id = ?",
                Boolean.class,
                prodId
        );
        assertThat(dbFallback).isTrue();
    }

    @Test
    void analyze_forceRefreshWithin5Minutes_returns429RateLimited() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        insertProduct("ALT-RL-" + suffix, "Sản phẩm RateLimit " + suffix, "chai", 2, 10);

        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_PROVIDER_ERROR, "Simulated error"));

        mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetCoverDays": 14, "maxItems": 20, "forceRefresh": true}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_RATE_LIMITED"));

        verify(aiProviderClient, times(1)).analyzeLowStock(any(LowStockAiInput.class));
    }

    @Test
    void updateAlertStatus_marksOrderedWithHandledByAndAt() throws Exception {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        insertProduct("ALT-UPD-" + suffix, "Sản phẩm Cập Nhật " + suffix, "chai", 1, 10);

        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_PROVIDER_ERROR, "Fallback for test"));

        MvcResult analyzeResult = mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn();

        long alertId = objectMapper.readTree(analyzeResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("alerts").get(0).path("alertId").asLong();

        mockMvc.perform(patch("/api/v1/ai/stock-alerts/" + alertId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alertStatus": "ORDERED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.alertId").value(alertId))
                .andExpect(jsonPath("$.data.alertStatus").value("ORDERED"))
                .andExpect(jsonPath("$.data.handledBy").isNotEmpty())
                .andExpect(jsonPath("$.data.handledAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/ai/stock-alerts?status=OPEN")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alerts.length()").value(0));

        mockMvc.perform(patch("/api/v1/ai/stock-alerts/99999999/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"alertStatus": "ACKNOWLEDGED"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void analyze_whenNoLowStockCandidates_skipsLlmAndReturnsHealthyEmptyBatch() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        insertProduct("ALT-OK-" + suffix, "Sản phẩm dồi dào " + suffix, "chai", 100, 10);

        mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.fromCache").value(false))
                .andExpect(jsonPath("$.data.isFallback").value(false))
                .andExpect(jsonPath("$.data.alerts.length()").value(0))
                .andExpect(jsonPath("$.data.summaryCounts.critical").value(0))
                .andExpect(jsonPath("$.data.summaryCounts.high").value(0))
                .andExpect(jsonPath("$.data.summaryCounts.medium").value(0))
                .andExpect(jsonPath("$.data.executiveSummary").value(
                        "Tồn kho hiện tại ổn định, chưa có mặt hàng nào dưới ngưỡng tối thiểu hoặc có nguy cơ hết hàng trong 7 ngày tới."
                ));

        verifyNoInteractions(aiProviderClient);
    }

    @Test
    void analyze_whenLlmReturnsOnlyHallucinatedProduct_regeneratesRuleBasedSummaryAndSetsFallbackTrue() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String productName = "Sản phẩm Thực Tế " + suffix;
        long prodId = insertProduct("ALT-ONLYHAL-" + suffix, productName, "hộp", 0, 12);

        String bogusSummary = "Kho hoàn toàn ổn định, không có rủi ro nào.";
        LowStockAiOutputSchema output = new LowStockAiOutputSchema(
                bogusSummary,
                List.of(new LowStockAiAlertItem(
                        999999L,
                        "CRITICAL",
                        "OUT_OF_STOCK",
                        "Sản phẩm ảo không hề tồn tại trong danh sách ứng viên kho.",
                        50,
                        "Không được phép giữ lại cảnh báo này trong hệ thống."
                ))
        );
        when(aiProviderClient.analyzeLowStock(any(LowStockAiInput.class)))
                .thenReturn(new AiCallResult<>(output, "{}", "GEMINI", "gemini-2.5-flash", 150, 80, 750));

        MvcResult result = mockMvc.perform(post("/api/v1/ai/stock-alerts/analyze")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.isFallback").value(true))
                .andExpect(jsonPath("$.data.providerName").value("RULE_BASED"))
                .andExpect(jsonPath("$.data.modelName").value("deterministic-fallback-v1"))
                .andExpect(jsonPath("$.data.alerts.length()").value(1))
                .andExpect(jsonPath("$.data.alerts[0].productId").value(prodId))
                .andExpect(jsonPath("$.data.alerts[0].urgencyLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.data.alerts[0].reasonCode").value("OUT_OF_STOCK"))
                .andReturn();

        String returnedSummary = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("executiveSummary").asText();
        assertThat(returnedSummary)
                .doesNotContain("Kho hoàn toàn ổn định")
                .contains("1 mức nguy kịch")
                .contains(productName);

        Integer hallucinatedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_stock_alerts WHERE product_id = 999999",
                Integer.class
        );
        assertThat(hallucinatedCount).isZero();

        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT is_fallback, executive_summary FROM ai_stock_alerts WHERE product_id = ?",
                prodId
        );
        assertThat(dbRow.get("is_fallback")).isEqualTo(true);
        assertThat(String.valueOf(dbRow.get("executive_summary")))
                .doesNotContain("Kho hoàn toàn ổn định")
                .contains(productName);
    }

    private long insertProduct(String sku, String name, String unit, int currentStock, int minThreshold) {
        Long id = jdbcTemplate.queryForObject(
                """
                        INSERT INTO products (sku, name, unit, import_price, sell_price, current_stock, min_stock_threshold, is_active)
                        VALUES (?, ?, ?, 1000.00, 2000.00, ?, ?, TRUE)
                        RETURNING id
                        """,
                Long.class,
                sku, name, unit, currentStock, minThreshold
        );
        assertThat(id).isNotNull();
        createdProductIds.add(id);
        return id;
    }

    private void insertOutMovement(long productId, int qty, int stockBefore, Instant createdAt, long createdBy) {
        int stockAfter = stockBefore - qty;
        jdbcTemplate.update(
                """
                        INSERT INTO stock_movements (
                            product_id, movement_type, quantity_change, stock_before, stock_after,
                            unit_price, reference_type, note, created_by, created_at
                        ) VALUES (?, 'OUT_ISSUE', ?, ?, ?, 2000.00, 'STOCK_ISSUE', 'Seed test velocity', ?, ?)
                        """,
                productId, -qty, stockBefore, stockAfter, createdBy, Timestamp.from(createdAt)
        );
    }

    private Long getUserId(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = ?",
                Long.class,
                username
        );
    }

    private String loginAccessToken(String username, String password) throws Exception {
        Map<String, String> credentials = Map.of("username", username, "password", password);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(credentials)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("accessToken").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
