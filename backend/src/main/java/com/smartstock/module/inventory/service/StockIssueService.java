package com.smartstock.module.inventory.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.inventory.dto.CancelDocumentRequest;
import com.smartstock.module.inventory.dto.IssueCreateRequest;
import com.smartstock.module.inventory.dto.IssueItemRequest;
import com.smartstock.module.inventory.dto.IssueResponse;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.IssueType;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockIssue;
import com.smartstock.module.inventory.entity.StockIssueItem;
import com.smartstock.module.inventory.repository.StockIssueRepository;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service handling outbound stock issues with 3-layer zero-negative-stock protection and ADMIN-only cancellation.
 */
@Service
public class StockIssueService {

    private static final String DEFAULT_SORT = "createdAt,desc";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id",
            "issueCode",
            "issueType",
            "issueDate",
            "status",
            "totalAmount",
            "confirmedAt",
            "createdAt",
            "updatedAt"
    );

    private final StockIssueRepository stockIssueRepository;
    private final UserRepository userRepository;
    private final DocumentCodeGenerator documentCodeGenerator;
    private final InventoryCoreService inventoryCoreService;

    public StockIssueService(
            StockIssueRepository stockIssueRepository,
            UserRepository userRepository,
            DocumentCodeGenerator documentCodeGenerator,
            InventoryCoreService inventoryCoreService
    ) {
        this.stockIssueRepository = stockIssueRepository;
        this.userRepository = userRepository;
        this.documentCodeGenerator = documentCodeGenerator;
        this.inventoryCoreService = inventoryCoreService;
    }

    @Transactional(readOnly = true)
    public PageResponse<IssueResponse> listIssues(
            String keyword,
            IssueType issueType,
            DocumentStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size,
            String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<StockIssue> spec = buildSearchSpecification(
                InventorySupport.normalizeNullable(keyword),
                issueType,
                status,
                fromDate,
                toDate
        );

        Page<StockIssue> issuePage = stockIssueRepository.findAll(spec, pageable);
        List<Long> issueIds = issuePage.getContent().stream()
                .map(StockIssue::getId)
                .toList();

        Map<Long, List<StockIssueItem>> itemsByIssueId = issueIds.isEmpty()
                ? Map.of()
                : stockIssueRepository.findItemsWithProductByIssueIds(issueIds)
                        .stream()
                        .collect(Collectors.groupingBy(item -> item.getIssue().getId()));

        Page<IssueResponse> responsePage = issuePage.map(issue ->
                IssueResponse.from(issue, itemsByIssueId.getOrDefault(issue.getId(), List.of()))
        );
        return PageResponse.from(responsePage);
    }

    @Transactional(readOnly = true)
    public IssueResponse getIssueById(Long id) {
        StockIssue issue = loadDetailedIssueOrThrow(id);
        return IssueResponse.from(issue);
    }

    @Transactional(rollbackFor = Exception.class)
    public IssueResponse createIssue(IssueCreateRequest request, UserPrincipal currentUser) {
        User actor = InventorySupport.requireActiveUser(currentUser, userRepository);
        IssueType issueType = request.issueType() != null ? request.issueType() : IssueType.SALE;
        LocalDate issueDate = request.issueDate() != null ? request.issueDate() : LocalDate.now(ZoneOffset.UTC);

        // Lock products in ascending id order FIRST before generating codes or persisting issue rows
        List<Long> productIds = request.items().stream()
                .map(IssueItemRequest::productId)
                .toList();
        Map<Long, Product> lockedProducts = inventoryCoreService.lockProductsForUpdate(productIds, true);

        List<InventoryCoreService.StockDelta> precheckDeltas = new ArrayList<>(request.items().size());
        for (int i = 0; i < request.items().size(); i++) {
            IssueItemRequest itemReq = request.items().get(i);
            Product product = lockedProducts.get(itemReq.productId());
            BigDecimal unitPrice = itemReq.unitPrice() != null
                    ? InventorySupport.normalizeMoney(itemReq.unitPrice())
                    : InventorySupport.normalizeMoney(product.getSellPrice());
            precheckDeltas.add(new InventoryCoreService.StockDelta(
                    product.getId(),
                    itemReq.quantity(),
                    unitPrice,
                    "items[" + i + "].quantity"
            ));
        }

        // Aggregate duplicate productId lines & fail early with 409 INSUFFICIENT_STOCK before sequence allocation
        inventoryCoreService.validateSufficientStock(precheckDeltas, lockedProducts);

        String issueCode = documentCodeGenerator.nextIssueCode(issueDate);
        String normalizedNote = InventorySupport.normalizeNullable(request.note());
        StockIssue issue = new StockIssue(
                issueCode,
                issueType,
                InventorySupport.normalizeNullable(request.customerName()),
                InventorySupport.normalizeNullable(request.customerPhone()),
                issueDate,
                DocumentStatus.CONFIRMED,
                BigDecimal.ZERO,
                normalizedNote,
                actor
        );
        issue.setConfirmedBy(actor);
        issue.setConfirmedAt(OffsetDateTime.now(ZoneOffset.UTC));

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (int i = 0; i < request.items().size(); i++) {
            IssueItemRequest itemReq = request.items().get(i);
            Product product = lockedProducts.get(itemReq.productId());
            BigDecimal unitPrice = precheckDeltas.get(i).unitPrice();
            BigDecimal lineTotal = InventorySupport.computeLineTotal(unitPrice, itemReq.quantity());
            totalAmount = totalAmount.add(lineTotal);

            issue.addItem(new StockIssueItem(
                    product,
                    itemReq.quantity(),
                    unitPrice,
                    lineTotal,
                    InventorySupport.normalizeNullable(itemReq.note())
            ));
        }
        issue.setTotalAmount(totalAmount);

        StockIssue saved = stockIssueRepository.saveAndFlush(issue);

        inventoryCoreService.applyStockOut(
                precheckDeltas,
                MovementType.OUT_ISSUE,
                ReferenceType.STOCK_ISSUE,
                saved.getId(),
                saved.getIssueCode(),
                actor,
                normalizedNote
        );

        return IssueResponse.from(loadDetailedIssueOrThrow(saved.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public IssueResponse cancelIssue(Long id, CancelDocumentRequest request, UserPrincipal currentUser) {
        InventorySupport.requireAdmin(currentUser);
        User actor = InventorySupport.requireActiveUser(currentUser, userRepository);

        StockIssue issue = stockIssueRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy phiếu xuất kho"
                ));

        if (issue.getStatus() != DocumentStatus.CONFIRMED) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Chỉ có thể hủy phiếu xuất đang ở trạng thái CONFIRMED"
            );
        }

        String cancelReason = request != null
                ? InventorySupport.normalizeNullable(request.cancelReason())
                : null;
        String ledgerNote = cancelReason != null
                ? cancelReason
                : "Hủy phiếu xuất kho " + issue.getIssueCode();

        List<StockIssueItem> items = issue.getItems();
        List<InventoryCoreService.StockDelta> deltas = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            StockIssueItem item = items.get(i);
            deltas.add(new InventoryCoreService.StockDelta(
                    item.getProduct().getId(),
                    item.getQuantity(),
                    item.getUnitPrice(),
                    "items[" + i + "].quantity"
            ));
        }

        inventoryCoreService.applyStockIn(
                deltas,
                MovementType.CANCEL_ISSUE,
                ReferenceType.STOCK_ISSUE,
                issue.getId(),
                issue.getIssueCode(),
                actor,
                ledgerNote,
                false
        );

        issue.setStatus(DocumentStatus.CANCELLED);
        issue.setCancelledBy(actor);
        issue.setCancelledAt(OffsetDateTime.now(ZoneOffset.UTC));
        issue.setCancelReason(cancelReason);
        stockIssueRepository.saveAndFlush(issue);

        return IssueResponse.from(loadDetailedIssueOrThrow(issue.getId()));
    }

    private StockIssue loadDetailedIssueOrThrow(Long id) {
        return stockIssueRepository.findDetailedById(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy phiếu xuất kho"
                ));
    }

    private Specification<StockIssue> buildSearchSpecification(
            String keyword,
            IssueType issueType,
            DocumentStatus status,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null) {
                String pattern = "%" + InventorySupport.escapeLikePattern(keyword.toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("issueCode")), pattern, '!'),
                        cb.like(cb.lower(cb.coalesce(root.get("customerName"), "")), pattern, '!'),
                        cb.like(cb.lower(cb.coalesce(root.get("customerPhone"), "")), pattern, '!')
                ));
            }
            if (issueType != null) {
                predicates.add(cb.equal(root.get("issueType"), issueType));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("issueDate"), fromDate));
            }
            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("issueDate"), toDate));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
