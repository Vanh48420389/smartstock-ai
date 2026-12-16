package com.smartstock.module.catalog;

import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.repository.ProductRepository;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CatalogIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final TestRestTemplate restTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final ProductRepository productRepository;
    private final TransactionTemplate transactionTemplate;
    private final List<Long> createdProductIds = new ArrayList<>();
    private final List<Long> createdSupplierIds = new ArrayList<>();

    @Autowired
    CatalogIntegrationTest(
            TestRestTemplate restTemplate,
            JdbcTemplate jdbcTemplate,
            ProductRepository productRepository,
            TransactionTemplate transactionTemplate
    ) {
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
        this.productRepository = productRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @BeforeEach
    void cleanupStaleTestRows() {
        jdbcTemplate.update("DELETE FROM products WHERE sku = 'AQUA-500ML'");
        jdbcTemplate.update("DELETE FROM suppliers WHERE code = 'NCC-PEPSI-HN'");
    }

    @AfterEach
    void cleanupCreatedRows() {
        for (Long productId : createdProductIds) {
            jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
        }
        createdProductIds.clear();

        for (Long supplierId : createdSupplierIds) {
            jdbcTemplate.update("DELETE FROM suppliers WHERE id = ?", supplierId);
        }
        createdSupplierIds.clear();

        jdbcTemplate.update("DELETE FROM products WHERE sku = 'AQUA-500ML'");
        jdbcTemplate.update("DELETE FROM suppliers WHERE code = 'NCC-PEPSI-HN'");
    }

    @Test
    void product_createNormalizesSkuAndStartsAtZeroStock() {
        String staffToken = loginAccessToken("staff", "Staff@123");

        Map<String, Object> payload = new HashMap<>();
        payload.put("sku", "  aqua-500ml  ");
        payload.put("barcode", "  8934588012228  ");
        payload.put("name", "Nước suối Aquafina 500ml");
        payload.put("category", "Đồ uống");
        payload.put("unit", "chai");
        payload.put("importPrice", 3500);
        payload.put("sellPrice", 5000);
        payload.put("minStockThreshold", 30);
        payload.put("description", "Thùng 24 chai, bán lẻ theo chai");
        payload.put("currentStock", 999);

        ResponseEntity<Map<String, Object>> response = exchangeJson(
                "/api/v1/products",
                HttpMethod.POST,
                payload,
                staffToken
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("success")).isEqualTo(true);
        assertThat(body.get("code")).isEqualTo("SUCCESS");

        Map<String, Object> data = asMap(body.get("data"));
        long productId = ((Number) data.get("id")).longValue();
        createdProductIds.add(productId);

        assertThat(data.get("sku")).isEqualTo("AQUA-500ML");
        assertThat(data.get("barcode")).isEqualTo("8934588012228");
        assertThat(data.get("name")).isEqualTo("Nước suối Aquafina 500ml");
        assertThat(((Number) data.get("currentStock")).intValue()).isZero();
        assertThat(((Number) data.get("minStockThreshold")).intValue()).isEqualTo(30);
        assertThat(new BigDecimal(String.valueOf(data.get("importPrice"))))
                .isEqualByComparingTo("3500.00");
        assertThat(new BigDecimal(String.valueOf(data.get("sellPrice"))))
                .isEqualByComparingTo("5000.00");
        assertThat(data.get("isLowStock")).isEqualTo(true);
        assertThat(data.get("isActive")).isEqualTo(true);
    }

    @Test
    void product_duplicateSkuOrBarcode_returns409DuplicateResource() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();
        String sku = "DUP-" + suffix.toUpperCase();
        String barcode = "893000" + suffix;

        ResponseEntity<Map<String, Object>> first = createProduct(
                staffToken,
                sku.toLowerCase(),
                barcode,
                "Sản phẩm gốc " + suffix,
                "Đồ uống",
                "chai",
                3500,
                5000,
                10
        );
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map<String, Object>> duplicateSku = postProductRaw(
                staffToken,
                sku.toUpperCase(),
                "893999" + suffix,
                "Trùng SKU"
        );
        assertThat(duplicateSku.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateSku.getBody()).isNotNull();
        assertThat(duplicateSku.getBody().get("success")).isEqualTo(false);
        assertThat(duplicateSku.getBody().get("code")).isEqualTo("DUPLICATE_RESOURCE");

        ResponseEntity<Map<String, Object>> duplicateBarcode = postProductRaw(
                staffToken,
                "OTHER-" + suffix.toUpperCase(),
                barcode,
                "Trùng Barcode"
        );
        assertThat(duplicateBarcode.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateBarcode.getBody()).isNotNull();
        assertThat(duplicateBarcode.getBody().get("success")).isEqualTo(false);
        assertThat(duplicateBarcode.getBody().get("code")).isEqualTo("DUPLICATE_RESOURCE");

        ResponseEntity<Map<String, Object>> blankBarcode1 = createProduct(
                staffToken,
                "NOBAR1-" + suffix.toUpperCase(),
                "   ",
                "Không barcode 1",
                "Khác",
                "gói",
                1000,
                2000,
                5
        );
        assertThat(blankBarcode1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(asMap(blankBarcode1.getBody().get("data")).get("barcode")).isNull();

        ResponseEntity<Map<String, Object>> blankBarcode2 = createProduct(
                staffToken,
                "NOBAR2-" + suffix.toUpperCase(),
                null,
                "Không barcode 2",
                "Khác",
                "gói",
                1000,
                2000,
                5
        );
        assertThat(blankBarcode2.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(asMap(blankBarcode2.getBody().get("data")).get("barcode")).isNull();
    }

    @Test
    void product_staffCannotUpdatePricesOrThreshold_returns403_butCanUpdateBasicFields() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();

        ResponseEntity<Map<String, Object>> created = createProduct(
                adminToken,
                "RBAC-" + suffix.toUpperCase(),
                "893111" + suffix,
                "Sản phẩm RBAC",
                "Đồ uống",
                "chai",
                3500,
                5000,
                20
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long productId = ((Number) asMap(created.getBody().get("data")).get("id")).longValue();

        ResponseEntity<Map<String, Object>> staffChangeSellPrice = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC",
                        "unit", "chai",
                        "sellPrice", 6500
                ),
                staffToken
        );
        assertThat(staffChangeSellPrice.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffChangeSellPrice.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> staffChangeImportPrice = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC",
                        "unit", "chai",
                        "importPrice", 4000
                ),
                staffToken
        );
        assertThat(staffChangeImportPrice.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffChangeImportPrice.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> staffChangeThreshold = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC",
                        "unit", "chai",
                        "minStockThreshold", 50
                ),
                staffToken
        );
        assertThat(staffChangeThreshold.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffChangeThreshold.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> staffChangeSkuWithStaleVersion = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "sku", "RBAC-HACKED-" + suffix.toUpperCase(),
                        "name", "Sản phẩm RBAC",
                        "unit", "chai",
                        "version", 999
                ),
                staffToken
        );
        assertThat(staffChangeSkuWithStaleVersion.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffChangeSkuWithStaleVersion.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> staffUpdateBasicNullPrices = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC đã đổi tên",
                        "unit", "lon",
                        "category", "Giải khát",
                        "barcode", "893222" + suffix,
                        "description", "Cập nhật mô tả bởi nhân viên"
                ),
                staffToken
        );
        assertThat(staffUpdateBasicNullPrices.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> staffUpdatedData = asMap(staffUpdateBasicNullPrices.getBody().get("data"));
        assertThat(staffUpdatedData.get("name")).isEqualTo("Sản phẩm RBAC đã đổi tên");
        assertThat(staffUpdatedData.get("unit")).isEqualTo("lon");
        assertThat(staffUpdatedData.get("category")).isEqualTo("Giải khát");
        assertThat(new BigDecimal(String.valueOf(staffUpdatedData.get("importPrice"))))
                .isEqualByComparingTo("3500.00");
        assertThat(new BigDecimal(String.valueOf(staffUpdatedData.get("sellPrice"))))
                .isEqualByComparingTo("5000.00");
        assertThat(((Number) staffUpdatedData.get("minStockThreshold")).intValue()).isEqualTo(20);

        ResponseEntity<Map<String, Object>> staffUpdateBasicSamePrices = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC tên lần 2",
                        "unit", "lon",
                        "importPrice", 3500,
                        "sellPrice", 5000,
                        "minStockThreshold", 20
                ),
                staffToken
        );
        assertThat(staffUpdateBasicSamePrices.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> adminUpdatePrices = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.PUT,
                Map.of(
                        "name", "Sản phẩm RBAC Admin cập nhật",
                        "unit", "thùng",
                        "importPrice", 78000,
                        "sellPrice", 110000,
                        "minStockThreshold", 15
                ),
                adminToken
        );
        assertThat(adminUpdatePrices.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> adminUpdatedData = asMap(adminUpdatePrices.getBody().get("data"));
        assertThat(new BigDecimal(String.valueOf(adminUpdatedData.get("importPrice"))))
                .isEqualByComparingTo("78000.00");
        assertThat(new BigDecimal(String.valueOf(adminUpdatedData.get("sellPrice"))))
                .isEqualByComparingTo("110000.00");
        assertThat(((Number) adminUpdatedData.get("minStockThreshold")).intValue()).isEqualTo(15);
    }

    @Test
    void product_softDeleteSetsInactiveAndHidesFromDefaultList() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();
        String sku = "SOFT-" + suffix.toUpperCase();

        ResponseEntity<Map<String, Object>> created = createProduct(
                adminToken,
                sku,
                null,
                "Sản phẩm xóa mềm " + suffix,
                "Tạp hóa",
                "gói",
                5000,
                7000,
                10
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long productId = ((Number) asMap(created.getBody().get("data")).get("id")).longValue();

        ResponseEntity<Map<String, Object>> staffDelete = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.DELETE,
                null,
                staffToken
        );
        assertThat(staffDelete.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffDelete.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> adminDelete = exchangeJson(
                "/api/v1/products/" + productId,
                HttpMethod.DELETE,
                null,
                adminToken
        );
        assertThat(adminDelete.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminDelete.getBody().get("success")).isEqualTo(true);

        ResponseEntity<Map<String, Object>> defaultList = getWithToken(
                "/api/v1/products?keyword=" + sku,
                staffToken
        );
        assertThat(defaultList.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<?> defaultItems = (List<?>) asMap(defaultList.getBody().get("data")).get("items");
        assertThat(defaultItems).isEmpty();

        ResponseEntity<Map<String, Object>> includeInactiveList = getWithToken(
                "/api/v1/products?keyword=" + sku + "&includeInactive=true",
                staffToken
        );
        assertThat(includeInactiveList.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<?> allItems = (List<?>) asMap(includeInactiveList.getBody().get("data")).get("items");
        assertThat(allItems).hasSize(1);
        assertThat(asMap(allItems.get(0)).get("isActive")).isEqualTo(false);

        Boolean dbActive = jdbcTemplate.queryForObject(
                "SELECT is_active FROM products WHERE id = ?",
                Boolean.class,
                productId
        );
        assertThat(dbActive).isFalse();
    }

    @Test
    void product_searchWithKeywordAndLowStockFilter_andSafePagination() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String suffix = shortId();

        ResponseEntity<Map<String, Object>> matchingLowStock = createProduct(
                staffToken,
                "AQUA-SEARCH-" + suffix.toUpperCase(),
                null,
                "Nước suối Aquafina Test " + suffix,
                "Đồ uống",
                "chai",
                3500,
                5000,
                30
        );
        assertThat(matchingLowStock.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long matchingId = ((Number) asMap(matchingLowStock.getBody().get("data")).get("id")).longValue();

        ResponseEntity<Map<String, Object>> matchingNotLowStock = createProduct(
                staffToken,
                "AQUA-FULL-" + suffix.toUpperCase(),
                null,
                "Nước suối Aquafina Đủ Tồn " + suffix,
                "Đồ uống",
                "chai",
                3500,
                5000,
                10
        );
        assertThat(matchingNotLowStock.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long fullStockId = ((Number) asMap(matchingNotLowStock.getBody().get("data")).get("id")).longValue();
        jdbcTemplate.update("UPDATE products SET current_stock = 50 WHERE id = ?", fullStockId);

        ResponseEntity<Map<String, Object>> otherProduct = createProduct(
                staffToken,
                "SNACK-" + suffix.toUpperCase(),
                null,
                "Bánh snack khoai tây " + suffix,
                "Đồ ăn vặt",
                "gói",
                6000,
                10000,
                20
        );
        assertThat(otherProduct.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map<String, Object>> searchResponse = getWithToken(
                "/api/v1/products?keyword=aqua&lowStockOnly=true&size=99999&sort=nonExistentField,desc",
                staffToken
        );
        assertThat(searchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> pageData = asMap(searchResponse.getBody().get("data"));
        assertThat(((Number) pageData.get("size")).intValue()).isEqualTo(100);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) pageData.get("items");
        assertThat(items).extracting(item -> ((Number) item.get("id")).longValue())
                .contains(matchingId)
                .doesNotContain(fullStockId);

        ResponseEntity<Map<String, Object>> detailResponse = getWithToken(
                "/api/v1/products/" + matchingId,
                staffToken
        );
        assertThat(detailResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asMap(detailResponse.getBody().get("data")).get("sku"))
                .isEqualTo("AQUA-SEARCH-" + suffix.toUpperCase());

        ResponseEntity<Map<String, Object>> typoSearchResponse = getWithToken(
                "/api/v1/products?keyword=aquafna&category=" + "Đồ uống",
                staffToken
        );
        assertThat(typoSearchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> typoItems = (List<Map<String, Object>>) asMap(typoSearchResponse.getBody().get("data")).get("items");
        assertThat(typoItems).extracting(item -> ((Number) item.get("id")).longValue())
                .contains(matchingId, fullStockId);
    }

    @Test
    void productRepository_lockForUpdateOrdersAscending_andOptimisticLockRejectsStaleVersion() {
        String adminToken = loginAccessToken("admin", "Admin@123");
        String suffix = shortId();

        ResponseEntity<Map<String, Object>> first = createProduct(
                adminToken,
                "LOCK-A-" + suffix.toUpperCase(),
                null,
                "Lock Product A",
                "Đồ uống",
                "chai",
                1000,
                2000,
                5
        );
        ResponseEntity<Map<String, Object>> second = createProduct(
                adminToken,
                "LOCK-B-" + suffix.toUpperCase(),
                null,
                "Lock Product B",
                "Đồ uống",
                "chai",
                1000,
                2000,
                5
        );
        long id1 = ((Number) asMap(first.getBody().get("data")).get("id")).longValue();
        long id2 = ((Number) asMap(second.getBody().get("data")).get("id")).longValue();

        List<Long> lockedIds = transactionTemplate.execute(status ->
                productRepository.findAllByIdInOrderByIdAscForUpdate(List.of(id2, id1))
                        .stream()
                        .map(Product::getId)
                        .toList()
        );
        assertThat(lockedIds).containsExactly(Math.min(id1, id2), Math.max(id1, id2));

        Map<String, Object> updateWithVersion = new HashMap<>();
        updateWithVersion.put("name", "Lock Product A v1");
        updateWithVersion.put("unit", "chai");
        updateWithVersion.put("currentStock", 777);
        updateWithVersion.put("version", 0);

        ResponseEntity<Map<String, Object>> updated = exchangeJson(
                "/api/v1/products/" + id1,
                HttpMethod.PUT,
                updateWithVersion,
                adminToken
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> updatedData = asMap(updated.getBody().get("data"));
        assertThat(((Number) updatedData.get("currentStock")).intValue()).isZero();
        assertThat(((Number) updatedData.get("version")).longValue()).isEqualTo(1L);

        ResponseEntity<Map<String, Object>> staleUpdate = exchangeJson(
                "/api/v1/products/" + id1,
                HttpMethod.PUT,
                Map.of("name", "Stale Update", "unit", "chai", "version", 0),
                adminToken
        );
        assertThat(staleUpdate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(staleUpdate.getBody().get("code")).isEqualTo("INVALID_STATE_TRANSITION");

        ResponseEntity<Map<String, Object>> notFound = getWithToken("/api/v1/products/99999999", adminToken);
        assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFound.getBody().get("code")).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void supplier_crudAndRbac() {
        String staffToken = loginAccessToken("staff", "Staff@123");
        String adminToken = loginAccessToken("admin", "Admin@123");

        Map<String, Object> createPayload = Map.of(
                "code", "  ncc-pepsi-hn  ",
                "name", "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
                "phone", "02838219437",
                "email", "orders@pepsico.vn",
                "address", "88 Đồng Khởi, Quận 1, TP.HCM",
                "taxCode", "0300816663",
                "note", "Giao hàng thứ 2 và thứ 5"
        );

        ResponseEntity<Map<String, Object>> created = exchangeJson(
                "/api/v1/suppliers",
                HttpMethod.POST,
                createPayload,
                staffToken
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> supplierData = asMap(created.getBody().get("data"));
        long supplierId = ((Number) supplierData.get("id")).longValue();
        createdSupplierIds.add(supplierId);

        assertThat(supplierData.get("code")).isEqualTo("NCC-PEPSI-HN");
        assertThat(supplierData.get("isActive")).isEqualTo(true);

        ResponseEntity<Map<String, Object>> listed = getWithToken(
                "/api/v1/suppliers?keyword=pepsi&size=99999&sort=invalidField,desc",
                staffToken
        );
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> listedPage = asMap(listed.getBody().get("data"));
        assertThat(((Number) listedPage.get("size")).intValue()).isEqualTo(100);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> suppliers = (List<Map<String, Object>>) listedPage.get("items");
        assertThat(suppliers).extracting(s -> ((Number) s.get("id")).longValue()).contains(supplierId);

        ResponseEntity<Map<String, Object>> staffUpdate = exchangeJson(
                "/api/v1/suppliers/" + supplierId,
                HttpMethod.PUT,
                Map.of("code", "NCC-PEPSI-HN", "name", "Staff Update"),
                staffToken
        );
        assertThat(staffUpdate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffUpdate.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> staffDelete = exchangeJson(
                "/api/v1/suppliers/" + supplierId,
                HttpMethod.DELETE,
                null,
                staffToken
        );
        assertThat(staffDelete.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(staffDelete.getBody().get("code")).isEqualTo("FORBIDDEN");

        ResponseEntity<Map<String, Object>> adminUpdate = exchangeJson(
                "/api/v1/suppliers/" + supplierId,
                HttpMethod.PUT,
                Map.of(
                        "code", "ncc-pepsi-hn",
                        "name", "Suntory PepsiCo Vietnam (Updated)",
                        "phone", "02838219999",
                        "taxCode", "0300816663"
                ),
                adminToken
        );
        assertThat(adminUpdate.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asMap(adminUpdate.getBody().get("data")).get("name"))
                .isEqualTo("Suntory PepsiCo Vietnam (Updated)");

        ResponseEntity<Map<String, Object>> duplicateCode = exchangeJson(
                "/api/v1/suppliers",
                HttpMethod.POST,
                Map.of("code", "NCC-PEPSI-HN", "name", "Duplicate Supplier"),
                adminToken
        );
        assertThat(duplicateCode.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateCode.getBody().get("code")).isEqualTo("DUPLICATE_RESOURCE");

        ResponseEntity<Map<String, Object>> adminDelete = exchangeJson(
                "/api/v1/suppliers/" + supplierId,
                HttpMethod.DELETE,
                null,
                adminToken
        );
        assertThat(adminDelete.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> listAfterDelete = getWithToken(
                "/api/v1/suppliers?keyword=NCC-PEPSI-HN",
                staffToken
        );
        assertThat(listAfterDelete.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) asMap(listAfterDelete.getBody().get("data")).get("items")).isEmpty();

        Boolean dbActive = jdbcTemplate.queryForObject(
                "SELECT is_active FROM suppliers WHERE id = ?",
                Boolean.class,
                supplierId
        );
        assertThat(dbActive).isFalse();
    }

    private ResponseEntity<Map<String, Object>> createProduct(
            String bearerToken,
            String sku,
            String barcode,
            String name,
            String category,
            String unit,
            int importPrice,
            int sellPrice,
            int minStockThreshold
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("sku", sku);
        payload.put("barcode", barcode);
        payload.put("name", name);
        payload.put("category", category);
        payload.put("unit", unit);
        payload.put("importPrice", importPrice);
        payload.put("sellPrice", sellPrice);
        payload.put("minStockThreshold", minStockThreshold);

        ResponseEntity<Map<String, Object>> response = exchangeJson("/api/v1/products", HttpMethod.POST, payload, bearerToken);
        if (response.getStatusCode() == HttpStatus.CREATED && response.getBody() != null) {
            Map<String, Object> data = asMap(response.getBody().get("data"));
            createdProductIds.add(((Number) data.get("id")).longValue());
        }
        return response;
    }

    private ResponseEntity<Map<String, Object>> postProductRaw(
            String bearerToken,
            String sku,
            String barcode,
            String name
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("sku", sku);
        payload.put("barcode", barcode);
        payload.put("name", name);
        payload.put("unit", "chai");
        payload.put("importPrice", 1000);
        payload.put("sellPrice", 2000);
        payload.put("minStockThreshold", 5);
        return exchangeJson("/api/v1/products", HttpMethod.POST, payload, bearerToken);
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

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
