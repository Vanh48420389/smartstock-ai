package com.smartstock.module.inventory;

import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.IssueType;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.entity.ReferenceType;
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
class InventoryIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final TestRestTemplate restTemplate;
    private final JdbcTemplate jdbcTemplate;

    private final List<Long> createdReceiptIds = new ArrayList<>();
    private final List<Long> createdIssueIds = new ArrayList<>();
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @Autowired
    InventoryIntegrationTest(TestRestTemplate restTemplate, JdbcTemplate jdbcTemplate) {
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
    }

    @BeforeEach
    void initState() {
        createdReceiptIds.clear();
        createdIssueIds.clear();
        createdProductIds.clear();
        createdSupplierIds.clear();
        createdUserIds.clear();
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
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    void receipt_createDraftThenConfirm_increasesStockAndWritesLedger() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        Long staffUserId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = 'staff'",
                Long.class
        );
        assertThat(staffUserId).isNotNull();
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-RCV-" + suffix, "NCC Nhập Kho " + suffix);
        long productId = createProduct(staffToken, "RCV-SKU-" + suffix, "Nước Khoáng " + suffix, 3500, 5000);

        Map<String, Object> receiptPayload = new HashMap<>();
        receiptPayload.put("supplierId", supplierId);
        receiptPayload.put("invoiceNumber", "HD-" + suffix);
        receiptPayload.put("receiptDate", LocalDate.now(ZoneOffset.UTC).toString());
        receiptPayload.put("confirmImmediately", false);
        receiptPayload.put("note", "Tạo phiếu nháp kiểm tra");
        receiptPayload.put("items", List.of(
                Map.of(
                        "productId", productId,
                        "quantity", 12,
                        "unitPrice", new BigDecimal("3650.55"),
                        "note", "1 thùng"
                )
        ));

        ResponseEntity<Map<String, Object>> draftResponse = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                receiptPayload,
                staffToken
        );

        assertThat(draftResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> draftData = asMap(draftResponse.getBody().get("data"));
        long receiptId = ((Number) draftData.get("id")).longValue();
        createdReceiptIds.add(receiptId);

        assertThat((String) draftData.get("receiptCode")).matches("PN-\\d{8}-\\d{4,}");
        assertThat(draftData.get("status")).isEqualTo(DocumentStatus.DRAFT.name());
        assertThat(draftData.get("source")).isEqualTo(ReceiptSource.MANUAL.name());
        assertThat(((Number) draftData.get("createdById")).longValue()).isEqualTo(staffUserId);
        assertThat(draftData.get("createdBy")).isNotNull();
        assertThat(new BigDecimal(String.valueOf(draftData.get("totalAmount"))))
                .isEqualByComparingTo("43806.60");
        assertThat(asListOfMaps(draftData.get("items"))).hasSize(1);
        assertThat(new BigDecimal(String.valueOf(asListOfMaps(draftData.get("items")).get(0).get("lineTotal"))))
                .isEqualByComparingTo("43806.60");

        assertThat(getCurrentStockFromDb(productId)).isZero();
        assertThat(countMovementsForProduct(productId)).isZero();

        // STAFF cannot confirm with updateProductImportPrice=true -> 403 FORBIDDEN, receipt stays DRAFT
        ResponseEntity<Map<String, Object>> staffConfirmPriceResp = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/confirm",
                HttpMethod.POST,
                Map.of("updateProductImportPrice", true),
                staffToken
        );
        assertThat(staffConfirmPriceResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffConfirmPriceResp.getBody().get("code")).isEqualTo("FORBIDDEN");
        assertThat(getCurrentStockFromDb(productId)).isZero();
        BigDecimal unchangedImportPrice = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                productId
        );
        assertThat(unchangedImportPrice).isEqualByComparingTo("3500.00");

        // ADMIN confirming with updateProductImportPrice=true succeeds and updates product import price
        String adminToken = loginAccessToken("admin", "Admin@123");
        ResponseEntity<Map<String, Object>> confirmResponse = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/confirm",
                HttpMethod.POST,
                Map.of("updateProductImportPrice", true),
                adminToken
        );

        assertThat(confirmResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> confirmedData = asMap(confirmResponse.getBody().get("data"));
        assertThat(confirmedData.get("status")).isEqualTo(DocumentStatus.CONFIRMED.name());
        assertThat(confirmedData.get("confirmedBy")).isNotNull();
        assertThat(confirmedData.get("confirmedAt")).isNotNull();

        assertThat(getCurrentStockFromDb(productId)).isEqualTo(12);
        BigDecimal dbImportPrice = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                productId
        );
        assertThat(dbImportPrice).isEqualByComparingTo("3650.55");

        List<Map<String, Object>> movements = jdbcTemplate.queryForList(
                "SELECT * FROM stock_movements WHERE product_id = ? ORDER BY id ASC",
                productId
        );
        assertThat(movements).hasSize(1);
        Map<String, Object> movement = movements.get(0);
        assertThat(movement.get("movement_type")).isEqualTo(MovementType.IN_RECEIPT.name());
        assertThat(((Number) movement.get("stock_before")).intValue()).isZero();
        assertThat(((Number) movement.get("quantity_change")).intValue()).isEqualTo(12);
        assertThat(((Number) movement.get("stock_after")).intValue()).isEqualTo(12);
        assertThat(movement.get("reference_type")).isEqualTo(ReferenceType.STOCK_RECEIPT.name());
        assertThat(((Number) movement.get("reference_id")).longValue()).isEqualTo(receiptId);
        assertThat(movement.get("reference_code")).isEqualTo(confirmedData.get("receiptCode"));

        ResponseEntity<Map<String, Object>> secondConfirm = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/confirm",
                HttpMethod.POST,
                Map.of("updateProductImportPrice", false),
                staffToken
        );
        assertThat(secondConfirm.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(secondConfirm.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");
    }

    @Test
    void receipt_cancelConfirmedByStaff_returns403_andByAdminReversesStock() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        Long staffUserId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = 'staff'",
                Long.class
        );
        assertThat(staffUserId).isNotNull();
        String suffix = shortId();
        long supplierId = createSupplier(adminToken, "NCC-CAN-" + suffix, "NCC Hủy Phiếu " + suffix);
        long productId = createProduct(adminToken, "CAN-SKU-" + suffix, "Sản Phẩm Hủy " + suffix, 2000, 3000);

        long receiptId = createConfirmedReceipt(staffToken, supplierId, productId, 10, new BigDecimal("2000.00"));
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(10);

        // STAFF cannot cancel CONFIRMED receipt -> 403
        ResponseEntity<Map<String, Object>> staffCancelConfirmed = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Nhân viên thử hủy"),
                staffToken
        );
        assertThat(staffCancelConfirmed.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffCancelConfirmed.getBody().get("code")).isEqualTo("FORBIDDEN");
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(10);

        // Issue 6 units so stock drops to 4 (< 10 receipt qty) -> ADMIN cancelling receipt must fail 409 INSUFFICIENT_STOCK
        long issueId = createConfirmedIssue(staffToken, productId, 6, new BigDecimal("3000.00"));
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(4);

        ResponseEntity<Map<String, Object>> adminCancelInsufficient = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Hủy khi đã bán bớt"),
                adminToken
        );
        assertThat(adminCancelInsufficient.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(adminCancelInsufficient.getBody().get("code")).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(4);

        // Cancel the issue first to restore stock to 10, then ADMIN cancels receipt cleanly
        ResponseEntity<Map<String, Object>> cancelIssueResp = exchangeJson(
                "/api/v1/stock-issues/" + issueId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Hoàn xuất để hủy nhập"),
                adminToken
        );
        assertThat(cancelIssueResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(10);

        ResponseEntity<Map<String, Object>> adminCancelConfirmed = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Nhập nhầm lô hàng"),
                adminToken
        );
        assertThat(adminCancelConfirmed.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> cancelledReceipt = asMap(adminCancelConfirmed.getBody().get("data"));
        assertThat(cancelledReceipt.get("status")).isEqualTo(DocumentStatus.CANCELLED.name());
        assertThat(cancelledReceipt.get("cancelledBy")).isNotNull();
        assertThat(cancelledReceipt.get("cancelledAt")).isNotNull();
        assertThat(cancelledReceipt.get("cancelReason")).isEqualTo("Nhập nhầm lô hàng");
        assertThat(getCurrentStockFromDb(productId)).isZero();

        List<Map<String, Object>> cancelMovements = jdbcTemplate.queryForList(
                "SELECT * FROM stock_movements WHERE product_id = ? AND movement_type = ? ORDER BY id DESC",
                productId,
                MovementType.CANCEL_RECEIPT.name()
        );
        assertThat(cancelMovements).hasSize(1);
        assertThat(((Number) cancelMovements.get(0).get("quantity_change")).intValue()).isEqualTo(-10);
        assertThat(((Number) cancelMovements.get(0).get("stock_before")).intValue()).isEqualTo(10);
        assertThat(((Number) cancelMovements.get(0).get("stock_after")).intValue()).isZero();

        // Double cancel -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> doubleCancel = exchangeJson(
                "/api/v1/stock-receipts/" + receiptId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Hủy lại"),
                adminToken
        );
        assertThat(doubleCancel.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(doubleCancel.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        // Another STAFF cannot cancel someone else's DRAFT; owner STAFF can cancel own DRAFT without stock change
        String otherStaffUsername = "staff_other_" + suffix;
        createStaffUser(adminToken, otherStaffUsername, "Staff@123");
        String otherStaffToken = loginAccessToken(otherStaffUsername, "Staff@123");

        Map<String, Object> draftPayload = Map.of(
                "supplierId", supplierId,
                "confirmImmediately", false,
                "items", List.of(Map.of("productId", productId, "quantity", 5, "unitPrice", 2000))
        );
        ResponseEntity<Map<String, Object>> staffDraftResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                draftPayload,
                staffToken
        );
        assertThat(staffDraftResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> staffDraftData = asMap(staffDraftResp.getBody().get("data"));
        assertThat(((Number) staffDraftData.get("createdById")).longValue()).isEqualTo(staffUserId);
        long draftId = ((Number) staffDraftData.get("id")).longValue();
        createdReceiptIds.add(draftId);

        ResponseEntity<Map<String, Object>> otherStaffCancelDraft = exchangeJson(
                "/api/v1/stock-receipts/" + draftId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Không phải người tạo"),
                otherStaffToken
        );
        assertThat(otherStaffCancelDraft.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(otherStaffCancelDraft.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> ownerCancelDraft = exchangeJson(
                "/api/v1/stock-receipts/" + draftId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Tự hủy nháp"),
                staffToken
        );
        assertThat(ownerCancelDraft.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asMap(ownerCancelDraft.getBody().get("data")).get("status"))
                .isEqualTo(DocumentStatus.CANCELLED.name());
        assertThat(getCurrentStockFromDb(productId)).isZero();

        // Query receipt list & detail
        ResponseEntity<Map<String, Object>> listReceipts = getWithToken(
                "/api/v1/stock-receipts?supplierId=" + supplierId + "&status=CANCELLED&size=999&sort=invalidField,desc",
                staffToken
        );
        assertThat(listReceipts.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> pageData = asMap(listReceipts.getBody().get("data"));
        assertThat(((Number) pageData.get("size")).intValue()).isEqualTo(100);
        List<Map<String, Object>> listedReceiptItems = asListOfMaps(pageData.get("items"));
        assertThat(listedReceiptItems).hasSize(2);
        assertThat(listedReceiptItems).allSatisfy(item -> assertThat(item.get("createdById")).isNotNull());

        ResponseEntity<Map<String, Object>> detailReceipt = getWithToken(
                "/api/v1/stock-receipts/" + receiptId,
                staffToken
        );
        assertThat(detailReceipt.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> detailReceiptData = asMap(detailReceipt.getBody().get("data"));
        assertThat(detailReceiptData.get("createdById")).isNotNull();
        assertThat(asListOfMaps(detailReceiptData.get("items"))).hasSize(1);
    }

    @Test
    void issue_createConfirmed_decreasesStockAndWritesLedger() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-ISS-" + suffix, "NCC Xuất Kho " + suffix);
        long productId = createProduct(staffToken, "ISS-SKU-" + suffix, "Bánh Snack " + suffix, 6000, 10000);
        createConfirmedReceipt(staffToken, supplierId, productId, 20, new BigDecimal("6000.00"));

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<String, Object> issuePayload = new HashMap<>();
        issuePayload.put("issueType", IssueType.SALE.name());
        issuePayload.put("customerName", "Khách lẻ " + suffix);
        issuePayload.put("customerPhone", "0909123456");
        issuePayload.put("issueDate", today.toString());
        issuePayload.put("note", "Bán tại quầy");
        issuePayload.put("items", List.of(
                Map.of("productId", productId, "quantity", 7, "unitPrice", new BigDecimal("10500.25"))
        ));

        ResponseEntity<Map<String, Object>> issueResp = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                issuePayload,
                staffToken
        );

        assertThat(issueResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> issueData = asMap(issueResp.getBody().get("data"));
        long issueId = ((Number) issueData.get("id")).longValue();
        createdIssueIds.add(issueId);

        assertThat((String) issueData.get("issueCode")).matches("PX-\\d{8}-\\d{4,}");
        assertThat(issueData.get("status")).isEqualTo(DocumentStatus.CONFIRMED.name());
        assertThat(issueData.get("issueType")).isEqualTo(IssueType.SALE.name());
        assertThat(new BigDecimal(String.valueOf(issueData.get("totalAmount"))))
                .isEqualByComparingTo("73501.75");
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(13);

        ResponseEntity<Map<String, Object>> movementsResp = getWithToken(
                "/api/v1/stock-movements?productId=" + productId + "&movementType=OUT_ISSUE&fromDate="
                        + today + "&toDate=" + today + "&size=200&sort=unknownField,asc",
                staffToken
        );
        assertThat(movementsResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> movementPage = asMap(movementsResp.getBody().get("data"));
        assertThat(((Number) movementPage.get("size")).intValue()).isEqualTo(100);
        List<Map<String, Object>> movementItems = asListOfMaps(movementPage.get("items"));
        assertThat(movementItems).hasSize(1);
        Map<String, Object> outMovement = movementItems.get(0);
        assertThat(((Number) outMovement.get("quantityChange")).intValue()).isEqualTo(-7);
        assertThat(((Number) outMovement.get("stockBefore")).intValue()).isEqualTo(20);
        assertThat(((Number) outMovement.get("stockAfter")).intValue()).isEqualTo(13);
        assertThat(outMovement.get("referenceCode")).isEqualTo(issueData.get("issueCode"));
        assertThat(outMovement.get("referenceType")).isEqualTo(ReferenceType.STOCK_ISSUE.name());

        ResponseEntity<Map<String, Object>> listIssues = getWithToken(
                "/api/v1/stock-issues?keyword=" + issueData.get("issueCode") + "&issueType=SALE&status=CONFIRMED",
                staffToken
        );
        assertThat(listIssues.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asListOfMaps(asMap(listIssues.getBody().get("data")).get("items"))).hasSize(1);

        ResponseEntity<Map<String, Object>> detailIssue = getWithToken(
                "/api/v1/stock-issues/" + issueId,
                staffToken
        );
        assertThat(detailIssue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asListOfMaps(asMap(detailIssue.getBody().get("data")).get("items"))).hasSize(1);
    }

    @Test
    void issue_duplicateProductLinesExceedingStock_returns409() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-DUP-" + suffix, "NCC Trùng Dòng " + suffix);
        long productId = createProduct(staffToken, "DUP-LINE-" + suffix, "Sữa Tươi " + suffix, 20000, 28000);
        createConfirmedReceipt(staffToken, supplierId, productId, 5, new BigDecimal("20000.00"));

        Map<String, Object> issuePayload = Map.of(
                "issueType", IssueType.SALE.name(),
                "customerName", "Khách mua 2 dòng",
                "items", List.of(
                        Map.of("productId", productId, "quantity", 4, "unitPrice", 28000),
                        Map.of("productId", productId, "quantity", 3, "unitPrice", 28000)
                )
        );

        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                issuePayload,
                staffToken
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        Map<String, Object> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("success")).isEqualTo(false);
        assertThat(body.get("code")).isEqualTo("INSUFFICIENT_STOCK");

        List<Map<String, Object>> errors = asListOfMaps(body.get("errors"));
        assertThat(errors).hasSize(1);
        Map<String, Object> meta = asMap(errors.get(0).get("meta"));
        assertThat(((Number) meta.get("productId")).longValue()).isEqualTo(productId);
        assertThat(((Number) meta.get("availableStock")).intValue()).isEqualTo(5);
        assertThat(((Number) meta.get("requestedQuantity")).intValue()).isEqualTo(7);

        assertThat(getCurrentStockFromDb(productId)).isEqualTo(5);
        Integer outCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_movements WHERE product_id = ? AND movement_type = 'OUT_ISSUE'",
                Integer.class,
                productId
        );
        assertThat(outCount).isZero();
    }

    @Test
    void issue_cancelConfirmedByAdmin_restoresStockAndWritesCancelIssue() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(adminToken, "NCC-ICN-" + suffix, "NCC Hoàn Xuất " + suffix);
        long productId = createProduct(adminToken, "ICN-SKU-" + suffix, "Trà Xanh " + suffix, 5000, 9000);
        createConfirmedReceipt(adminToken, supplierId, productId, 10, new BigDecimal("5000.00"));
        long issueId = createConfirmedIssue(staffToken, productId, 4, new BigDecimal("9000.00"));
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(6);

        ResponseEntity<Map<String, Object>> staffCancel = exchangeJson(
                "/api/v1/stock-issues/" + issueId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Staff thử hủy xuất"),
                staffToken
        );
        assertThat(staffCancel.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffCancel.getBody().get("code")).isEqualTo("FORBIDDEN");
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(6);

        ResponseEntity<Map<String, Object>> adminCancel = exchangeJson(
                "/api/v1/stock-issues/" + issueId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Khách hủy đơn"),
                adminToken
        );
        assertThat(adminCancel.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> cancelledIssue = asMap(adminCancel.getBody().get("data"));
        assertThat(cancelledIssue.get("status")).isEqualTo(DocumentStatus.CANCELLED.name());
        assertThat(cancelledIssue.get("cancelReason")).isEqualTo("Khách hủy đơn");
        assertThat(cancelledIssue.get("cancelledBy")).isNotNull();
        assertThat(cancelledIssue.get("cancelledAt")).isNotNull();
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(10);

        List<Map<String, Object>> cancelMovements = jdbcTemplate.queryForList(
                "SELECT * FROM stock_movements WHERE product_id = ? AND movement_type = ?",
                productId,
                MovementType.CANCEL_ISSUE.name()
        );
        assertThat(cancelMovements).hasSize(1);
        assertThat(((Number) cancelMovements.get(0).get("quantity_change")).intValue()).isEqualTo(4);
        assertThat(((Number) cancelMovements.get(0).get("stock_before")).intValue()).isEqualTo(6);
        assertThat(((Number) cancelMovements.get(0).get("stock_after")).intValue()).isEqualTo(10);

        ResponseEntity<Map<String, Object>> doubleCancel = exchangeJson(
                "/api/v1/stock-issues/" + issueId + "/cancel",
                HttpMethod.POST,
                Map.of("cancelReason", "Hủy lần 2"),
                adminToken
        );
        assertThat(doubleCancel.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(doubleCancel.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");
    }

    @Test
    void inactiveSupplierOrProduct_onReceiptOrIssue_isRejectedCleanly() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();
        long activeSupplierId = createSupplier(adminToken, "NCC-ACT-" + suffix, "NCC Hoạt Động " + suffix);
        long inactiveSupplierId = createSupplier(adminToken, "NCC-INA-" + suffix, "NCC Ngừng " + suffix);
        long activeProductId = createProduct(adminToken, "ACT-PRD-" + suffix, "SP Hoạt Động " + suffix, 1000, 2000);
        long inactiveProductId = createProduct(adminToken, "INA-PRD-" + suffix, "SP Ngừng " + suffix, 1000, 2000);

        // Create a draft receipt with active product BEFORE deactivating product
        ResponseEntity<Map<String, Object>> draftBeforeDeactivate = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", activeSupplierId,
                        "confirmImmediately", false,
                        "items", List.of(Map.of("productId", inactiveProductId, "quantity", 5, "unitPrice", 1000))
                ),
                adminToken
        );
        assertThat(draftBeforeDeactivate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long draftId = ((Number) asMap(draftBeforeDeactivate.getBody().get("data")).get("id")).longValue();
        createdReceiptIds.add(draftId);

        // Soft-delete supplier and product
        assertThat(exchangeJson("/api/v1/suppliers/" + inactiveSupplierId, HttpMethod.DELETE, null, adminToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(exchangeJson("/api/v1/products/" + inactiveProductId, HttpMethod.DELETE, null, adminToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        // Receipt with inactive supplier -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> receiptInactiveSupplier = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", inactiveSupplierId,
                        "confirmImmediately", true,
                        "items", List.of(Map.of("productId", activeProductId, "quantity", 5, "unitPrice", 1000))
                ),
                adminToken
        );
        assertThat(receiptInactiveSupplier.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(receiptInactiveSupplier.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        // Receipt with inactive product -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> receiptInactiveProduct = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", activeSupplierId,
                        "confirmImmediately", true,
                        "items", List.of(Map.of("productId", inactiveProductId, "quantity", 5, "unitPrice", 1000))
                ),
                adminToken
        );
        assertThat(receiptInactiveProduct.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(receiptInactiveProduct.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        // Confirming previously drafted receipt whose product is now inactive -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> confirmInactiveProductDraft = exchangeJson(
                "/api/v1/stock-receipts/" + draftId + "/confirm",
                HttpMethod.POST,
                null,
                adminToken
        );
        assertThat(confirmInactiveProductDraft.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(confirmInactiveProductDraft.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        // Issue with inactive product -> 409 INVALID_STATE_TRANSITION
        ResponseEntity<Map<String, Object>> issueInactiveProduct = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                Map.of(
                        "issueType", IssueType.SALE.name(),
                        "items", List.of(Map.of("productId", inactiveProductId, "quantity", 1, "unitPrice", 2000))
                ),
                adminToken
        );
        assertThat(issueInactiveProduct.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(issueInactiveProduct.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");
    }

    @Test
    void queryFilters_emptyParamsAndMultiShortfallsAndDefaults_workCleanly() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-FLT-" + suffix, "Nhà Cung Cấp Đặc Biệt " + suffix);
        long product1 = createProduct(staffToken, "FLT-A-" + suffix, "Sản phẩm Một " + suffix, 1000, 2500);
        long product2 = createProduct(staffToken, "FLT-B-" + suffix, "Sản phẩm Hai " + suffix, 2000, 4500);

        // Confirm receipt with updateProductImportPrice=false -> importPrice must remain 1000.00
        ResponseEntity<Map<String, Object>> receiptResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", supplierId,
                        "invoiceNumber", "INV-FLT-" + suffix,
                        "confirmImmediately", true,
                        "updateProductImportPrice", false,
                        "items", List.of(
                                Map.of("productId", product1, "quantity", 10, "unitPrice", 1500),
                                Map.of("productId", product2, "quantity", 3, "unitPrice", 2500)
                        )
                ),
                staffToken
        );
        assertThat(receiptResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createdReceiptIds.add(((Number) asMap(receiptResp.getBody().get("data")).get("id")).longValue());

        BigDecimal p1Import = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                product1
        );
        assertThat(p1Import).isEqualByComparingTo("1000.00");

        // Multi-product shortfall: request 12 of product1 (avail 10) and 5 of product2 (avail 3) -> 2 errors in errors[]
        ResponseEntity<Map<String, Object>> multiShortfallResp = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                Map.of(
                        "items", List.of(
                                Map.of("productId", product1, "quantity", 12),
                                Map.of("productId", product2, "quantity", 5)
                        )
                ),
                staffToken
        );
        assertThat(multiShortfallResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(multiShortfallResp.getBody().get("code")).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(asListOfMaps(multiShortfallResp.getBody().get("errors"))).hasSize(2);
        assertThat(getCurrentStockFromDb(product1)).isEqualTo(10);
        assertThat(getCurrentStockFromDb(product2)).isEqualTo(3);

        // Duplicate product lines in issue that SUCCEEDS (4 + 3 = 7 <= 10) and omits unitPrice & issueType
        ResponseEntity<Map<String, Object>> dupLineSuccessResp = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                Map.of(
                        "items", List.of(
                                Map.of("productId", product1, "quantity", 4),
                                Map.of("productId", product1, "quantity", 3)
                        )
                ),
                staffToken
        );
        assertThat(dupLineSuccessResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> dupIssueData = asMap(dupLineSuccessResp.getBody().get("data"));
        createdIssueIds.add(((Number) dupIssueData.get("id")).longValue());
        assertThat(dupIssueData.get("issueType")).isEqualTo(IssueType.SALE.name());
        // 7 * 2500.00 = 17500.00
        assertThat(new BigDecimal(String.valueOf(dupIssueData.get("totalAmount"))))
                .isEqualByComparingTo("17500.00");
        assertThat(getCurrentStockFromDb(product1)).isEqualTo(3);

        List<Map<String, Object>> p1OutMovements = jdbcTemplate.queryForList(
                "SELECT * FROM stock_movements WHERE product_id = ? AND movement_type = 'OUT_ISSUE' ORDER BY id ASC",
                product1
        );
        assertThat(p1OutMovements).hasSize(2);
        assertThat(((Number) p1OutMovements.get(0).get("stock_before")).intValue()).isEqualTo(10);
        assertThat(((Number) p1OutMovements.get(0).get("stock_after")).intValue()).isEqualTo(6);
        assertThat(((Number) p1OutMovements.get(1).get("stock_before")).intValue()).isEqualTo(6);
        assertThat(((Number) p1OutMovements.get(1).get("stock_after")).intValue()).isEqualTo(3);

        // Empty query params matching docs/API contract + keyword search by supplier name & invoiceNumber
        ResponseEntity<Map<String, Object>> emptyParamsReceipts = getWithToken(
                "/api/v1/stock-receipts?keyword=&supplierId=&status=&source=&fromDate=&toDate=&page=0&size=20&sort=createdAt,desc",
                staffToken
        );
        assertThat(emptyParamsReceipts.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> keywordReceipts = getWithToken(
                "/api/v1/stock-receipts?keyword=" + "INV-FLT-" + suffix,
                staffToken
        );
        assertThat(keywordReceipts.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asListOfMaps(asMap(keywordReceipts.getBody().get("data")).get("items"))).hasSize(1);

        ResponseEntity<Map<String, Object>> emptyParamsIssues = getWithToken(
                "/api/v1/stock-issues?keyword=&issueType=&status=&fromDate=&toDate=&page=0&size=20&sort=createdAt,desc",
                staffToken
        );
        assertThat(emptyParamsIssues.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> emptyParamsMovements = getWithToken(
                "/api/v1/stock-movements?productId=&movementType=&fromDate=&toDate=&page=0&size=20&sort=createdAt,desc",
                staffToken
        );
        assertThat(emptyParamsMovements.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 404 & 400 validation checks
        ResponseEntity<Map<String, Object>> notFoundReceipt = getWithToken("/api/v1/stock-receipts/99999999", staffToken);
        assertThat(notFoundReceipt.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFoundReceipt.getBody().get("code")).isEqualTo("RESOURCE_NOT_FOUND");

        ResponseEntity<Map<String, Object>> notFoundIssue = getWithToken("/api/v1/stock-issues/99999999", staffToken);
        assertThat(notFoundIssue.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFoundIssue.getBody().get("code")).isEqualTo("RESOURCE_NOT_FOUND");

        ResponseEntity<Map<String, Object>> emptyItemsIssue = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                Map.of("items", List.of()),
                staffToken
        );
        assertThat(emptyItemsIssue.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(emptyItemsIssue.getBody().get("code")).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void receiptAndIssue_nullArrayElements_return400ValidationError() {
        String staffToken = loginAccessToken("staff", "Staff@123");

        Map<String, Object> receiptPayload = new HashMap<>();
        receiptPayload.put("supplierId", 1L);
        receiptPayload.put("items", Collections.singletonList(null));

        ResponseEntity<Map<String, Object>> receiptResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                receiptPayload,
                staffToken
        );
        assertThat(receiptResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(receiptResp.getBody()).isNotNull();
        assertThat(receiptResp.getBody().get("success")).isEqualTo(false);
        assertThat(receiptResp.getBody().get("code")).isEqualTo("VALIDATION_ERROR");

        Map<String, Object> issuePayload = new HashMap<>();
        issuePayload.put("items", Collections.singletonList(null));

        ResponseEntity<Map<String, Object>> issueResp = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                issuePayload,
                staffToken
        );
        assertThat(issueResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(issueResp.getBody()).isNotNull();
        assertThat(issueResp.getBody().get("success")).isEqualTo(false);
        assertThat(issueResp.getBody().get("code")).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void receipt_createWithUpdateImportPrice_forbiddenForStaff_falseSucceeds() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        long supplierId = createSupplier(staffToken, "NCC-RBAC-IP-" + suffix, "NCC ImportPrice " + suffix);
        long productId = createProduct(staffToken, "IP-SKU-" + suffix, "SP ImportPrice " + suffix, 4000, 6000);

        // STAFF creating confirmed receipt with updateProductImportPrice=true -> 403 FORBIDDEN
        ResponseEntity<Map<String, Object>> staffConfirmResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", supplierId,
                        "confirmImmediately", true,
                        "updateProductImportPrice", true,
                        "items", List.of(Map.of("productId", productId, "quantity", 5, "unitPrice", new BigDecimal("4500.00")))
                ),
                staffToken
        );
        assertThat(staffConfirmResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffConfirmResp.getBody().get("code")).isEqualTo("FORBIDDEN");
        assertThat(getCurrentStockFromDb(productId)).isZero();

        // STAFF creating draft receipt with updateProductImportPrice=true -> 403 FORBIDDEN
        ResponseEntity<Map<String, Object>> staffDraftResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", supplierId,
                        "confirmImmediately", false,
                        "updateProductImportPrice", true,
                        "items", List.of(Map.of("productId", productId, "quantity", 5, "unitPrice", new BigDecimal("4500.00")))
                ),
                staffToken
        );
        assertThat(staffDraftResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffDraftResp.getBody().get("code")).isEqualTo("FORBIDDEN");

        // STAFF creating confirmed receipt with updateProductImportPrice=false -> 201 CREATED, price unchanged
        ResponseEntity<Map<String, Object>> staffFalseResp = exchangeJson(
                "/api/v1/stock-receipts",
                HttpMethod.POST,
                Map.of(
                        "supplierId", supplierId,
                        "confirmImmediately", true,
                        "updateProductImportPrice", false,
                        "items", List.of(Map.of("productId", productId, "quantity", 5, "unitPrice", new BigDecimal("4500.00")))
                ),
                staffToken
        );
        assertThat(staffFalseResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createdReceiptIds.add(((Number) asMap(staffFalseResp.getBody().get("data")).get("id")).longValue());
        assertThat(getCurrentStockFromDb(productId)).isEqualTo(5);
        BigDecimal dbPrice = jdbcTemplate.queryForObject(
                "SELECT import_price FROM products WHERE id = ?",
                BigDecimal.class,
                productId
        );
        assertThat(dbPrice).isEqualByComparingTo("4000.00");
    }

    private long createSupplier(String token, String code, String name) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/suppliers",
                HttpMethod.POST,
                Map.of("code", code, "name", name),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long supplierId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdSupplierIds.add(supplierId);
        return supplierId;
    }

    private long createProduct(String token, String sku, String name, int importPrice, int sellPrice) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/products",
                HttpMethod.POST,
                Map.of(
                        "sku", sku,
                        "name", name,
                        "unit", "chai",
                        "importPrice", importPrice,
                        "sellPrice", sellPrice,
                        "minStockThreshold", 5
                ),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long productId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdProductIds.add(productId);
        return productId;
    }

    private long createConfirmedReceipt(String token, long supplierId, long productId, int qty, BigDecimal unitPrice) {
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
        long receiptId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdReceiptIds.add(receiptId);
        return receiptId;
    }

    private long createConfirmedIssue(String token, long productId, int qty, BigDecimal unitPrice) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/stock-issues",
                HttpMethod.POST,
                Map.of(
                        "issueType", IssueType.SALE.name(),
                        "items", List.of(Map.of("productId", productId, "quantity", qty, "unitPrice", unitPrice))
                ),
                token
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long issueId = ((Number) asMap(response.getBody().get("data")).get("id")).longValue();
        createdIssueIds.add(issueId);
        return issueId;
    }

    private void createStaffUser(String adminToken, String username, String password) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/users",
                HttpMethod.POST,
                Map.of(
                        "username", username,
                        "password", password,
                        "fullName", "Nhân viên " + username,
                        "email", username + "@smartstock.local",
                        "role", "STAFF"
                ),
                adminToken
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createdUserIds.add(((Number) asMap(response.getBody().get("data")).get("id")).longValue());
    }

    private int getCurrentStockFromDb(long productId) {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT current_stock FROM products WHERE id = ?",
                Integer.class,
                productId
        );
        assertThat(stock).isNotNull();
        return stock;
    }

    private int countMovementsForProduct(long productId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_movements WHERE product_id = ?",
                Integer.class,
                productId
        );
        assertThat(count).isNotNull();
        return count;
    }

    private String loginAccessToken(String username, String password) {
        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/auth/login",
                HttpMethod.POST,
                Map.of("username", username, "password", password),
                null
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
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

    private ResponseEntity<Map<String, Object>> getWithToken(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), MAP_RESPONSE_TYPE);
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
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
