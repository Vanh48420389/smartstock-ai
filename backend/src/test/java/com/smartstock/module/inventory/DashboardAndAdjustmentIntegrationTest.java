package com.smartstock.module.inventory;

import com.smartstock.common.config.DemoDataSeeder;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.catalog.repository.SupplierRepository;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.repository.StockIssueRepository;
import com.smartstock.module.inventory.repository.StockReceiptRepository;
import com.smartstock.module.inventory.service.DocumentCodeGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DashboardAndAdjustmentIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final TestRestTemplate restTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockReceiptRepository stockReceiptRepository;
    private final StockIssueRepository stockIssueRepository;
    private final UserRepository userRepository;
    private final DocumentCodeGenerator documentCodeGenerator;
    private final PlatformTransactionManager transactionManager;

    private final List<Long> createdReceiptIds = new ArrayList<>();
    private final List<Long> createdIssueIds = new ArrayList<>();
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();
    private boolean cleanupDemoSeedData;

    @Autowired
    DashboardAndAdjustmentIntegrationTest(
            TestRestTemplate restTemplate,
            JdbcTemplate jdbcTemplate,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockReceiptRepository stockReceiptRepository,
            StockIssueRepository stockIssueRepository,
            UserRepository userRepository,
            DocumentCodeGenerator documentCodeGenerator,
            PlatformTransactionManager transactionManager
    ) {
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.stockReceiptRepository = stockReceiptRepository;
        this.stockIssueRepository = stockIssueRepository;
        this.userRepository = userRepository;
        this.documentCodeGenerator = documentCodeGenerator;
        this.transactionManager = transactionManager;
    }

    @BeforeEach
    void resetTracking() {
        createdReceiptIds.clear();
        createdIssueIds.clear();
        createdProductIds.clear();
        createdSupplierIds.clear();
        cleanupDemoSeedData = false;
    }

    @AfterEach
    void cleanupTestRows() {
        if (cleanupDemoSeedData) {
            jdbcTemplate.update("DELETE FROM stock_movements");
            jdbcTemplate.update("DELETE FROM stock_receipt_items");
            jdbcTemplate.update("DELETE FROM stock_issue_items");
            jdbcTemplate.update("DELETE FROM stock_receipts");
            jdbcTemplate.update("DELETE FROM stock_issues");
            jdbcTemplate.update("DELETE FROM products");
            jdbcTemplate.update("DELETE FROM suppliers");
            return;
        }
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM stock_receipt_items WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM stock_issue_items WHERE product_id = ?", productId);
        }
        for (Long receiptId : createdReceiptIds) {
            jdbcTemplate.update(
                    "DELETE FROM stock_movements WHERE reference_type = 'STOCK_RECEIPT' AND reference_id = ?",
                    receiptId
            );
            jdbcTemplate.update("DELETE FROM stock_receipts WHERE id = ?", receiptId);
        }
        for (Long issueId : createdIssueIds) {
            jdbcTemplate.update(
                    "DELETE FROM stock_movements WHERE reference_type = 'STOCK_ISSUE' AND reference_id = ?",
                    issueId
            );
            jdbcTemplate.update("DELETE FROM stock_issues WHERE id = ?", issueId);
        }
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
        }
        for (Long supplierId : createdSupplierIds) {
            jdbcTemplate.update("DELETE FROM suppliers WHERE id = ?", supplierId);
        }
    }

    @Test
    void dashboardSummary_adminSeesTotalCostValueAndDailyChart_staffGetsNullCostValues() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long supplierId = createSupplier(adminToken, "NCC-DASH-" + suffix, "NCC Dashboard " + suffix);
        long p1 = createProduct(adminToken, "DSH-A-" + suffix, "Sữa Dashboard A " + suffix, "10000.00", "15000.00", 10);
        long p2 = createProduct(adminToken, "DSH-B-" + suffix, "Bánh Dashboard B " + suffix, "5000.00", "8000.00", 12);
        long p3 = createProduct(adminToken, "DSH-C-" + suffix, "Nước Dashboard C " + suffix, "3000.00", "5000.00", 5);

        // Receipt today: p1 +20 @ 10000 (200000), p2 +8 @ 5000 (40000) -> totalInValue = 240000.00
        createReceipt(adminToken, supplierId, today, true, List.of(
                Map.of("productId", p1, "quantity", 20, "unitPrice", new BigDecimal("10000.00")),
                Map.of("productId", p2, "quantity", 8, "unitPrice", new BigDecimal("5000.00"))
        ));

        // Issue today: p1 -5 @ 15000 (75000) -> p1 stock = 15 (healthy), p2 stock = 8 (low <= 12), p3 stock = 0 (out of stock)
        createIssue(staffToken, today, List.of(
                Map.of("productId", p1, "quantity", 5, "unitPrice", new BigDecimal("15000.00"))
        ));

        // ADMIN gets full cost valuation
        ResponseEntity<Map<String, Object>> adminResp = exchangeJson(
                "/api/v1/dashboard/summary?days=14",
                HttpMethod.GET,
                null,
                adminToken
        );
        assertThat(adminResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> adminData = asMap(adminResp.getBody().get("data"));

        assertThat(((Number) adminData.get("totalActiveProducts")).longValue()).isEqualTo(3L);
        assertThat(((Number) adminData.get("lowStockCount")).longValue()).isEqualTo(2L);
        assertThat(((Number) adminData.get("outOfStockCount")).longValue()).isEqualTo(1L);
        assertThat(((Number) adminData.get("totalInventoryUnits")).longValue()).isEqualTo(23L);
        // 15 * 10000 + 8 * 5000 + 0 * 3000 = 190000.00
        assertThat(new BigDecimal(String.valueOf(adminData.get("totalInventoryCostValue"))))
                .isEqualByComparingTo("190000.00");
        assertThat(((Number) adminData.get("todayReceiptsCount")).longValue()).isEqualTo(1L);
        assertThat(((Number) adminData.get("todayIssuesCount")).longValue()).isEqualTo(1L);
        assertThat(((Number) adminData.get("last7dReceiptsCount")).longValue()).isEqualTo(1L);
        assertThat(((Number) adminData.get("last7dIssuesCount")).longValue()).isEqualTo(1L);
        assertThat(((Number) adminData.get("chartDays")).intValue()).isEqualTo(14);

        List<Map<String, Object>> adminDaily = asListOfMaps(adminData.get("dailyMovements"));
        assertThat(adminDaily).hasSize(14);
        assertThat(adminDaily.get(0).get("date")).isEqualTo(today.minusDays(13).toString());
        Map<String, Object> todayPoint = adminDaily.get(13);
        assertThat(todayPoint.get("date")).isEqualTo(today.toString());
        assertThat(((Number) todayPoint.get("totalInQty")).intValue()).isEqualTo(28);
        assertThat(((Number) todayPoint.get("totalOutQty")).intValue()).isEqualTo(5);
        assertThat(new BigDecimal(String.valueOf(todayPoint.get("totalInValue"))))
                .isEqualByComparingTo("240000.00");
        assertThat(new BigDecimal(String.valueOf(todayPoint.get("totalOutValue"))))
                .isEqualByComparingTo("75000.00");

        // Top urgent products exclude healthy p1 (stock 15, min 10, sold_7d 5 => 21 days left);
        // only out-of-stock (p3) first, then low-stock (p2) remain.
        List<Map<String, Object>> urgent = asListOfMaps(adminData.get("topUrgentProducts"));
        assertThat(urgent).hasSize(2);
        assertThat(((Number) urgent.get(0).get("productId")).longValue()).isEqualTo(p3);
        assertThat(((Number) urgent.get(1).get("productId")).longValue()).isEqualTo(p2);
        assertThat(((Number) urgent.get(1).get("soldLast7d")).intValue()).isZero();
        assertThat(((Number) urgent.get(1).get("soldLast30d")).intValue()).isZero();

        // STAFF gets 200 with null cost values everywhere
        ResponseEntity<Map<String, Object>> staffResp = exchangeJson(
                "/api/v1/dashboard/summary?days=14",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(staffResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> staffData = asMap(staffResp.getBody().get("data"));
        assertThat(staffData.get("totalInventoryCostValue")).isNull();
        assertThat(((Number) staffData.get("totalActiveProducts")).longValue()).isEqualTo(3L);
        assertThat(((Number) staffData.get("totalInventoryUnits")).longValue()).isEqualTo(23L);

        List<Map<String, Object>> staffDaily = asListOfMaps(staffData.get("dailyMovements"));
        assertThat(staffDaily).hasSize(14);
        for (Map<String, Object> point : staffDaily) {
            assertThat(point.get("totalInValue")).isNull();
        }
        assertThat(new BigDecimal(String.valueOf(staffDaily.get(13).get("totalOutValue"))))
                .isEqualByComparingTo("75000.00");
    }

    @Test
    void dashboardSummary_topUrgentProductsFiltersHealthyAndOrdersOutOfStockLowStockAndEarlyWarning() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long supplierId = createSupplier(adminToken, "NCC-URG-" + suffix, "NCC Urgent " + suffix);
        long outOfStock = createProduct(adminToken, "URG-OUT-" + suffix, "Hết hàng " + suffix, "5000.00", "8000.00", 5);
        long lowStock = createProduct(adminToken, "URG-LOW-" + suffix, "Sắp hết " + suffix, "5000.00", "8000.00", 10);
        long earlyWarningFast = createProduct(adminToken, "URG-EW1-" + suffix, "Cảnh báo nhanh " + suffix, "5000.00", "8000.00", 10);
        long earlyWarningSlow = createProduct(adminToken, "URG-EW2-" + suffix, "Cảnh báo chậm " + suffix, "5000.00", "8000.00", 10);
        long healthyNoSales = createProduct(adminToken, "URG-OK1-" + suffix, "An toàn 0 bán " + suffix, "5000.00", "8000.00", 10);
        long healthyLowSales = createProduct(adminToken, "URG-OK2-" + suffix, "An toàn bán ít " + suffix, "5000.00", "8000.00", 10);

        createReceipt(adminToken, supplierId, today, true, List.of(
                Map.of("productId", lowStock, "quantity", 4, "unitPrice", new BigDecimal("5000.00")),
                Map.of("productId", earlyWarningFast, "quantity", 60, "unitPrice", new BigDecimal("5000.00")),
                Map.of("productId", earlyWarningSlow, "quantity", 31, "unitPrice", new BigDecimal("5000.00")),
                Map.of("productId", healthyNoSales, "quantity", 50, "unitPrice", new BigDecimal("5000.00")),
                Map.of("productId", healthyLowSales, "quantity", 20, "unitPrice", new BigDecimal("5000.00"))
        ));

        // earlyWarningFast: stock 20 > min 10, sold_7d 40 => 3.5 days remaining (<= 7.0)
        // earlyWarningSlow: stock 15 > min 10, sold_7d 16 => 6.56 days remaining (<= 7.0)
        // healthyLowSales:  stock 15 > min 10, sold_7d 5  => 21.0 days remaining (> 7.0)
        createIssue(staffToken, today, List.of(
                Map.of("productId", earlyWarningFast, "quantity", 40, "unitPrice", new BigDecimal("8000.00")),
                Map.of("productId", earlyWarningSlow, "quantity", 16, "unitPrice", new BigDecimal("8000.00")),
                Map.of("productId", healthyLowSales, "quantity", 5, "unitPrice", new BigDecimal("8000.00"))
        ));

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/dashboard/summary?days=7",
                HttpMethod.GET,
                null,
                adminToken
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> urgent = asListOfMaps(asMap(resp.getBody().get("data")).get("topUrgentProducts"));

        assertThat(urgent).hasSize(4);
        assertThat(((Number) urgent.get(0).get("productId")).longValue()).isEqualTo(outOfStock);
        assertThat(((Number) urgent.get(1).get("productId")).longValue()).isEqualTo(lowStock);
        assertThat(((Number) urgent.get(2).get("productId")).longValue()).isEqualTo(earlyWarningFast);
        assertThat(((Number) urgent.get(2).get("soldLast7d")).intValue()).isEqualTo(40);
        assertThat(((Number) urgent.get(2).get("soldLast30d")).intValue()).isEqualTo(40);
        assertThat(((Number) urgent.get(3).get("productId")).longValue()).isEqualTo(earlyWarningSlow);
        assertThat(((Number) urgent.get(3).get("soldLast7d")).intValue()).isEqualTo(16);
    }

    @Test
    void dashboardSummary_returnsEmptyTopUrgentProductsWhenAllActiveProductsAreHealthy() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long supplierId = createSupplier(adminToken, "NCC-SAFE-" + suffix, "NCC Safe " + suffix);
        long healthyProduct = createProduct(adminToken, "SAFE-" + suffix, "SP An Toàn " + suffix, "5000.00", "8000.00", 5);
        createReceipt(adminToken, supplierId, today, true, List.of(
                Map.of("productId", healthyProduct, "quantity", 30, "unitPrice", new BigDecimal("5000.00"))
        ));

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/dashboard/summary?days=7",
                HttpMethod.GET,
                null,
                adminToken
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> urgent = asListOfMaps(asMap(resp.getBody().get("data")).get("topUrgentProducts"));
        assertThat(urgent).isEmpty();
    }

    @Test
    void dashboardSummary_clampsDaysParameter() {
        String staffToken = loginAccessToken("staff", "Staff@123");

        ResponseEntity<Map<String, Object>> lowResp = exchangeJson(
                "/api/v1/dashboard/summary?days=1",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(lowResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> lowData = asMap(lowResp.getBody().get("data"));
        assertThat(((Number) lowData.get("chartDays")).intValue()).isEqualTo(7);
        assertThat(asListOfMaps(lowData.get("dailyMovements"))).hasSize(7);

        ResponseEntity<Map<String, Object>> highResp = exchangeJson(
                "/api/v1/dashboard/summary?days=999",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(highResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> highData = asMap(highResp.getBody().get("data"));
        assertThat(((Number) highData.get("chartDays")).intValue()).isEqualTo(30);
        assertThat(asListOfMaps(highData.get("dailyMovements"))).hasSize(30);
    }

    @Test
    void adjustStock_adminCanIncreaseAndDecreaseStock_andWritesLedger() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();
        long productId = createProduct(adminToken, "ADJ-" + suffix, "Sản phẩm kiểm kê " + suffix, "12000.00", "18000.00", 5);

        // Increase 0 -> 5 (+5)
        ResponseEntity<Map<String, Object>> inResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", productId,
                        "actualStock", 5,
                        "note", "Kiểm kê đầu kỳ phát hiện thừa 5 sản phẩm"
                ),
                adminToken
        );
        assertThat(inResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> inData = asMap(inResp.getBody().get("data"));
        assertThat(inData.get("movementType")).isEqualTo(MovementType.ADJUSTMENT_IN.name());
        assertThat(((Number) inData.get("quantityChange")).intValue()).isEqualTo(5);
        assertThat(((Number) inData.get("stockBefore")).intValue()).isZero();
        assertThat(((Number) inData.get("stockAfter")).intValue()).isEqualTo(5);
        assertThat(inData.get("referenceType")).isEqualTo(ReferenceType.MANUAL_ADJUSTMENT.name());
        assertThat(inData.get("referenceId")).isNull();
        assertThat(String.valueOf(inData.get("referenceCode"))).startsWith("ADJ-");
        assertThat(new BigDecimal(String.valueOf(inData.get("unitPrice")))).isEqualByComparingTo("12000.00");
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(5);

        // Decrease 5 -> 2 (-3)
        ResponseEntity<Map<String, Object>> outResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", productId,
                        "actualStock", 2,
                        "note", "Hỏng bao bì khi vận chuyển nội bộ"
                ),
                adminToken
        );
        assertThat(outResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> outData = asMap(outResp.getBody().get("data"));
        assertThat(outData.get("movementType")).isEqualTo(MovementType.ADJUSTMENT_OUT.name());
        assertThat(((Number) outData.get("quantityChange")).intValue()).isEqualTo(-3);
        assertThat(((Number) outData.get("stockBefore")).intValue()).isEqualTo(5);
        assertThat(((Number) outData.get("stockAfter")).intValue()).isEqualTo(2);
        assertThat(outData.get("referenceType")).isEqualTo(ReferenceType.MANUAL_ADJUSTMENT.name());
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(2);
    }

    @Test
    void adjustStock_zeroDiffReturns400_negativeReturns400_inactiveReturns409_staffReturns403() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long activeProductId = createProduct(adminToken, "ADJ-VAL-" + suffix, "SP Validate " + suffix, "5000.00", "7000.00", 5);
        long inactiveProductId = createProduct(adminToken, "ADJ-OFF-" + suffix, "SP Ngừng " + suffix, "5000.00", "7000.00", 5);

        // Soft-delete inactive product
        ResponseEntity<Map<String, Object>> deleteResp = exchangeJson(
                "/api/v1/products/" + inactiveProductId,
                HttpMethod.DELETE,
                null,
                adminToken
        );
        assertThat(deleteResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 0 diff -> 400 VALIDATION_ERROR
        ResponseEntity<Map<String, Object>> zeroDiffResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", activeProductId,
                        "actualStock", 0,
                        "note", "Kiểm kê khớp tồn"
                ),
                adminToken
        );
        assertThat(zeroDiffResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(zeroDiffResp.getBody().get("code")).isEqualTo("VALIDATION_ERROR");

        // Negative stock -> 400 VALIDATION_ERROR
        ResponseEntity<Map<String, Object>> negativeResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", activeProductId,
                        "actualStock", -1,
                        "note", "Số âm không hợp lệ"
                ),
                adminToken
        );
        assertThat(negativeResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(negativeResp.getBody().get("code")).isEqualTo("VALIDATION_ERROR");

        // Inactive product -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> inactiveResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", inactiveProductId,
                        "actualStock", 10,
                        "note", "Điều chỉnh hàng đã ngừng bán"
                ),
                adminToken
        );
        assertThat(inactiveResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(inactiveResp.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        // STAFF -> 403 FORBIDDEN
        ResponseEntity<Map<String, Object>> staffResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", activeProductId,
                        "actualStock", 4,
                        "note", "Nhân viên thử điều chỉnh"
                ),
                staffToken
        );
        assertThat(staffResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffResp.getBody().get("code")).isEqualTo("FORBIDDEN");
    }

    @Test
    void demoDataSeeder_seeds30ProductsWithConsistentLedgerAndIsIdempotent() {
        cleanupDemoSeedData = true;
        DemoDataSeeder seeder = new DemoDataSeeder(
                supplierRepository,
                productRepository,
                stockReceiptRepository,
                stockIssueRepository,
                userRepository,
                documentCodeGenerator,
                jdbcTemplate,
                transactionManager
        );

        seeder.seedDemoDataIfEmpty();

        Long supplierCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM suppliers", Long.class);
        Long productCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM products", Long.class);
        Long receiptCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts", Long.class);
        Long issueCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_issues", Long.class);
        Long movementCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_movements", Long.class);

        assertThat(supplierCount).isEqualTo(5L);
        assertThat(productCount).isEqualTo(30L);
        assertThat(receiptCount).isPositive();
        assertThat(issueCount).isPositive();
        assertThat(movementCount).isPositive();

        // 100% ledger balance parity and zero negative stock
        List<Map<String, Object>> mismatches = jdbcTemplate.queryForList("""
                SELECT p.id, p.sku, p.current_stock, COALESCE(SUM(sm.quantity_change), 0) AS ledger_sum
                FROM products p
                LEFT JOIN stock_movements sm ON sm.product_id = p.id
                GROUP BY p.id, p.sku, p.current_stock
                HAVING p.current_stock <> COALESCE(SUM(sm.quantity_change), 0)
                   OR p.current_stock < 0
                """);
        assertThat(mismatches).isEmpty();

        // Check out-of-stock >= 2 and sales-spike candidates >= 3 in v_product_sales_velocity_30d
        Long outOfStockCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_product_sales_velocity_30d WHERE current_stock = 0",
                Long.class
        );
        Long salesSpikeCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM v_product_sales_velocity_30d
                WHERE current_stock > 0
                  AND avg_daily_prev_23d > 0
                  AND ((avg_daily_7d - avg_daily_prev_23d) * 100.0 / avg_daily_prev_23d) >= 70.0
                  AND (current_stock / ((0.7 * avg_daily_7d) + (0.3 * avg_daily_30d))) <= 2.0
                """,
                Long.class
        );
        assertThat(outOfStockCount).isGreaterThanOrEqualTo(2L);
        assertThat(salesSpikeCount).isGreaterThanOrEqualTo(3L);

        // Idempotency: second run inserts 0 duplicates
        seeder.seedDemoDataIfEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM suppliers", Long.class)).isEqualTo(5L);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM products", Long.class)).isEqualTo(30L);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts", Long.class)).isEqualTo(receiptCount);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_issues", Long.class)).isEqualTo(issueCount);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_movements", Long.class)).isEqualTo(movementCount);
    }

    @Test
    void dashboardSummary_dailyValuesFilterByMovementType_noImportCostLeakInStaffTotalOutValue() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long supplierId = createSupplier(adminToken, "NCC-VAL-" + suffix, "NCC Movement Filter " + suffix);
        long productId = createProduct(adminToken, "MVF-" + suffix, "SP Lọc Giá Trị " + suffix, "12345.00", "25000.00", 5);

        // Inbound receipt at importPrice 12345.00 (+10 => totalInValue = 123450.00)
        createReceipt(adminToken, supplierId, today, true, List.of(
                Map.of("productId", productId, "quantity", 10, "unitPrice", new BigDecimal("12345.00"))
        ));

        // ADMIN manual ADJUSTMENT_OUT (-3 stored at importPrice 12345.00 = 37035.00)
        ResponseEntity<Map<String, Object>> adjustResp = exchangeJson(
                "/api/v1/stock-movements/adjust",
                HttpMethod.POST,
                Map.of(
                        "productId", productId,
                        "actualStock", 7,
                        "note", "Điều chỉnh giảm kiểm kê"
                ),
                adminToken
        );
        assertThat(adjustResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Before any OUT_ISSUE: STAFF sees totalOutQty=3, totalOutValue=0.00 (no importPrice leak), totalInValue=null
        ResponseEntity<Map<String, Object>> staffBeforeIssueResp = exchangeJson(
                "/api/v1/dashboard/summary?days=7",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(staffBeforeIssueResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> staffBeforePoint = asListOfMaps(
                asMap(staffBeforeIssueResp.getBody().get("data")).get("dailyMovements")
        ).get(6);
        assertThat(staffBeforePoint.get("date")).isEqualTo(today.toString());
        assertThat(((Number) staffBeforePoint.get("totalInQty")).intValue()).isEqualTo(10);
        assertThat(((Number) staffBeforePoint.get("totalOutQty")).intValue()).isEqualTo(3);
        assertThat(staffBeforePoint.get("totalInValue")).isNull();
        assertThat(new BigDecimal(String.valueOf(staffBeforePoint.get("totalOutValue"))))
                .isEqualByComparingTo("0.00");

        // Create OUT_ISSUE (2 @ sellPrice 25000.00 = 50000.00) then ADMIN cancels it (CANCEL_ISSUE +2 @ 25000.00)
        long issueId = createIssue(staffToken, today, List.of(
                Map.of("productId", productId, "quantity", 2, "unitPrice", new BigDecimal("25000.00"))
        ));
        ResponseEntity<Map<String, Object>> cancelResp = exchangeJson(
                "/api/v1/stock-issues/" + issueId + "/cancel",
                HttpMethod.POST,
                Map.of("reason", "Khách đổi ý"),
                adminToken
        );
        assertThat(cancelResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // ADMIN: totalInValue excludes CANCEL_ISSUE (sellPrice); totalOutValue excludes ADJUSTMENT_OUT (importPrice)
        ResponseEntity<Map<String, Object>> adminResp = exchangeJson(
                "/api/v1/dashboard/summary?days=7",
                HttpMethod.GET,
                null,
                adminToken
        );
        assertThat(adminResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> adminPoint = asListOfMaps(
                asMap(adminResp.getBody().get("data")).get("dailyMovements")
        ).get(6);
        assertThat(((Number) adminPoint.get("totalInQty")).intValue()).isEqualTo(12);
        assertThat(((Number) adminPoint.get("totalOutQty")).intValue()).isEqualTo(5);
        assertThat(new BigDecimal(String.valueOf(adminPoint.get("totalInValue"))))
                .isEqualByComparingTo("123450.00");
        assertThat(new BigDecimal(String.valueOf(adminPoint.get("totalOutValue"))))
                .isEqualByComparingTo("50000.00");

        // STAFF: totalInValue is null; totalOutValue is strictly OUT_ISSUE (50000.00), never ADJUSTMENT_OUT cost
        ResponseEntity<Map<String, Object>> staffAfterResp = exchangeJson(
                "/api/v1/dashboard/summary?days=7",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(staffAfterResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> staffAfterPoint = asListOfMaps(
                asMap(staffAfterResp.getBody().get("data")).get("dailyMovements")
        ).get(6);
        assertThat(staffAfterPoint.get("totalInValue")).isNull();
        assertThat(new BigDecimal(String.valueOf(staffAfterPoint.get("totalOutValue"))))
                .isEqualByComparingTo("50000.00");
    }

    @Test
    void warehouseReplay_returnsExactDailyDeltasAndClampsDays() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate receiptDate = today.minusDays(5);
        LocalDate issueDate = today.minusDays(2);

        long supplierId = createSupplier(adminToken, "NCC-RPL-" + suffix, "NCC Replay " + suffix);
        long productId = createProduct(adminToken, "RPL-" + suffix, "Sản phẩm Replay " + suffix, "10000.00", "15000.00", 10);

        long receiptId = createReceipt(adminToken, supplierId, receiptDate, true, List.of(
                Map.of("productId", productId, "quantity", 50, "unitPrice", new BigDecimal("10000.00"))
        ));
        jdbcTemplate.update(
                "UPDATE stock_movements SET created_at = ? WHERE reference_type = 'STOCK_RECEIPT' AND reference_id = ?",
                java.sql.Timestamp.from(receiptDate.atTime(9, 0).toInstant(ZoneOffset.UTC)),
                receiptId
        );

        long issueId = createIssue(staffToken, issueDate, List.of(
                Map.of("productId", productId, "quantity", 20, "unitPrice", new BigDecimal("15000.00"))
        ));
        jdbcTemplate.update(
                "UPDATE stock_movements SET created_at = ? WHERE reference_type = 'STOCK_ISSUE' AND reference_id = ?",
                java.sql.Timestamp.from(issueDate.atTime(15, 0).toInstant(ZoneOffset.UTC)),
                issueId
        );

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/dashboard/warehouse-replay?days=99",
                HttpMethod.GET,
                null,
                adminToken
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = asMap(resp.getBody().get("data"));
        assertThat(((Number) data.get("days")).intValue()).isEqualTo(30);
        assertThat((List<?>) data.get("timelineDates")).hasSize(30);

        List<Map<String, Object>> products = asListOfMaps(data.get("products"));
        Map<String, Object> foundProduct = products.stream()
                .filter(p -> ((Number) p.get("id")).longValue() == productId)
                .findFirst()
                .orElseThrow();
        assertThat(((Number) foundProduct.get("currentStock")).intValue()).isEqualTo(30);

        List<Map<String, Object>> deltas = asListOfMaps(data.get("dailyDeltas"));
        Map<String, Object> receiptDelta = deltas.stream()
                .filter(d -> ((Number) d.get("productId")).longValue() == productId
                        && receiptDate.toString().equals(d.get("date")))
                .findFirst()
                .orElseThrow();
        assertThat(((Number) receiptDelta.get("netChange")).intValue()).isEqualTo(50);
        assertThat(((Number) receiptDelta.get("inQty")).intValue()).isEqualTo(50);
        assertThat(((Number) receiptDelta.get("outQty")).intValue()).isZero();

        Map<String, Object> issueDelta = deltas.stream()
                .filter(d -> ((Number) d.get("productId")).longValue() == productId
                        && issueDate.toString().equals(d.get("date")))
                .findFirst()
                .orElseThrow();
        assertThat(((Number) issueDelta.get("netChange")).intValue()).isEqualTo(-20);
        assertThat(((Number) issueDelta.get("inQty")).intValue()).isZero();
        assertThat(((Number) issueDelta.get("outQty")).intValue()).isEqualTo(20);
    }

    @Test
    void warehouseReplay_accessibleToStaffAndExposesZeroCostFields() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();

        createProduct(adminToken, "RPL-STF-" + suffix, "SP Staff Replay " + suffix, "99000.00", "149000.00", 5);

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/dashboard/warehouse-replay?days=3",
                HttpMethod.GET,
                null,
                staffToken
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = asMap(resp.getBody().get("data"));
        assertThat(((Number) data.get("days")).intValue()).isEqualTo(7);
        assertThat((List<?>) data.get("timelineDates")).hasSize(7);

        List<Map<String, Object>> products = asListOfMaps(data.get("products"));
        assertThat(products).isNotEmpty();
        for (Map<String, Object> product : products) {
            assertThat(product).containsKeys("id", "sku", "name", "currentStock", "minStockThreshold");
            assertThat(product).doesNotContainKeys("importPrice", "sellPrice");
        }
    }

    private String loginAccessToken(String username, String password) {
        ResponseEntity<Map<String, Object>> loginResp = exchangeJson(
                "/api/v1/auth/login",
                HttpMethod.POST,
                Map.of("username", username, "password", password),
                null
        );
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> data = asMap(loginResp.getBody().get("data"));
        return String.valueOf(data.get("accessToken"));
    }

    private long createSupplier(String token, String code, String name) {
        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/suppliers",
                HttpMethod.POST,
                Map.of("code", code, "name", name, "phone", "0901234567"),
                token
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = ((Number) asMap(resp.getBody().get("data")).get("id")).longValue();
        createdSupplierIds.add(id);
        return id;
    }

    private long createProduct(
            String token,
            String sku,
            String name,
            String importPrice,
            String sellPrice,
            int minStockThreshold
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("sku", sku);
        payload.put("name", name);
        payload.put("category", "Đồ uống");
        payload.put("unit", "chai");
        payload.put("importPrice", new BigDecimal(importPrice));
        payload.put("sellPrice", new BigDecimal(sellPrice));
        payload.put("minStockThreshold", minStockThreshold);

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/products",
                HttpMethod.POST,
                payload,
                token
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = ((Number) asMap(resp.getBody().get("data")).get("id")).longValue();
        createdProductIds.add(id);
        return id;
    }

    private long createReceipt(
            String token,
            long supplierId,
            LocalDate receiptDate,
            boolean confirmImmediately,
            List<Map<String, Object>> items
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("supplierId", supplierId);
        payload.put("receiptDate", receiptDate.toString());
        payload.put("confirmImmediately", confirmImmediately);
        payload.put("items", items);

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                payload,
                token
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = ((Number) asMap(resp.getBody().get("data")).get("id")).longValue();
        createdReceiptIds.add(id);
        return id;
    }

    private long createIssue(String token, LocalDate issueDate, List<Map<String, Object>> items) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("issueType", "SALE");
        payload.put("customerName", "Khách lẻ");
        payload.put("issueDate", issueDate.toString());
        payload.put("items", items);

        ResponseEntity<Map<String, Object>> resp = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                payload,
                token
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = ((Number) asMap(resp.getBody().get("data")).get("id")).longValue();
        createdIssueIds.add(id);
        return id;
    }

    private int getCurrentStockFromDb(long productId) {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT current_stock FROM products WHERE id = ?",
                Integer.class,
                productId
        );
        return stock != null ? stock : -1;
    }

    private ResponseEntity<Map<String, Object>> exchangeJson(
            String path,
            HttpMethod method,
            Object body,
            String accessToken
    ) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), MAP_RESPONSE_TYPE);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asListOfMaps(Object value) {
        assertThat(value).isInstanceOf(List.class);
        return (List<Map<String, Object>>) value;
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
    }
}
