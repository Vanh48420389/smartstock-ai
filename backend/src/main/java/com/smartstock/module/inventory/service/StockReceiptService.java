package com.smartstock.module.inventory.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.entity.Supplier;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.catalog.repository.SupplierRepository;
import com.smartstock.module.inventory.dto.CancelDocumentRequest;
import com.smartstock.module.inventory.dto.ReceiptConfirmRequest;
import com.smartstock.module.inventory.dto.ReceiptCreateRequest;
import com.smartstock.module.inventory.dto.ReceiptItemRequest;
import com.smartstock.module.inventory.dto.ReceiptResponse;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockReceipt;
import com.smartstock.module.inventory.entity.StockReceiptItem;
import com.smartstock.module.inventory.repository.StockReceiptRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service handling stock receipt creation, confirmation, RBAC-guarded cancellation, and N+1-free queries.
 */
@Service
public class StockReceiptService {

    private static final String DEFAULT_SORT = "createdAt,desc";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id",
            "receiptCode",
            "receiptDate",
            "status",
            "source",
            "totalAmount",
            "confirmedAt",
            "createdAt",
            "updatedAt"
    );

    private final StockReceiptRepository stockReceiptRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final DocumentCodeGenerator documentCodeGenerator;
    private final InventoryCoreService inventoryCoreService;

    public StockReceiptService(
            StockReceiptRepository stockReceiptRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            DocumentCodeGenerator documentCodeGenerator,
            InventoryCoreService inventoryCoreService
    ) {
        this.stockReceiptRepository = stockReceiptRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.documentCodeGenerator = documentCodeGenerator;
        this.inventoryCoreService = inventoryCoreService;
    }

    @Transactional(readOnly = true)
    public PageResponse<ReceiptResponse> listReceipts(
            String keyword,
            Long supplierId,
            DocumentStatus status,
            ReceiptSource source,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size,
            String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<StockReceipt> spec = buildSearchSpecification(
                InventorySupport.normalizeNullable(keyword),
                supplierId,
                status,
                source,
                fromDate,
                toDate
        );

        Page<StockReceipt> receiptPage = stockReceiptRepository.findAll(spec, pageable);
        List<Long> receiptIds = receiptPage.getContent().stream()
                .map(StockReceipt::getId)
                .toList();

        Map<Long, List<StockReceiptItem>> itemsByReceiptId = receiptIds.isEmpty()
                ? Map.of()
                : stockReceiptRepository.findItemsWithProductByReceiptIds(receiptIds)
                        .stream()
                        .collect(Collectors.groupingBy(item -> item.getReceipt().getId()));

        Page<ReceiptResponse> responsePage = receiptPage.map(receipt ->
                ReceiptResponse.from(receipt, itemsByReceiptId.getOrDefault(receipt.getId(), List.of()))
        );
        return PageResponse.from(responsePage);
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getReceiptById(Long id) {
        StockReceipt receipt = loadDetailedReceiptOrThrow(id);
        return ReceiptResponse.from(receipt);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceiptResponse createReceipt(
            ReceiptCreateRequest request,
            ReceiptSource source,
            Long aiScanLogId,
            UserPrincipal currentUser
    ) {
        User actor = InventorySupport.requireActiveUser(currentUser, userRepository);
        if (request.shouldUpdateProductImportPrice() && currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException(
                    ErrorCode.FORBIDDEN,
                    "Chỉ quản trị viên (ADMIN) mới có quyền cập nhật giá nhập sản phẩm"
            );
        }
        Supplier supplier = findActiveSupplierOrThrow(request.supplierId());
        LocalDate receiptDate = request.receiptDate() != null ? request.receiptDate() : LocalDate.now(ZoneOffset.UTC);
        ReceiptSource resolvedSource = source != null ? source : ReceiptSource.MANUAL;

        List<Long> productIds = request.items().stream()
                .map(ReceiptItemRequest::productId)
                .toList();

        Map<Long, Product> productsById = request.shouldConfirmImmediately()
                ? inventoryCoreService.lockProductsForUpdate(productIds, true)
                : loadActiveProductsById(productIds);

        String receiptCode = documentCodeGenerator.nextReceiptCode(receiptDate);
        StockReceipt receipt = new StockReceipt(
                receiptCode,
                supplier,
                InventorySupport.normalizeNullable(request.invoiceNumber()),
                receiptDate,
                request.shouldConfirmImmediately() ? DocumentStatus.CONFIRMED : DocumentStatus.DRAFT,
                resolvedSource,
                aiScanLogId,
                BigDecimal.ZERO,
                InventorySupport.normalizeNullable(request.note()),
                actor
        );

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<InventoryCoreService.StockDelta> deltas = new ArrayList<>(request.items().size());
        for (int i = 0; i < request.items().size(); i++) {
            ReceiptItemRequest itemReq = request.items().get(i);
            Product product = productsById.get(itemReq.productId());
            BigDecimal unitPrice = InventorySupport.normalizeMoney(itemReq.unitPrice());
            BigDecimal lineTotal = InventorySupport.computeLineTotal(unitPrice, itemReq.quantity());
            totalAmount = totalAmount.add(lineTotal);

            receipt.addItem(new StockReceiptItem(
                    product,
                    itemReq.quantity(),
                    unitPrice,
                    lineTotal,
                    InventorySupport.normalizeNullable(itemReq.rawExtractedName()),
                    InventorySupport.normalizeNullable(itemReq.note())
            ));
            deltas.add(new InventoryCoreService.StockDelta(
                    product.getId(),
                    itemReq.quantity(),
                    unitPrice,
                    "items[" + i + "].quantity"
            ));
        }
        receipt.setTotalAmount(totalAmount);

        if (request.shouldConfirmImmediately()) {
            receipt.setConfirmedBy(actor);
            receipt.setConfirmedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }

        StockReceipt saved = stockReceiptRepository.saveAndFlush(receipt);

        if (request.shouldConfirmImmediately()) {
            inventoryCoreService.applyStockIn(
                    deltas,
                    MovementType.IN_RECEIPT,
                    ReferenceType.STOCK_RECEIPT,
                    saved.getId(),
                    saved.getReceiptCode(),
                    actor,
                    saved.getNote(),
                    request.shouldUpdateProductImportPrice()
            );
        }

        return ReceiptResponse.from(loadDetailedReceiptOrThrow(saved.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceiptResponse confirmReceipt(
            Long id,
            ReceiptConfirmRequest request,
            UserPrincipal currentUser
    ) {
        User actor = InventorySupport.requireActiveUser(currentUser, userRepository);
        boolean updateImportPrice = request != null && request.shouldUpdateProductImportPrice();
        if (updateImportPrice && currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException(
                    ErrorCode.FORBIDDEN,
                    "Chỉ quản trị viên (ADMIN) mới có quyền cập nhật giá nhập sản phẩm"
            );
        }
        StockReceipt receipt = stockReceiptRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy phiếu nhập kho"
                ));

        if (receipt.getStatus() != DocumentStatus.DRAFT) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Chỉ có thể xác nhận phiếu nhập ở trạng thái DRAFT"
            );
        }

        if (!receipt.getSupplier().isActive()) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Nhà cung cấp " + receipt.getSupplier().getCode() + " đã ngừng hoạt động"
            );
        }

        List<StockReceiptItem> items = receipt.getItems();
        if (items.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Phiếu nhập không có mặt hàng để xác nhận"
            );
        }

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<InventoryCoreService.StockDelta> deltas = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            StockReceiptItem item = items.get(i);
            BigDecimal unitPrice = InventorySupport.normalizeMoney(item.getUnitPrice());
            BigDecimal lineTotal = InventorySupport.computeLineTotal(unitPrice, item.getQuantity());
            item.setUnitPrice(unitPrice);
            item.setLineTotal(lineTotal);
            totalAmount = totalAmount.add(lineTotal);

            deltas.add(new InventoryCoreService.StockDelta(
                    item.getProduct().getId(),
                    item.getQuantity(),
                    unitPrice,
                    "items[" + i + "].quantity"
            ));
        }
        receipt.setTotalAmount(totalAmount);

        inventoryCoreService.applyStockIn(
                deltas,
                MovementType.IN_RECEIPT,
                ReferenceType.STOCK_RECEIPT,
                receipt.getId(),
                receipt.getReceiptCode(),
                actor,
                receipt.getNote(),
                updateImportPrice
        );

        receipt.setStatus(DocumentStatus.CONFIRMED);
        receipt.setConfirmedBy(actor);
        receipt.setConfirmedAt(OffsetDateTime.now(ZoneOffset.UTC));
        stockReceiptRepository.saveAndFlush(receipt);

        return ReceiptResponse.from(loadDetailedReceiptOrThrow(receipt.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceiptResponse cancelReceipt(
            Long id,
            CancelDocumentRequest request,
            UserPrincipal currentUser
    ) {
        User actor = InventorySupport.requireActiveUser(currentUser, userRepository);
        StockReceipt receipt = stockReceiptRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy phiếu nhập kho"
                ));

        if (receipt.getStatus() == DocumentStatus.CANCELLED) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Phiếu nhập kho đã bị hủy trước đó"
            );
        }

        String cancelReason = request != null
                ? InventorySupport.normalizeNullable(request.cancelReason())
                : null;

        if (receipt.getStatus() == DocumentStatus.DRAFT) {
            boolean isAdmin = currentUser.getRole() == Role.ADMIN;
            boolean isCreator = receipt.getCreatedBy().getId().equals(actor.getId());
            if (!isAdmin && !isCreator) {
                throw new BusinessException(
                        ErrorCode.FORBIDDEN,
                        "Nhân viên chỉ được hủy phiếu nhập nháp do chính mình tạo"
                );
            }
        } else if (receipt.getStatus() == DocumentStatus.CONFIRMED) {
            if (currentUser.getRole() != Role.ADMIN) {
                throw new BusinessException(
                        ErrorCode.FORBIDDEN,
                        "Chỉ quản trị viên mới có quyền hủy phiếu nhập đã xác nhận"
                );
            }

            List<StockReceiptItem> items = receipt.getItems();
            List<InventoryCoreService.StockDelta> deltas = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                StockReceiptItem item = items.get(i);
                deltas.add(new InventoryCoreService.StockDelta(
                        item.getProduct().getId(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        "items[" + i + "].quantity"
                ));
            }
            String ledgerNote = cancelReason != null
                    ? cancelReason
                    : "Hủy phiếu nhập kho " + receipt.getReceiptCode();
            inventoryCoreService.applyStockOut(
                    deltas,
                    MovementType.CANCEL_RECEIPT,
                    ReferenceType.STOCK_RECEIPT,
                    receipt.getId(),
                    receipt.getReceiptCode(),
                    actor,
                    ledgerNote
            );
        }

        receipt.setStatus(DocumentStatus.CANCELLED);
        receipt.setCancelledBy(actor);
        receipt.setCancelledAt(OffsetDateTime.now(ZoneOffset.UTC));
        receipt.setCancelReason(cancelReason);
        stockReceiptRepository.saveAndFlush(receipt);

        return ReceiptResponse.from(loadDetailedReceiptOrThrow(receipt.getId()));
    }

    private Supplier findActiveSupplierOrThrow(Long supplierId) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhà cung cấp"
                ));
        if (!supplier.isActive()) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Nhà cung cấp " + supplier.getCode() + " đã ngừng hoạt động"
            );
        }
        return supplier;
    }

    private Map<Long, Product> loadActiveProductsById(List<Long> productIds) {
        List<Long> distinctIds = productIds.stream().distinct().sorted().toList();
        List<Product> products = productRepository.findAllById(distinctIds);
        Map<Long, Product> productMap = new LinkedHashMap<>();
        for (Product product : products) {
            productMap.put(product.getId(), product);
        }
        for (Long id : distinctIds) {
            Product product = productMap.get(id);
            if (product == null) {
                throw new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy sản phẩm với ID: " + id
                );
            }
            if (!product.isActive()) {
                throw new BusinessException(
                        ErrorCode.INVALID_STATE_TRANSITION,
                        "Sản phẩm " + product.getSku() + " đã ngừng kinh doanh"
                );
            }
        }
        return productMap;
    }

    private StockReceipt loadDetailedReceiptOrThrow(Long id) {
        return stockReceiptRepository.findDetailedById(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy phiếu nhập kho"
                ));
    }

    private Specification<StockReceipt> buildSearchSpecification(
            String keyword,
            Long supplierId,
            DocumentStatus status,
            ReceiptSource source,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null) {
                String pattern = "%" + InventorySupport.escapeLikePattern(keyword.toLowerCase(Locale.ROOT)) + "%";
                Join<StockReceipt, Supplier> supplierJoin = root.join("supplier", JoinType.INNER);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("receiptCode")), pattern, '!'),
                        cb.like(cb.lower(cb.coalesce(root.get("invoiceNumber"), "")), pattern, '!'),
                        cb.like(cb.lower(supplierJoin.get("name")), pattern, '!')
                ));
            }
            if (supplierId != null) {
                predicates.add(cb.equal(root.get("supplier").get("id"), supplierId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (source != null) {
                predicates.add(cb.equal(root.get("source"), source));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("receiptDate"), fromDate));
            }
            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("receiptDate"), toDate));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
