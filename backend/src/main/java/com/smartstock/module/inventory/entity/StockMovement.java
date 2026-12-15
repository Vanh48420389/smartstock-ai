package com.smartstock.module.inventory.entity;

import com.smartstock.module.auth.entity.User;
import com.smartstock.module.catalog.entity.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Append-only immutable JPA entity mapped to {@code stock_movements}.
 */
@Entity
@Table(name = "stock_movements")
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 30, updatable = false)
    private MovementType movementType;

    @Column(name = "quantity_change", nullable = false, updatable = false)
    private Integer quantityChange;

    @Column(name = "stock_before", nullable = false, updatable = false)
    private Integer stockBefore;

    @Column(name = "stock_after", nullable = false, updatable = false)
    private Integer stockAfter;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal unitPrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", nullable = false, length = 30, updatable = false)
    private ReferenceType referenceType;

    @Column(name = "reference_id", updatable = false)
    private Long referenceId;

    @Column(name = "reference_code", length = 50, updatable = false)
    private String referenceCode;

    @Column(name = "note", columnDefinition = "TEXT", updatable = false)
    private String note;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected StockMovement() {
    }

    public StockMovement(
            Product product,
            MovementType movementType,
            Integer quantityChange,
            Integer stockBefore,
            Integer stockAfter,
            BigDecimal unitPrice,
            ReferenceType referenceType,
            Long referenceId,
            String referenceCode,
            String note,
            User createdBy
    ) {
        this.product = product;
        this.movementType = movementType;
        this.quantityChange = quantityChange;
        this.stockBefore = stockBefore;
        this.stockAfter = stockAfter;
        this.unitPrice = (unitPrice != null ? unitPrice : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.referenceCode = referenceCode;
        this.note = note;
        this.createdBy = createdBy;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        this.unitPrice = (this.unitPrice != null ? this.unitPrice : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public MovementType getMovementType() {
        return movementType;
    }

    public Integer getQuantityChange() {
        return quantityChange;
    }

    public Integer getStockBefore() {
        return stockBefore;
    }

    public Integer getStockAfter() {
        return stockAfter;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public ReferenceType getReferenceType() {
        return referenceType;
    }

    public Long getReferenceId() {
        return referenceId;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public String getNote() {
        return note;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
