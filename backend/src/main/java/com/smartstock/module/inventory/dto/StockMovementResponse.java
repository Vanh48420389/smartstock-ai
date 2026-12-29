package com.smartstock.module.inventory.dto;

import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockMovement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;

/**
 * Immutable ledger response DTO for {@code stock_movements}.
 */
public record StockMovementResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        MovementType movementType,
        Integer quantityChange,
        Integer stockBefore,
        Integer stockAfter,
        BigDecimal unitPrice,
        ReferenceType referenceType,
        Long referenceId,
        String referenceCode,
        String note,
        String createdBy,
        OffsetDateTime createdAt
) {
    public static StockMovementResponse from(StockMovement movement) {
        Product product = movement.getProduct();
        return new StockMovementResponse(
                movement.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                movement.getMovementType(),
                movement.getQuantityChange(),
                movement.getStockBefore(),
                movement.getStockAfter(),
                scaleMoney(movement.getUnitPrice()),
                movement.getReferenceType(),
                movement.getReferenceId(),
                movement.getReferenceCode(),
                movement.getNote(),
                movement.getCreatedBy() != null ? movement.getCreatedBy().getFullName() : null,
                movement.getCreatedAt()
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
