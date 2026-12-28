package com.smartstock.module.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.module.ai.client.AiCallResult;
import com.smartstock.module.ai.client.AiProviderClient;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.entity.AiScanLog;
import com.smartstock.module.ai.repository.AiScanLogRepository;
import com.smartstock.module.ai.service.AiReceiptScanService;
import com.smartstock.module.ai.dto.AiReceiptConfirmRequest;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.common.security.UserPrincipal;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AiReceiptScanIntegrationTest {

    private static final Path TEMP_STORAGE_DIR = createTempStorageDir();

    // Minimal valid JPEG signature bytes
    private static final byte[] VALID_JPEG_BYTES = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0,
            0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01,
            0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            (byte) 0xFF, (byte) 0xD9
    };

    @DynamicPropertySource
    static void registerStorageDir(DynamicPropertyRegistry registry) {
        registry.add("app.storage.local-dir", () -> TEMP_STORAGE_DIR.toAbsolutePath().toString());
    }

    @MockitoBean
    private AiProviderClient aiProviderClient;

    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;
    private final AiReceiptScanService aiReceiptScanService;
    private final UserRepository userRepository;
    private final AiScanLogRepository aiScanLogRepository;

    private final List<Long> createdScanLogIds = new ArrayList<>();
    private final List<Long> createdReceiptIds = new ArrayList<>();
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @Autowired
    AiReceiptScanIntegrationTest(
            MockMvc mockMvc,
            ObjectMapper objectMapper,
            JdbcTemplate jdbcTemplate,
            AiReceiptScanService aiReceiptScanService,
            UserRepository userRepository,
            AiScanLogRepository aiScanLogRepository
    ) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.aiReceiptScanService = aiReceiptScanService;
        this.userRepository = userRepository;
        this.aiScanLogRepository = aiScanLogRepository;
    }

    @BeforeEach
    void setUp() {
        reset(aiProviderClient);
        createdScanLogIds.clear();
        createdReceiptIds.clear();
        createdProductIds.clear();
        createdSupplierIds.clear();
        createdUserIds.clear();
    }

    @AfterEach
    void cleanup() {
        for (Long scanLogId : createdScanLogIds) {
            jdbcTemplate.update("UPDATE ai_scan_logs SET linked_receipt_id = NULL WHERE id = ?", scanLogId);
        }
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM stock_receipt_items WHERE product_id = ?", productId);
        }
        for (Long receiptId : createdReceiptIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE reference_type = 'STOCK_RECEIPT' AND reference_id = ?", receiptId);
            jdbcTemplate.update("DELETE FROM stock_receipts WHERE id = ?", receiptId);
        }
        for (Long scanLogId : createdScanLogIds) {
            jdbcTemplate.update("DELETE FROM stock_receipts WHERE ai_scan_log_id = ?", scanLogId);
            jdbcTemplate.update("DELETE FROM ai_scan_logs WHERE id = ?", scanLogId);
        }
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
        }
        for (Long supplierId : createdSupplierIds) {
            jdbcTemplate.update("DELETE FROM suppliers WHERE id = ?", supplierId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @AfterAll
    static void cleanupStorageDir() throws IOException {
        if (Files.exists(TEMP_STORAGE_DIR)) {
            try (Stream<Path> walk = Files.walk(TEMP_STORAGE_DIR)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // best effort cleanup
                    }
                });
            }
        }
    }

    @Test
    void scan_validInvoiceImage_extractsMatchesFlagsWarnings_andDoesNotModifyStock() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String taxCode = "030" + suffix.substring(0, 7);
        String sku = "AISKU-" + suffix;

        long supplierId = createSupplier(staffToken, "NCC-AI-" + suffix, "Cong ty Phan Phoi " + suffix, "090" + suffix.substring(0, 7), taxCode);
        long productId = createProduct(staffToken, sku, "Nuoc Suoi Test " + suffix, "chai", new BigDecimal("3500.00"), new BigDecimal("5000.00"));

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.82"),
                new ExtractedInvoiceSchema.ExtractedSupplier(
                        "Ten hoa don khac " + suffix,
                        "0911111111",
                        taxCode,
                        "123 Nguyen Trai"
                ),
                "HD-AI-" + suffix,
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                new BigDecimal("999999.00"),
                List.of(
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                sku,
                                "Nuoc suoi test raw",
                                "chai",
                                10,
                                new BigDecimal("3500.00"),
                                new BigDecimal("35000.00"),
                                new BigDecimal("0.96"),
                                null
                        ),
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                null,
                                "ZZZZZ-Mat-Hang-Khong-Ton-Tai-99999",
                                "hop",
                                5,
                                new BigDecimal("10000.00"),
                                new BigDecimal("60000.00"),
                                new BigDecimal("0.68"),
                                "So luong in hoi mo"
                        )
                )
        );
        AiCallResult<ExtractedInvoiceSchema> aiResult = new AiCallResult<>(
                schema, "{\"isValidInvoice\":true}", "GEMINI", "gemini-2.5-flash", 120, 85, 1450
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), anyString()))
                .thenReturn(aiResult);

        MockMultipartFile file = new MockMultipartFile("file", "hoa-don.jpg", "image/jpeg", VALID_JPEG_BYTES);

        MvcResult mvcResult = mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .param("note", "Hoa don sang")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("EXTRACTED"))
                .andExpect(jsonPath("$.data.providerName").value("GEMINI"))
                .andExpect(jsonPath("$.data.modelName").value("gemini-2.5-flash"))
                .andExpect(jsonPath("$.data.latencyMs").value(1450))
                .andExpect(jsonPath("$.data.supplierMatch.matchStatus").value("EXACT_MATCH"))
                .andExpect(jsonPath("$.data.supplierMatch.matchedSupplier.id").value(supplierId))
                .andExpect(jsonPath("$.data.items[0].matchStatus").value("EXACT_MATCH"))
                .andExpect(jsonPath("$.data.items[0].matchedProduct.id").value(productId))
                .andExpect(jsonPath("$.data.items[0].computedLineTotal").value(35000.00))
                .andExpect(jsonPath("$.data.items[1].matchStatus").value("UNMATCHED"))
                .andExpect(jsonPath("$.data.items[1].computedLineTotal").value(50000.00))
                .andReturn();

        JsonNode root = objectMapper.readTree(mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        long scanLogId = root.path("data").path("scanLogId").asLong();
        createdScanLogIds.add(scanLogId);

        assertThat(root.path("data").path("imageUrl").asText())
                .isEqualTo("/api/v1/ai/receipts/" + scanLogId + "/image");

        List<String> grandWarnings = objectMapper.convertValue(
                root.path("data").path("extractedMeta").path("warnings"),
                new TypeReference<>() {}
        );
        assertThat(grandWarnings).contains("GRAND_TOTAL_MISMATCH");

        List<String> item1Warnings = objectMapper.convertValue(
                root.path("data").path("items").get(1).path("warnings"),
                new TypeReference<>() {}
        );
        assertThat(item1Warnings).contains("LOW_CONFIDENCE", "LINE_TOTAL_MISMATCH", "PRODUCT_UNMATCHED");

        // HITL invariant: /scan must NEVER alter inventory or create stock_receipts
        assertThat(getCurrentStock(productId)).isZero();
        assertThat(countMovementsForProduct(productId)).isZero();
        Integer linkedReceipts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_receipts WHERE ai_scan_log_id = ?",
                Integer.class,
                scanLogId
        );
        assertThat(linkedReceipts).isZero();
    }

    @Test
    void confirm_extractedScan_createsAiScanReceiptUpdatesStock_andBlocksDuplicateConfirm() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String sku = "AICFM-" + suffix;

        long supplierId = createSupplier(staffToken, "NCC-CFM-" + suffix, "NCC Confirm " + suffix, "098" + suffix.substring(0, 7), null);
        long productId = createProduct(staffToken, sku, "San Pham Confirm " + suffix, "chai", new BigDecimal("3000.00"), new BigDecimal("5000.00"));

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.95"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC Confirm " + suffix, "098" + suffix.substring(0, 7), null, null),
                "HD-CFM-" + suffix,
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                new BigDecimal("64000.00"),
                List.of(
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                sku, "San pham raw OCR", "chai", 20, new BigDecimal("3200.00"), new BigDecimal("64000.00"), new BigDecimal("0.95"), null
                        )
                )
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(schema, "{}", "GEMINI", "gemini-2.5-flash", 100, 60, 900));

        long scanLogId = scanValidJpegAndGetId(staffToken);

        Map<String, Object> staffForbiddenPayload = Map.of(
                "supplierId", supplierId,
                "invoiceNumber", "HD-CFM-" + suffix,
                "receiptDate", LocalDate.now(ZoneOffset.UTC).toString(),
                "saveAsDraft", false,
                "updateProductImportPrice", true,
                "note", "Staff thu cap nhat gia nhap",
                "items", List.of(
                        Map.of(
                                "productId", productId,
                                "quantity", 20,
                                "unitPrice", new BigDecimal("3200.00"),
                                "rawExtractedName", "San pham raw OCR",
                                "note", "OK"
                        )
                )
        );

        // STAFF cannot confirm AI scan with updateProductImportPrice=true -> 403 FORBIDDEN & log stays EXTRACTED
        mockMvc.perform(post("/api/v1/ai/receipts/" + scanLogId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(staffForbiddenPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(getCurrentStock(productId)).isZero();
        AiScanLog stillExtracted = aiScanLogRepository.findById(scanLogId).orElseThrow();
        assertThat(stillExtracted.getStatus().name()).isEqualTo("EXTRACTED");

        Map<String, Object> confirmPayload = Map.of(
                "supplierId", supplierId,
                "invoiceNumber", "HD-CFM-" + suffix,
                "receiptDate", LocalDate.now(ZoneOffset.UTC).toString(),
                "saveAsDraft", false,
                "updateProductImportPrice", false,
                "note", "Da kiem duyet hoa don",
                "items", List.of(
                        Map.of(
                                "productId", productId,
                                "quantity", 20,
                                "unitPrice", new BigDecimal("3200.00"),
                                "rawExtractedName", "San pham raw OCR",
                                "note", "OK"
                        )
                )
        );

        MvcResult confirmResult = mockMvc.perform(post("/api/v1/ai/receipts/" + scanLogId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.source").value("AI_SCAN"))
                .andExpect(jsonPath("$.data.aiScanLogId").value(scanLogId))
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.totalAmount").value(64000.00))
                .andReturn();

        JsonNode confirmRoot = objectMapper.readTree(confirmResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        long receiptId = confirmRoot.path("data").path("id").asLong();
        createdReceiptIds.add(receiptId);

        assertThat(getCurrentStock(productId)).isEqualTo(20);
        assertThat(countMovementsForProduct(productId)).isEqualTo(1);

        BigDecimal unchangedImportPrice = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                productId
        );
        assertThat(unchangedImportPrice).isEqualByComparingTo("3000.00");

        String rawExtractedName = jdbcTemplate.queryForObject(
                "SELECT raw_extracted_name FROM stock_receipt_items WHERE receipt_id = ? AND product_id = ?",
                String.class,
                receiptId,
                productId
        );
        assertThat(rawExtractedName).isEqualTo("San pham raw OCR");

        Map<String, Object> logRow = jdbcTemplate.queryForMap(
                "SELECT status, linked_receipt_id FROM ai_scan_logs WHERE id = ?",
                scanLogId
        );
        assertThat(logRow.get("status")).isEqualTo("CONFIRMED");
        assertThat(((Number) logRow.get("linked_receipt_id")).longValue()).isEqualTo(receiptId);

        // Duplicate confirm must fail with 409 and NOT modify stock again
        mockMvc.perform(post("/api/v1/ai/receipts/" + scanLogId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        assertThat(getCurrentStock(productId)).isEqualTo(20);
        assertThat(countMovementsForProduct(productId)).isEqualTo(1);
    }

    @Test
    void scan_invalidDocument_returns422AndLogsFailed() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String reason = "Ảnh tải lên không phải hóa đơn nhập hàng hoặc quá mờ không thể đọc chữ.";

        ExtractedInvoiceSchema invalidSchema = new ExtractedInvoiceSchema(
                false,
                reason,
                new BigDecimal("0.15"),
                new ExtractedInvoiceSchema.ExtractedSupplier(null, null, null, null),
                null,
                null,
                "VND",
                null,
                List.of()
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(invalidSchema, "{\"isValidInvoice\":false}", "GEMINI", "gemini-2.5-flash", 80, 30, 620));

        MockMultipartFile file = new MockMultipartFile("file", "selfie.jpg", "image/jpeg", VALID_JPEG_BYTES);

        MvcResult result = mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_INVALID_DOCUMENT"))
                .andExpect(jsonPath("$.message").value(reason))
                .andExpect(jsonPath("$.data.scanLogId").isNumber())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        long scanLogId = root.path("data").path("scanLogId").asLong();
        createdScanLogIds.add(scanLogId);

        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT status, error_message FROM ai_scan_logs WHERE id = ?",
                scanLogId
        );
        assertThat(dbRow.get("status")).isEqualTo("FAILED");
        assertThat(dbRow.get("error_message")).isEqualTo(reason);
    }

    @Test
    void scan_fakeJpgPlainText_returns400InvalidFileFormat() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        MockMultipartFile fakeJpg = new MockMultipartFile(
                "file",
                "fake-invoice.jpg",
                "image/jpeg",
                "this is plain text pretending to be a jpeg".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(fakeJpg)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_FILE_FORMAT"));

        verifyNoInteractions(aiProviderClient);
    }

    @Test
    void scanImageAndLogs_enforceJwtAndOwnershipRbac() throws Exception {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staff1Token = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String otherUsername = "staff_ai_" + suffix;
        createStaffUser(adminToken, otherUsername, "Nhan Vien AI " + suffix, "StaffAi@123");
        String staff2Token = loginAccessToken(otherUsername, "StaffAi@123");

        long supplierId = createSupplier(adminToken, "NCC-RBAC-" + suffix, "NCC RBAC " + suffix, null, null);
        long productId = createProduct(adminToken, "AIRBAC-" + suffix, "SP RBAC " + suffix, "chai", new BigDecimal("1000.00"), new BigDecimal("2000.00"));

        ExtractedInvoiceSchema sampleSchema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.90"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC RBAC " + suffix, null, null, null),
                "HD-RBAC-" + suffix,
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                new BigDecimal("5000.00"),
                List.of(
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                "AIRBAC-" + suffix, "SP RBAC " + suffix, "chai", 5, new BigDecimal("1000.00"), new BigDecimal("5000.00"), new BigDecimal("0.90"), null
                        )
                )
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(sampleSchema, "{}", "GEMINI", "gemini-2.5-flash", 90, 40, 700));

        long staff1ScanId = scanValidJpegAndGetId(staff1Token);
        long staff2ScanId = scanValidJpegAndGetId(staff2Token);

        // Unauthenticated requests -> 401
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId + "/image"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/ai/receipts/logs"))
                .andExpect(status().isUnauthorized());

        // Creator can download original image with exact bytes, nosniff, and private no-store cache header
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId + "/image")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff1Token)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, no-store"))
                .andExpect(content().bytes(VALID_JPEG_BYTES));

        // Another STAFF gets 403 on preview, image, confirm, reject
        Map<String, Object> confirmPayload = Map.of(
                "supplierId", supplierId,
                "items", List.of(Map.of("productId", productId, "quantity", 5, "unitPrice", new BigDecimal("1000.00")))
        );
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff2Token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId + "/image")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff2Token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/ai/receipts/" + staff1ScanId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff2Token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/ai/receipts/" + staff1ScanId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff2Token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // ADMIN can view preview and image for any user's scan
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/ai/receipts/" + staff1ScanId + "/image")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(VALID_JPEG_BYTES));

        // Logs RBAC: ADMIN sees all; STAFF sees only own logs
        List<Long> adminLogIds = extractLogIds(adminToken);
        List<Long> staff1LogIds = extractLogIds(staff1Token);
        List<Long> staff2LogIds = extractLogIds(staff2Token);
        assertThat(adminLogIds).contains(staff1ScanId, staff2ScanId);
        assertThat(staff1LogIds).contains(staff1ScanId).doesNotContain(staff2ScanId);
        assertThat(staff2LogIds).contains(staff2ScanId).doesNotContain(staff1ScanId);

        // Reject sets REJECTED and blocks subsequent confirm with 409
        mockMvc.perform(post("/api/v1/ai/receipts/" + staff1ScanId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        mockMvc.perform(post("/api/v1/ai/receipts/" + staff1ScanId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staff1Token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void scan_aiProviderThrows_marksLogFailedAndReturns502() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenThrow(new BusinessException(ErrorCode.AI_PROVIDER_ERROR, "Upstream AI timeout"));

        MockMultipartFile file = new MockMultipartFile("file", "timeout.jpg", "image/jpeg", VALID_JPEG_BYTES);

        mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_PROVIDER_ERROR"));

        Long latestLogId = jdbcTemplate.queryForObject(
                "SELECT id FROM ai_scan_logs ORDER BY id DESC LIMIT 1",
                Long.class
        );
        assertThat(latestLogId).isNotNull();
        createdScanLogIds.add(latestLogId);
        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT status, error_message FROM ai_scan_logs WHERE id = ?",
                latestLogId
        );
        assertThat(dbRow.get("status")).isEqualTo("FAILED");
        assertThat(String.valueOf(dbRow.get("error_message"))).contains("timeout");
    }

    @Test
    void scan_matchesSupplierByNormalizedPhoneAndProductByFuzzyName() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String phoneStored = "028-3821-" + suffix.substring(0, 4);
        String phoneRaw = "028 3821 " + suffix.substring(0, 4);
        String uniqueProductName = "Tra Sua Matcha Dac Biet " + suffix;
        String rawBarcode = "8939" + suffix;

        long supplierId = createSupplier(staffToken, "NCC-PHN-" + suffix, "Cong ty Phan Phoi Nuoc " + suffix, phoneStored, null);
        long productId = createProductWithBarcode(
                staffToken,
                "AIFZY-" + suffix,
                rawBarcode,
                uniqueProductName,
                "chai",
                new BigDecimal("8000.00"),
                new BigDecimal("12000.00")
        );

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.91"),
                new ExtractedInvoiceSchema.ExtractedSupplier("Khong trung ten", phoneRaw, null, null),
                "HD-FZY-" + suffix,
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                new BigDecimal("16000.00"),
                List.of(
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                null,
                                "Trà Sữa Matcha Đặc Biệt " + suffix,
                                "chai",
                                1,
                                new BigDecimal("8000.00"),
                                new BigDecimal("8000.00"),
                                new BigDecimal("0.88"),
                                null
                        ),
                        new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                                rawBarcode,
                                "Barcode match item",
                                "chai",
                                1,
                                new BigDecimal("8000.00"),
                                new BigDecimal("8000.00"),
                                new BigDecimal("0.95"),
                                null
                        )
                )
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(schema, "{}", "GEMINI", "gemini-2.5-flash", 100, 50, 800));

        MockMultipartFile file = new MockMultipartFile("file", "fuzzy.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MvcResult result = mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.supplierMatch.matchStatus").value("EXACT_MATCH"))
                .andExpect(jsonPath("$.data.supplierMatch.matchedSupplier.id").value(supplierId))
                .andExpect(jsonPath("$.data.items[0].matchStatus").value("SUGGESTED_MATCH"))
                .andExpect(jsonPath("$.data.items[0].matchedProduct.id").value(productId))
                .andExpect(jsonPath("$.data.items[1].matchStatus").value("EXACT_MATCH"))
                .andExpect(jsonPath("$.data.items[1].matchedProduct.id").value(productId))
                .andReturn();

        long scanLogId = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("scanLogId").asLong();
        createdScanLogIds.add(scanLogId);
    }

    @Test
    void confirm_saveAsDraftTrue_createsDraftReceiptWithoutUpdatingStock() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-DRF-" + suffix, "NCC Draft " + suffix, null, null);
        long productId = createProduct(staffToken, "AIDRF-" + suffix, "SP Draft " + suffix, "hop", new BigDecimal("5000.00"), new BigDecimal("7000.00"));

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true, null, new BigDecimal("0.92"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC Draft " + suffix, null, null, null),
                "HD-DRF-" + suffix, LocalDate.now(ZoneOffset.UTC).toString(), "VND", new BigDecimal("50000.00"),
                List.of(new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                        "AIDRF-" + suffix, "SP Draft " + suffix, "hop", 10, new BigDecimal("5000.00"), new BigDecimal("50000.00"), new BigDecimal("0.92"), null
                ))
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(schema, "{}", "GEMINI", "gemini-2.5-flash", 80, 40, 500));

        long scanLogId = scanValidJpegAndGetId(staffToken);

        Map<String, Object> confirmPayload = Map.of(
                "supplierId", supplierId,
                "saveAsDraft", true,
                "updateProductImportPrice", false,
                "items", List.of(Map.of("productId", productId, "quantity", 10, "unitPrice", new BigDecimal("5000.00")))
        );

        MvcResult result = mockMvc.perform(post("/api/v1/ai/receipts/" + scanLogId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.source").value("AI_SCAN"))
                .andReturn();

        long receiptId = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdReceiptIds.add(receiptId);

        assertThat(getCurrentStock(productId)).isZero();
        assertThat(countMovementsForProduct(productId)).isZero();
        AiScanLog log = aiScanLogRepository.findById(scanLogId).orElseThrow();
        assertThat(log.getStatus().name()).isEqualTo("CONFIRMED");
        assertThat(log.getLinkedReceiptId()).isEqualTo(receiptId);
    }

    @Test
    void confirm_concurrentDoubleConfirm_onlyOneSucceeds() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        User staffUser = userRepository.findByUsernameIgnoreCase("staff").orElseThrow();
        UserPrincipal staffPrincipal = UserPrincipal.from(staffUser);
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-CNC-" + suffix, "NCC Concurrent " + suffix, null, null);
        long productId = createProduct(staffToken, "AICNC-" + suffix, "SP Concurrent " + suffix, "chai", new BigDecimal("2000.00"), new BigDecimal("4000.00"));

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true, null, new BigDecimal("0.93"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC Concurrent " + suffix, null, null, null),
                "HD-CNC-" + suffix, LocalDate.now(ZoneOffset.UTC).toString(), "VND", new BigDecimal("10000.00"),
                List.of(new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                        "AICNC-" + suffix, "SP Concurrent " + suffix, "chai", 5, new BigDecimal("2000.00"), new BigDecimal("10000.00"), new BigDecimal("0.93"), null
                ))
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(schema, "{}", "GEMINI", "gemini-2.5-flash", 80, 40, 500));

        long scanLogId = scanValidJpegAndGetId(staffToken);

        AiReceiptConfirmRequest confirmReq = new AiReceiptConfirmRequest(
                supplierId,
                "HD-CNC-" + suffix,
                LocalDate.now(ZoneOffset.UTC),
                false,
                false,
                "Concurrent test",
                List.of(new AiReceiptConfirmRequest.AiReceiptConfirmItemRequest(
                        productId, 5, new BigDecimal("2000.00"), "SP Concurrent", null
                ))
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger conflictCount = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            futures.add(executor.submit(() -> {
                try {
                    startGate.await();
                    aiReceiptScanService.confirmScan(scanLogId, confirmReq, staffPrincipal);
                    successCount.incrementAndGet();
                } catch (BusinessException ex) {
                    if (ex.getErrorCode() == ErrorCode.INVALID_STATE_TRANSITION) {
                        conflictCount.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        startGate.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        executor.shutdown();

        Long linkedReceiptId = jdbcTemplate.queryForObject(
                "SELECT linked_receipt_id FROM ai_scan_logs WHERE id = ?",
                Long.class,
                scanLogId
        );
        if (linkedReceiptId != null) {
            createdReceiptIds.add(linkedReceiptId);
        }

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);
        assertThat(getCurrentStock(productId)).isEqualTo(5);
        assertThat(countMovementsForProduct(productId)).isEqualTo(1);
    }

    @Test
    void confirm_updateImportPriceTrue_allowedForAdmin() throws Exception {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String sku = "AIADM-" + suffix;

        long supplierId = createSupplier(adminToken, "NCC-ADM-" + suffix, "NCC Admin Price " + suffix, null, null);
        long productId = createProduct(adminToken, sku, "SP Admin Price " + suffix, "chai", new BigDecimal("3000.00"), new BigDecimal("5000.00"));

        ExtractedInvoiceSchema schema = new ExtractedInvoiceSchema(
                true, null, new BigDecimal("0.94"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC Admin Price " + suffix, null, null, null),
                "HD-ADM-" + suffix, LocalDate.now(ZoneOffset.UTC).toString(), "VND", new BigDecimal("32000.00"),
                List.of(new ExtractedInvoiceSchema.ExtractedInvoiceItem(
                        sku, "SP Admin Price " + suffix, "chai", 10, new BigDecimal("3200.00"), new BigDecimal("32000.00"), new BigDecimal("0.94"), null
                ))
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(schema, "{}", "GEMINI", "gemini-2.5-flash", 80, 40, 500));

        long scanLogId = scanValidJpegAndGetId(staffToken);

        Map<String, Object> confirmPayload = Map.of(
                "supplierId", supplierId,
                "saveAsDraft", false,
                "updateProductImportPrice", true,
                "items", List.of(Map.of("productId", productId, "quantity", 10, "unitPrice", new BigDecimal("3200.00")))
        );

        MvcResult result = mockMvc.perform(post("/api/v1/ai/receipts/" + scanLogId + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andReturn();

        long receiptId = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdReceiptIds.add(receiptId);

        BigDecimal updatedImportPrice = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                productId
        );
        assertThat(updatedImportPrice).isEqualByComparingTo("3200.00");
    }

    @Test
    void scan_noteExceeding500Chars_returns400ValidationError() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        MockMultipartFile file = new MockMultipartFile("file", "note.jpg", "image/jpeg", VALID_JPEG_BYTES);
        String longNote = "a".repeat(501);

        mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .param("note", longNote)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(aiProviderClient);
    }

    @Test
    void scan_validInvoiceWithEmptyItems_returns422AndLogsFailed() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        ExtractedInvoiceSchema emptyItemsSchema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.85"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC Empty", null, null, null),
                "HD-EMPTY",
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                BigDecimal.ZERO,
                List.of()
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(emptyItemsSchema, "{}", "GEMINI", "gemini-2.5-flash", 60, 20, 400));

        MockMultipartFile file = new MockMultipartFile("file", "empty-items.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MvcResult result = mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_INVALID_DOCUMENT"))
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andReturn();

        long scanLogId = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("scanLogId").asLong();
        createdScanLogIds.add(scanLogId);

        AiScanLog dbLog = aiScanLogRepository.findById(scanLogId).orElseThrow();
        assertThat(dbLog.getStatus().name()).isEqualTo("FAILED");
    }

    @Test
    void scan_unexpectedRuntimeException_sanitizesErrorMessageAndLogsFailed() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenThrow(new IllegalStateException("internal secret db password leak"));

        MockMultipartFile file = new MockMultipartFile("file", "crash.jpg", "image/jpeg", VALID_JPEG_BYTES);
        mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_PROVIDER_ERROR"));

        Long latestLogId = jdbcTemplate.queryForObject(
                "SELECT id FROM ai_scan_logs ORDER BY id DESC LIMIT 1",
                Long.class
        );
        assertThat(latestLogId).isNotNull();
        createdScanLogIds.add(latestLogId);
        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT status, error_message FROM ai_scan_logs WHERE id = ?",
                latestLogId
        );
        assertThat(dbRow.get("status")).isEqualTo("FAILED");
        assertThat(String.valueOf(dbRow.get("error_message")))
                .doesNotContain("secret")
                .doesNotContain("password")
                .contains("Không thể kết nối dịch vụ AI");
    }

    @Test
    void scan_postAiProcessingFailure_marksLogFailedInsteadOfStuckProcessing() throws Exception {
        String staffToken = loginAccessToken("staff", "Staff@123");
        List<ExtractedInvoiceSchema.ExtractedInvoiceItem> itemsWithNull = new ArrayList<>();
        itemsWithNull.add(null);
        ExtractedInvoiceSchema badSchema = new ExtractedInvoiceSchema(
                true,
                null,
                new BigDecimal("0.90"),
                new ExtractedInvoiceSchema.ExtractedSupplier("NCC PostAI", null, null, null),
                "HD-POSTAI",
                LocalDate.now(ZoneOffset.UTC).toString(),
                "VND",
                BigDecimal.ZERO,
                itemsWithNull
        );
        when(aiProviderClient.extractInvoiceFromImage(any(byte[].class), eq("image/jpeg"), any()))
                .thenReturn(new AiCallResult<>(badSchema, "{}", "GEMINI", "gemini-2.5-flash", 50, 15, 350));

        MockMultipartFile file = new MockMultipartFile("file", "post-ai-fail.jpg", "image/jpeg", VALID_JPEG_BYTES);
        mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(staffToken)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AI_PROVIDER_ERROR"));

        Long latestLogId = jdbcTemplate.queryForObject(
                "SELECT id FROM ai_scan_logs ORDER BY id DESC LIMIT 1",
                Long.class
        );
        assertThat(latestLogId).isNotNull();
        createdScanLogIds.add(latestLogId);
        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT status, error_message FROM ai_scan_logs WHERE id = ?",
                latestLogId
        );
        assertThat(dbRow.get("status")).isEqualTo("FAILED");
        assertThat(String.valueOf(dbRow.get("error_message")))
                .contains("Lỗi xử lý dữ liệu hóa đơn sau khi trích xuất từ AI");
    }

    private long createProductWithBarcode(
            String token,
            String sku,
            String barcode,
            String name,
            String unit,
            BigDecimal importPrice,
            BigDecimal sellPrice
    ) throws Exception {
        Map<String, Object> body = Map.of(
                "sku", sku,
                "barcode", barcode,
                "name", name,
                "category", "Do uong",
                "unit", unit,
                "importPrice", importPrice,
                "sellPrice", sellPrice,
                "minStockThreshold", 10
        );
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdProductIds.add(id);
        return id;
    }

    private long scanValidJpegAndGetId(String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "invoice.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MvcResult result = mockMvc.perform(multipart("/api/v1/ai/receipts/scan")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        long scanLogId = root.path("data").path("scanLogId").asLong();
        createdScanLogIds.add(scanLogId);
        return scanLogId;
    }

    private List<Long> extractLogIds(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/ai/receipts/logs")
                        .param("page", "0")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("items");
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : items) {
            ids.add(item.path("scanLogId").asLong());
        }
        return ids;
    }

    private String loginAccessToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("accessToken").asText();
    }

    private long createSupplier(String token, String code, String name, String phone, String taxCode) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("code", code);
        body.put("name", name);
        body.put("phone", phone);
        body.put("taxCode", taxCode);
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdSupplierIds.add(id);
        return id;
    }

    private long createProduct(
            String token,
            String sku,
            String name,
            String unit,
            BigDecimal importPrice,
            BigDecimal sellPrice
    ) throws Exception {
        Map<String, Object> body = Map.of(
                "sku", sku,
                "name", name,
                "category", "Do uong",
                "unit", unit,
                "importPrice", importPrice,
                "sellPrice", sellPrice,
                "minStockThreshold", 10
        );
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdProductIds.add(id);
        return id;
    }

    private long createStaffUser(String adminToken, String username, String fullName, String password) throws Exception {
        Map<String, Object> body = Map.of(
                "username", username,
                "password", password,
                "fullName", fullName,
                "email", username + "@smartstock.local",
                "role", "STAFF"
        );
        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("id").asLong();
        createdUserIds.add(id);
        return id;
    }

    private int getCurrentStock(long productId) {
        Integer stock = jdbcTemplate.queryForObject("SELECT current_stock FROM products WHERE id = ?", Integer.class, productId);
        return stock != null ? stock : -1;
    }

    private int countMovementsForProduct(long productId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_movements WHERE product_id = ?", Integer.class, productId);
        return count != null ? count : -1;
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String shortId() {
        return String.valueOf(Math.abs(UUID.randomUUID().getMostSignificantBits())).substring(0, 8);
    }

    private static Path createTempStorageDir() {
        try {
            return Files.createTempDirectory("smartstock-ai-scan-test-");
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot create temp storage dir for tests", ex);
        }
    }
}
