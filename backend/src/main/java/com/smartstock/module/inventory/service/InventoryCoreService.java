package com.smartstock.module.inventory.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.exception.InsufficientStockException;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockMovement;
import com.smartstock.module.inventory.repository.StockMovementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Core ACID inventory mutation engine enforcing 3-layer zero-negative-stock protection,
 * deadlock-free ascending pessimistic locks, and the append-only {@code stock_movements} ledger.
 */
@Service
public class InventoryCoreService {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public InventoryCoreService(
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository
    ) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    /**
     * Acquires {@code PESSIMISTIC_WRITE} locks on all distinct products ordered by {@code id ASC}.
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<Long, Product> lockProductsForUpdate(Collection<Long> productIds, boolean requireActive) {
        if (productIds == null || productIds.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Danh sách sản phẩm không được để trống");
        }
        List<Long> sortedDistinctIds = productIds.stream()
                .distinct()
                .sorted()
                .toList();

        List<Product> lockedProducts = productRepository.findAllByIdInOrderByIdAscForUpdate(sortedDistinctIds);
        Map<Long, Product> productMap = new LinkedHashMap<>();
        for (Product product : lockedProducts) {
            productMap.put(product.getId(), product);
        }

        for (Long expectedId : sortedDistinctIds) {
            Product product = productMap.get(expectedId);
            if (product == null) {
                throw new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy sản phẩm với ID: " + expectedId
                );
            }
            if (requireActive && !product.isActive()) {
                throw new BusinessException(
                        ErrorCode.INVALID_STATE_TRANSITION,
                        "Sản phẩm " + product.getSku() + " đã ngừng kinh doanh"
                );
            }
        }
        return productMap;
    }

    /**
     * Aggregates duplicate product lines and verifies all locked products have sufficient stock
     * before mutating any row.
     */
    public void validateSufficientStock(List<StockDelta> deltas, Map<Long, Product> lockedProducts) {
        Map<Long, Integer> aggregatedByProduct = new TreeMap<>();
        Map<Long, String> firstFieldByProduct = new LinkedHashMap<>();

        for (int i = 0; i < deltas.size(); i++) {
            StockDelta delta = deltas.get(i);
            aggregatedByProduct.merge(delta.productId(), delta.quantity(), Math::addExact);
            firstFieldByProduct.putIfAbsent(
                    delta.productId(),
                    delta.field() != null ? delta.field() : "items[" + i + "].quantity"
            );
        }

        List<InsufficientStockException.StockShortfall> shortfalls = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : aggregatedByProduct.entrySet()) {
            Long productId = entry.getKey();
            int requestedQuantity = entry.getValue();
            Product product = lockedProducts.get(productId);
            if (product == null) {
                throw new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy sản phẩm với ID: " + productId
                );
            }
            int availableStock = product.getCurrentStock() != null ? product.getCurrentStock() : 0;
            if (availableStock < requestedQuantity) {
                shortfalls.add(new InsufficientStockException.StockShortfall(
                        firstFieldByProduct.getOrDefault(productId, "items"),
                        product.getId(),
                        product.getSku(),
                        availableStock,
                        requestedQuantity
                ));
            }
        }

        if (!shortfalls.isEmpty()) {
            throw new InsufficientStockException(shortfalls);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void applyStockIn(
            List<StockDelta> deltas,
            MovementType movementType,
            ReferenceType refType,
            Long refId,
            String refCode,
            User actor,
            String note,
            boolean updateImportPrice
    ) {
        validateDeltasAndActor(deltas, actor);
        boolean requireActive = requiresActiveProduct(movementType);
        List<Long> productIds = deltas.stream().map(StockDelta::productId).toList();
        Map<Long, Product> lockedProducts = lockProductsForUpdate(productIds, requireActive);

        List<StockMovement> movements = new ArrayList<>(deltas.size());
        for (StockDelta delta : deltas) {
            Product product = lockedProducts.get(delta.productId());
            int stockBefore = product.getCurrentStock() != null ? product.getCurrentStock() : 0;
            int quantityChange = delta.quantity();
            int stockAfter = Math.addExact(stockBefore, quantityChange);
            BigDecimal unitPrice = InventorySupport.normalizeMoney(delta.unitPrice());

            product.setCurrentStock(stockAfter);
            if (updateImportPrice) {
                product.setImportPrice(unitPrice);
            }

            movements.add(new StockMovement(
                    product,
                    movementType,
                    quantityChange,
                    stockBefore,
                    stockAfter,
                    unitPrice,
                    refType,
                    refId,
                    refCode,
                    note,
                    actor
            ));
        }

        productRepository.saveAll(lockedProducts.values());
        stockMovementRepository.saveAll(movements);
    }

    @Transactional(rollbackFor = Exception.class)
    public void applyStockOut(
            List<StockDelta> deltas,
            MovementType movementType,
            ReferenceType refType,
            Long refId,
            String refCode,
            User actor,
            String note
    ) {
        validateDeltasAndActor(deltas, actor);
        boolean requireActive = requiresActiveProduct(movementType);
        List<Long> productIds = deltas.stream().map(StockDelta::productId).toList();
        Map<Long, Product> lockedProducts = lockProductsForUpdate(productIds, requireActive);

        validateSufficientStock(deltas, lockedProducts);

        List<StockMovement> movements = new ArrayList<>(deltas.size());
        for (StockDelta delta : deltas) {
            Product product = lockedProducts.get(delta.productId());
            int stockBefore = product.getCurrentStock() != null ? product.getCurrentStock() : 0;
            int quantityChange = -delta.quantity();
            int stockAfter = stockBefore + quantityChange;
            BigDecimal unitPrice = InventorySupport.normalizeMoney(delta.unitPrice());

            product.setCurrentStock(stockAfter);
            movements.add(new StockMovement(
                    product,
                    movementType,
                    quantityChange,
                    stockBefore,
                    stockAfter,
                    unitPrice,
                    refType,
                    refId,
                    refCode,
                    note,
                    actor
            ));
        }

        productRepository.saveAll(lockedProducts.values());
        stockMovementRepository.saveAll(movements);
    }

    private void validateDeltasAndActor(List<StockDelta> deltas, User actor) {
        if (actor == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người thao tác kho");
        }
        if (deltas == null || deltas.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Danh sách mặt hàng biến động không được để trống");
        }
        for (StockDelta delta : deltas) {
            if (delta == null || delta.productId() == null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Sản phẩm biến động không hợp lệ");
            }
            if (delta.quantity() <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Số lượng biến động phải lớn hơn 0");
            }
            if (delta.unitPrice() != null && delta.unitPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Đơn giá không được âm");
            }
        }
    }

    private boolean requiresActiveProduct(MovementType movementType) {
        return movementType != MovementType.CANCEL_RECEIPT && movementType != MovementType.CANCEL_ISSUE;
    }

    /**
     * One stock line delta to apply atomically against a locked {@link Product}.
     */
    public record StockDelta(
            Long productId,
            int quantity,
            BigDecimal unitPrice,
            String field
    ) {
        public StockDelta(Long productId, int quantity, BigDecimal unitPrice) {
            this(productId, quantity, unitPrice, "items");
        }
    }
}
