package com.smartstock.module.ai.entity;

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
import java.util.UUID;

/**
 * JPA entity mapped to {@code ai_stock_alerts} storing batch analytics snapshots,
 * LLM/fallback explanations, caching metadata, and alert handling state.
 */
@Entity
@Table(name = "ai_stock_alerts")
public class AiStockAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "analysis_batch_id", nullable = false)
    private UUID analysisBatchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "current_stock_snapshot", nullable = false)
    private Integer currentStockSnapshot;

    @Column(name = "min_threshold_snapshot", nullable = false)
    private Integer minThresholdSnapshot;

    @Column(name = "sold_last_7d", nullable = false)
    private Integer soldLast7d = 0;

    @Column(name = "sold_last_30d", nullable = false)
    private Integer soldLast30d = 0;

    @Column(name = "avg_daily_sales_7d", nullable = false, precision = 10, scale = 2)
    private BigDecimal avgDailySales7d = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(name = "avg_daily_sales_30d", nullable = false, precision = 10, scale = 2)
    private BigDecimal avgDailySales30d = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(name = "velocity_change_pct", precision = 8, scale = 2)
    private BigDecimal velocityChangePct;

    @Column(name = "estimated_days_left", precision = 8, scale = 1)
    private BigDecimal estimatedDaysLeft;

    @Enumerated(EnumType.STRING)
    @Column(name = "urgency_level", nullable = false, length = 20)
    private UrgencyLevel urgencyLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 40)
    private AlertReasonCode reasonCode;

    @Column(name = "ai_explanation", nullable = false, columnDefinition = "TEXT")
    private String aiExplanation;

    @Column(name = "suggested_reorder_qty", nullable = false)
    private Integer suggestedReorderQty = 0;

    @Column(name = "action_advice", columnDefinition = "TEXT")
    private String actionAdvice;

    @Column(name = "executive_summary", columnDefinition = "TEXT")
    private String executiveSummary;

    @Column(name = "target_cover_days", nullable = false)
    private Integer targetCoverDays = 14;

    @Column(name = "is_fallback", nullable = false)
    private boolean isFallback = false;

    @Column(name = "provider_name", length = 50)
    private String providerName;

    @Column(name = "model_name", length = 100)
    private String modelName;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_status", nullable = false, length = 20)
    private AlertStatus alertStatus = AlertStatus.OPEN;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by")
    private User handledBy;

    @Column(name = "handled_at")
    private OffsetDateTime handledAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected AiStockAlert() {
    }

    public AiStockAlert(
            UUID analysisBatchId,
            Product product,
            int currentStockSnapshot,
            int minThresholdSnapshot,
            int soldLast7d,
            int soldLast30d,
            BigDecimal avgDailySales7d,
            BigDecimal avgDailySales30d,
            BigDecimal velocityChangePct,
            BigDecimal estimatedDaysLeft,
            UrgencyLevel urgencyLevel,
            AlertReasonCode reasonCode,
            String aiExplanation,
            int suggestedReorderQty,
            String actionAdvice,
            String executiveSummary,
            int targetCoverDays,
            boolean isFallback,
            String providerName,
            String modelName,
            User createdBy,
            OffsetDateTime createdAt
    ) {
        this.analysisBatchId = analysisBatchId;
        this.product = product;
        this.currentStockSnapshot = currentStockSnapshot;
        this.minThresholdSnapshot = minThresholdSnapshot;
        this.soldLast7d = soldLast7d;
        this.soldLast30d = soldLast30d;
        this.avgDailySales7d = scale2(avgDailySales7d);
        this.avgDailySales30d = scale2(avgDailySales30d);
        this.velocityChangePct = velocityChangePct != null ? velocityChangePct.setScale(2, RoundingMode.HALF_UP) : null;
        this.estimatedDaysLeft = estimatedDaysLeft != null ? estimatedDaysLeft.setScale(1, RoundingMode.HALF_UP) : null;
        this.urgencyLevel = urgencyLevel;
        this.reasonCode = reasonCode;
        this.aiExplanation = aiExplanation;
        this.suggestedReorderQty = Math.max(0, suggestedReorderQty);
        this.actionAdvice = actionAdvice;
        this.executiveSummary = executiveSummary;
        this.targetCoverDays = targetCoverDays;
        this.isFallback = isFallback;
        this.providerName = providerName;
        this.modelName = modelName;
        this.alertStatus = AlertStatus.OPEN;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (this.alertStatus == null) {
            this.alertStatus = AlertStatus.OPEN;
        }
        if (this.suggestedReorderQty == null || this.suggestedReorderQty < 0) {
            this.suggestedReorderQty = 0;
        }
        if (this.targetCoverDays == null || this.targetCoverDays < 1) {
            this.targetCoverDays = 14;
        }
        this.avgDailySales7d = scale2(this.avgDailySales7d);
        this.avgDailySales30d = scale2(this.avgDailySales30d);
    }

    private static BigDecimal scale2(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    public Long getId() {
        return id;
    }

    public UUID getAnalysisBatchId() {
        return analysisBatchId;
    }

    public Product getProduct() {
        return product;
    }

    public Integer getCurrentStockSnapshot() {
        return currentStockSnapshot;
    }

    public Integer getMinThresholdSnapshot() {
        return minThresholdSnapshot;
    }

    public Integer getSoldLast7d() {
        return soldLast7d;
    }

    public Integer getSoldLast30d() {
        return soldLast30d;
    }

    public BigDecimal getAvgDailySales7d() {
        return avgDailySales7d;
    }

    public BigDecimal getAvgDailySales30d() {
        return avgDailySales30d;
    }

    public BigDecimal getVelocityChangePct() {
        return velocityChangePct;
    }

    public BigDecimal getEstimatedDaysLeft() {
        return estimatedDaysLeft;
    }

    public UrgencyLevel getUrgencyLevel() {
        return urgencyLevel;
    }

    public AlertReasonCode getReasonCode() {
        return reasonCode;
    }

    public String getAiExplanation() {
        return aiExplanation;
    }

    public Integer getSuggestedReorderQty() {
        return suggestedReorderQty;
    }

    public String getActionAdvice() {
        return actionAdvice;
    }

    public String getExecutiveSummary() {
        return executiveSummary;
    }

    public Integer getTargetCoverDays() {
        return targetCoverDays;
    }

    public boolean isFallback() {
        return isFallback;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getModelName() {
        return modelName;
    }

    public AlertStatus getAlertStatus() {
        return alertStatus;
    }

    public void setAlertStatus(AlertStatus alertStatus) {
        this.alertStatus = alertStatus;
    }

    public User getHandledBy() {
        return handledBy;
    }

    public void setHandledBy(User handledBy) {
        this.handledBy = handledBy;
    }

    public OffsetDateTime getHandledAt() {
        return handledAt;
    }

    public void setHandledAt(OffsetDateTime handledAt) {
        this.handledAt = handledAt;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
