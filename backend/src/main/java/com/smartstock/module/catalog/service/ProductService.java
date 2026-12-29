package com.smartstock.module.catalog.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.catalog.dto.ProductCreateRequest;
import com.smartstock.module.catalog.dto.ProductResponse;
import com.smartstock.module.catalog.dto.ProductUpdateRequest;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;

/**
 * Service handling product CRUD, soft deletion, PostgreSQL fuzzy search, and strict RBAC field guards.
 */
@Service
public class ProductService {

    private static final int DEFAULT_MIN_STOCK_THRESHOLD = 10;
    private static final String DEFAULT_SORT = "createdAt,desc";
    private static final String DEFAULT_SQL_SORT_COLUMN = "created_at";
    private static final Map<String, String> SORT_COLUMN_MAP = Map.ofEntries(
            Map.entry("id", "id"),
            Map.entry("sku", "sku"),
            Map.entry("name", "name"),
            Map.entry("category", "category"),
            Map.entry("importPrice", "import_price"),
            Map.entry("sellPrice", "sell_price"),
            Map.entry("currentStock", "current_stock"),
            Map.entry("minStockThreshold", "min_stock_threshold"),
            Map.entry("isActive", "is_active"),
            Map.entry("createdAt", "created_at"),
            Map.entry("updatedAt", "updated_at")
    );
    private static final Set<String> ALLOWED_SORT_FIELDS = SORT_COLUMN_MAP.keySet();

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> listProducts(
            String keyword,
            String category,
            boolean lowStockOnly,
            boolean includeInactive,
            int page,
            int size,
            String sort
    ) {
        Pageable safePageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Pageable nativePageable = CatalogSupport.toNativePageable(safePageable, SORT_COLUMN_MAP, DEFAULT_SQL_SORT_COLUMN);

        Page<ProductResponse> products = productRepository.searchProducts(
                CatalogSupport.normalizeNullable(keyword),
                CatalogSupport.normalizeNullable(category),
                lowStockOnly,
                includeInactive,
                nativePageable
        ).map(ProductResponse::from);
        return PageResponse.from(products);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long id) {
        return ProductResponse.from(findProductOrThrow(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductResponse createProduct(ProductCreateRequest request) {
        String normalizedSku = CatalogSupport.normalizeUpperCode(request.sku());
        String normalizedBarcode = CatalogSupport.normalizeNullable(request.barcode());

        if (productRepository.existsBySkuIgnoreCase(normalizedSku)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã SKU sản phẩm đã tồn tại");
        }
        if (normalizedBarcode != null && productRepository.existsByBarcode(normalizedBarcode)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã vạch (barcode) sản phẩm đã tồn tại");
        }

        int minThreshold = request.minStockThreshold() != null
                ? request.minStockThreshold()
                : DEFAULT_MIN_STOCK_THRESHOLD;

        Product product = new Product(
                normalizedSku,
                normalizedBarcode,
                request.name().trim(),
                CatalogSupport.normalizeNullable(request.category()),
                request.unit().trim(),
                normalizeMoney(request.importPrice()),
                normalizeMoney(request.sellPrice()),
                minThreshold,
                CatalogSupport.normalizeNullable(request.description())
        );

        Product saved = productRepository.save(product);
        return ProductResponse.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductResponse updateProduct(UserPrincipal currentUser, Long id, ProductUpdateRequest request) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực hoặc phiên đăng nhập đã hết hạn");
        }

        Product product = findProductOrThrow(id);

        boolean isAdmin = currentUser.getRole() == Role.ADMIN;
        if (!isAdmin) {
            enforceStaffUpdateRestrictions(product, request);
        }

        if (request.version() != null && !request.version().equals(product.getVersion())) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Dữ liệu sản phẩm đã được cập nhật bởi người dùng khác, vui lòng tải lại"
            );
        }

        if (isAdmin) {
            applyAdminRestrictedUpdates(product, id, request);
        }

        String normalizedBarcode = CatalogSupport.normalizeNullable(request.barcode());
        if (normalizedBarcode != null && productRepository.existsByBarcodeAndIdNot(normalizedBarcode, id)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã vạch (barcode) sản phẩm đã tồn tại");
        }

        product.setBarcode(normalizedBarcode);
        product.setName(request.name().trim());
        product.setCategory(CatalogSupport.normalizeNullable(request.category()));
        product.setUnit(request.unit().trim());
        product.setDescription(CatalogSupport.normalizeNullable(request.description()));

        Product saved = productRepository.saveAndFlush(product);
        return ProductResponse.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void softDeleteProduct(UserPrincipal currentUser, Long id) {
        CatalogSupport.requireAdmin(currentUser);
        Product product = findProductOrThrow(id);
        product.setIsActive(Boolean.FALSE);
        productRepository.save(product);
    }

    private void enforceStaffUpdateRestrictions(Product product, ProductUpdateRequest request) {
        String requestedSku = CatalogSupport.normalizeNullable(request.sku());
        if (requestedSku != null && !CatalogSupport.normalizeUpperCode(requestedSku).equals(product.getSku())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Nhân viên không có quyền thay đổi mã SKU sản phẩm");
        }
        if (request.importPrice() != null && request.importPrice().compareTo(product.getImportPrice()) != 0) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Nhân viên không có quyền thay đổi giá nhập sản phẩm");
        }
        if (request.sellPrice() != null && request.sellPrice().compareTo(product.getSellPrice()) != 0) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Nhân viên không có quyền thay đổi giá bán sản phẩm");
        }
        if (request.minStockThreshold() != null && !request.minStockThreshold().equals(product.getMinStockThreshold())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Nhân viên không có quyền thay đổi ngưỡng tồn tối thiểu");
        }
    }

    private void applyAdminRestrictedUpdates(Product product, Long productId, ProductUpdateRequest request) {
        String requestedSku = CatalogSupport.normalizeNullable(request.sku());
        if (requestedSku != null) {
            String normalizedSku = CatalogSupport.normalizeUpperCode(requestedSku);
            if (!normalizedSku.equals(product.getSku()) && productRepository.existsBySkuIgnoreCaseAndIdNot(normalizedSku, productId)) {
                throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Mã SKU sản phẩm đã tồn tại");
            }
            product.setSku(normalizedSku);
        }
        if (request.importPrice() != null) {
            product.setImportPrice(normalizeMoney(request.importPrice()));
        }
        if (request.sellPrice() != null) {
            product.setSellPrice(normalizeMoney(request.sellPrice()));
        }
        if (request.minStockThreshold() != null) {
            product.setMinStockThreshold(request.minStockThreshold());
        }
    }

    private Product findProductOrThrow(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy sản phẩm"
                ));
    }

    private BigDecimal normalizeMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
