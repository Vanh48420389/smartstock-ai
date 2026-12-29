package com.smartstock.module.inventory.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.inventory.dto.StockMovementResponse;
import com.smartstock.module.inventory.entity.MovementType;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Read-only query service for the append-only {@code stock_movements} ledger.
 */
@Service
public class StockMovementService {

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

    public StockMovementService(StockMovementRepository stockMovementRepository) {
        this.stockMovementRepository = stockMovementRepository;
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
