package com.smartstock.module.inventory;

import com.smartstock.module.inventory.entity.IssueType;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InventoryConcurrencyIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final TestRestTemplate restTemplate;
    private final JdbcTemplate jdbcTemplate;

    private final Set<Long> createdReceiptIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> createdIssueIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> createdProductIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> createdSupplierIds = ConcurrentHashMap.newKeySet();

    @Autowired
    InventoryConcurrencyIntegrationTest(TestRestTemplate restTemplate, JdbcTemplate jdbcTemplate) {
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
    }

    @AfterEach
    void cleanupTestRows() {
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM stock_receipt_items WHERE product_id = ?", productId);
            jdbcTemplate.update("DELETE FROM stock_issue_items WHERE product_id = ?", productId);
        }
        for (Long receiptId : createdReceiptIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE reference_type = 'STOCK_RECEIPT' AND reference_id = ?", receiptId);
            jdbcTemplate.update("DELETE FROM stock_receipts WHERE id = ?", receiptId);
        }
        for (Long issueId : createdIssueIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE reference_type = 'STOCK_ISSUE' AND reference_id = ?", issueId);
            jdbcTemplate.update("DELETE FROM stock_issues WHERE id = ?", issueId);
        }
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
        }
        for (Long supplierId : createdSupplierIds) {
            jdbcTemplate.update("DELETE FROM suppliers WHERE id = ?", supplierId);
        }
        createdReceiptIds.clear();
        createdIssueIds.clear();
        createdProductIds.clear();
        createdSupplierIds.clear();
    }

    @Test
    void concurrentStockIssues_20ThreadsOnStock5_exactly5SucceedAndFinalStockZero() throws InterruptedException {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-CON-" + suffix);
        long productId = createProduct(staffToken, "CON-SKU-" + suffix, "Sản phẩm Đồng thời " + suffix);
        createConfirmedReceipt(staffToken, supplierId, productId, 5, new BigDecimal("4000.00"));

        int threadCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger success201 = new AtomicInteger(0);
        AtomicInteger conflict409 = new AtomicInteger(0);
        AtomicInteger otherErrors = new AtomicInteger(0);
        Set<String> issueCodes = ConcurrentHashMap.newKeySet();

        for (int i = 0; i < threadCount; i++) {
            final int workerIndex = i;
            executor.submit(() -> {
                try {
                    readyLatch.countDown();
                    startLatch.await();

                    ResponseEntity<Map<String, Object>> response = exchangeJson(
                            "/api/v1/stock-issues",
                            HttpMethod.POST,
                            Map.of(
                                    "issueType", IssueType.SALE.name(),
                                    "customerName", "Concurrent Buyer " + workerIndex,
                                    "items", List.of(Map.of(
                                            "productId", productId,
                                            "quantity", 1,
                                            "unitPrice", new BigDecimal("6000.00")
                                    ))
                            ),
                            staffToken
                    );

                    if (response.getStatusCode() == HttpStatus.CREATED && response.getBody() != null) {
                        success201.incrementAndGet();
                        Map<String, Object> data = asMap(response.getBody().get("data"));
                        createdIssueIds.add(((Number) data.get("id")).longValue());
                        issueCodes.add((String) data.get("issueCode"));
                    } else if (response.getStatusCode() == HttpStatus.CONFLICT
                            && response.getBody() != null
                            && "INSUFFICIENT_STOCK".equals(response.getBody().get("code"))) {
                        conflict409.incrementAndGet();
                    } else {
                        otherErrors.incrementAndGet();
                    }
                } catch (Exception ex) {
                    otherErrors.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(15, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(success201.get()).isEqualTo(5);
        assertThat(conflict409.get()).isEqualTo(15);
        assertThat(otherErrors.get()).isZero();
        assertThat(issueCodes).hasSize(5);

        Integer finalProductStock = jdbcTemplate.queryForObject(
                "SELECT current_stock FROM products WHERE id = ?",
                Integer.class,
                productId
        );
        assertThat(finalProductStock).isZero();

        List<Map<String, Object>> outMovements = jdbcTemplate.queryForList(
                "SELECT * FROM stock_movements WHERE product_id = ? AND movement_type = 'OUT_ISSUE' ORDER BY id ASC",
                productId
        );
        assertThat(outMovements).hasSize(5);
        for (Map<String, Object> movement : outMovements) {
            int before = ((Number) movement.get("stock_before")).intValue();
            int change = ((Number) movement.get("quantity_change")).intValue();
            int after = ((Number) movement.get("stock_after")).intValue();
            assertThat(change).isEqualTo(-1);
            assertThat(after).isEqualTo(before + change);
            assertThat(after).isGreaterThanOrEqualTo(0);
        }
    }

    @Test
    void concurrentCrossOrderIssues_noDeadlock() throws InterruptedException {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-DLK-" + suffix);
        long productA = createProduct(staffToken, "DLK-A-" + suffix, "Sản phẩm A " + suffix);
        long productB = createProduct(staffToken, "DLK-B-" + suffix, "Sản phẩm B " + suffix);
        createConfirmedReceipt(staffToken, supplierId, productA, 20, new BigDecimal("3000.00"));
        createConfirmedReceipt(staffToken, supplierId, productB, 20, new BigDecimal("4000.00"));

        int threadCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger success201 = new AtomicInteger(0);
        AtomicInteger otherErrors = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            final boolean abOrder = (i % 2 == 0);
            executor.submit(() -> {
                try {
                    readyLatch.countDown();
                    startLatch.await();

                    List<Map<String, Object>> items = abOrder
                            ? List.of(
                                    Map.of("productId", productA, "quantity", 1, "unitPrice", 5000),
                                    Map.of("productId", productB, "quantity", 1, "unitPrice", 6000)
                            )
                            : List.of(
                                    Map.of("productId", productB, "quantity", 1, "unitPrice", 6000),
                                    Map.of("productId", productA, "quantity", 1, "unitPrice", 5000)
                            );

                    ResponseEntity<Map<String, Object>> response = exchangeJson(
                            "/api/v1/stock-issues",
                            HttpMethod.POST,
                            Map.of("issueType", IssueType.SALE.name(), "items", items),
                            staffToken
                    );

                    if (response.getStatusCode() == HttpStatus.CREATED && response.getBody() != null) {
                        success201.incrementAndGet();
                        Map<String, Object> data = asMap(response.getBody().get("data"));
                        createdIssueIds.add(((Number) data.get("id")).longValue());
                    } else {
                        otherErrors.incrementAndGet();
                    }
                } catch (Exception ex) {
                    otherErrors.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(15, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(success201.get()).isEqualTo(20);
        assertThat(otherErrors.get()).isZero();

        Integer finalStockA = jdbcTemplate.queryForObject(
                "SELECT current_stock FROM products WHERE id = ?",
                Integer.class,
                productA
        );
        Integer finalStockB = jdbcTemplate.queryForObject(
                "SELECT current_stock FROM products WHERE id = ?",
                Integer.class,
                productB
        );
        assertThat(finalStockA).isZero();
        assertThat(finalStockB).isZero();

        Integer movementsA = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_movements WHERE product_id = ? AND movement_type = 'OUT_ISSUE'",
                Integer.class,
                productA
        );
        Integer movementsB = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_movements WHERE product_id = ? AND movement_type = 'OUT_ISSUE'",
                Integer.class,
                productB
        );
        assertThat(movementsA).isEqualTo(20);
        assertThat(movementsB).isEqualTo(20);
    }

    private long createSupplier(String token, String code) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/suppliers",
                HttpMethod.POST,
                Map.of("code", code, "name", "Supplier " + code),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long supplierId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdSupplierIds.add(supplierId);
        return supplierId;
    }

    private long createProduct(String token, String sku, String name) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/products",
                HttpMethod.POST,
                Map.of(
                        "sku", sku,
                        "name", name,
                        "unit", "chai",
                        "importPrice", 3000,
                        "sellPrice", 6000,
                        "minStockThreshold", 5
                ),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long productId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdProductIds.add(productId);
        return productId;
    }

    private void createConfirmedReceipt(String token, long supplierId, long productId, int qty, BigDecimal unitPrice) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", supplierId,
                        "confirmImmediately", true,
                        "items", List.of(Map.of("productId", productId, "quantity", qty, "unitPrice", unitPrice))
                ),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createdReceiptIds.add(((Number) asMap(response.getBody().get("data")).get("id")).longValue());
    }

    private String loginAccessToken(String username, String password) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/auth/login",
                HttpMethod.POST,
                Map.of("username", username, "password", password),
                null
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) asMap(response.getBody().get("data")).get("accessToken");
    }

    private ResponseEntity<Map<String, Object>> exchangeJson(
            String path,
            HttpMethod method,
            Object payload,
            String bearerToken
    ) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        if (payload != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        HttpEntity<?> entity = payload != null ? new HttpEntity<>(payload, headers) : new HttpEntity<>(headers);
        return restTemplate.exchange(path, method, entity, MAP_RESPONSE_TYPE);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<String, Object>) value;
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
