package com.smartstock.module.inventory.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.inventory.dto.StockAdjustmentRequest;
import com.smartstock.module.inventory.dto.StockMovementResponse;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockMovement;
import com.smartstock.module.inventory.repository.StockMovementRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Query and ADMIN manual adjustment service for the append-only {@code stock_movements} ledger.
 */
@Service
public class StockMovementService {

    private static final DateTimeFormatter ADJ_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final String DEFAULT_SORT = "createdAt,desc";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id",
            "movementType",
            "quantityChange",
            "stockBefore",
            "stockAfter",
            "unitPrice",
            "referenceType",
            "referenceCode",
            "createdAt"
    );

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public StockMovementService(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository,
            UserRepository userRepository
    ) {
        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public StockMovementResponse adjustStock(StockAdjustmentRequest request, UserPrincipal currentUser) {
        InventorySupport.requireAdmin(currentUser);
        User adminUser = InventorySupport.requireActiveUser(currentUser, userRepository);

        List<Product> locked = productRepository.findAllByIdInOrderByIdAscForUpdate(List.of(request.productId()));
        if (locked.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.RESOURCE_NOT_FOUND,
                    "Không tìm thấy sản phẩm với ID: " + request.productId()
            );
        }
        Product product = locked.get(0);
        if (!product.isActive()) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Sản phẩm " + product.getSku() + " đã ngừng kinh doanh"
            );
        }

        int stockBefore = product.getCurrentStock() != null ? product.getCurrentStock() : 0;
        int actualStock = request.actualStock();
        int diff = actualStock - stockBefore;
        if (diff == 0) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Tồn kho thực tế khớp tồn hệ thống, không cần điều chỉnh"
            );
        }

        MovementType movementType = diff > 0 ? MovementType.ADJUSTMENT_IN : MovementType.ADJUSTMENT_OUT;
        String datePart = LocalDate.now(ZoneOffset.UTC).format(ADJ_DATE_FORMAT);
        String shortSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String referenceCode = "ADJ-" + datePart + "-" + product.getId() + "-" + shortSuffix;

        product.setCurrentStock(actualStock);
        productRepository.save(product);

        StockMovement movement = new StockMovement(
                product,
                movementType,
                diff,
                stockBefore,
                actualStock,
                InventorySupport.normalizeMoney(product.getImportPrice()),
                ReferenceType.MANUAL_ADJUSTMENT,
                null,
                referenceCode,
                request.note().trim(),
                adminUser
        );
        StockMovement saved = stockMovementRepository.save(movement);
        return StockMovementResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<StockMovementResponse> listMovements(
            Long productId,
            MovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size,
            String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<StockMovement> spec = buildSearchSpecification(productId, movementType, fromDate, toDate);
        Page<StockMovementResponse> responsePage = stockMovementRepository.findAll(spec, pageable)
                .map(StockMovementResponse::from);
        return PageResponse.from(responsePage);
    }

    private Specification<StockMovement> buildSearchSpecification(
            Long productId,
            MovementType movementType,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (productId != null) {
                predicates.add(cb.equal(root.get("product").get("id"), productId));
            }
            if (movementType != null) {
                predicates.add(cb.equal(root.get("movementType"), movementType));
            }
            if (fromDate != null) {
                OffsetDateTime startOfDay = fromDate.atStartOfDay().atOffset(ZoneOffset.UTC);
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), startOfDay));
            }
            if (toDate != null) {
                OffsetDateTime nextDayStart = toDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);
                predicates.add(cb.lessThan(root.get("createdAt"), nextDayStart));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
