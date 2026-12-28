package com.smartstock.module.ai.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartstock.module.auth.entity.User;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * JPA entity mapped to {@code ai_scan_logs} for Vision AI invoice extraction audit and HITL drafts.
 */
@Entity
@Table(name = "ai_scan_logs")
public class AiScanLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Column(name = "image_storage_path", nullable = false, length = 500)
    private String imageStoragePath;

    @Column(name = "image_mime_type", nullable = false, length = 50)
    private String imageMimeType;

    @Column(name = "image_size_bytes", nullable = false)
    private Long imageSizeBytes;

    @Column(name = "provider_name", nullable = false, length = 50)
    private String providerName;

    @Column(name = "model_name", nullable = false, length = 100)
    private String modelName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiScanStatus status = AiScanStatus.PROCESSING;

    @Column(name = "raw_ai_response", columnDefinition = "TEXT")
    private String rawAiResponse;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "extracted_json", columnDefinition = "jsonb")
    private JsonNode extractedJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "matched_preview_json", columnDefinition = "jsonb")
    private JsonNode matchedPreviewJson;

    @Column(name = "overall_confidence", precision = 5, scale = 4)
    private BigDecimal overallConfidence;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "linked_receipt_id")
    private Long linkedReceiptId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected AiScanLog() {
    }

    public AiScanLog(
            String originalFileName,
            String imageStoragePath,
            String imageMimeType,
            Long imageSizeBytes,
            String providerName,
            String modelName,
            User createdBy
    ) {
        this.originalFileName = originalFileName;
        this.imageStoragePath = imageStoragePath;
        this.imageMimeType = imageMimeType;
        this.imageSizeBytes = imageSizeBytes;
        this.providerName = providerName;
        this.modelName = modelName;
        this.status = AiScanStatus.PROCESSING;
        this.createdBy = createdBy;
    }

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
        if (this.status == null) {
            this.status = AiScanStatus.PROCESSING;
        }
        this.overallConfidence = normalizeConfidence(this.overallConfidence);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
        this.overallConfidence = normalizeConfidence(this.overallConfidence);
    }

    private static BigDecimal normalizeConfidence(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal scaled = value.setScale(4, RoundingMode.HALF_UP);
        if (scaled.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        if (scaled.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
        }
        return scaled;
    }

    public Long getId() {
        return id;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public String getImageStoragePath() {
        return imageStoragePath;
    }

    public String getImageMimeType() {
        return imageMimeType;
    }

    public Long getImageSizeBytes() {
        return imageSizeBytes;
    }

    public String getProviderName() {
        return providerName;
    }

    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public AiScanStatus getStatus() {
        return status;
    }

    public void setStatus(AiScanStatus status) {
        this.status = status;
    }

    public String getRawAiResponse() {
        return rawAiResponse;
    }

    public void setRawAiResponse(String rawAiResponse) {
        this.rawAiResponse = rawAiResponse;
    }

    public JsonNode getExtractedJson() {
        return extractedJson;
    }

    public void setExtractedJson(JsonNode extractedJson) {
        this.extractedJson = extractedJson;
    }

    public JsonNode getMatchedPreviewJson() {
        return matchedPreviewJson;
    }

    public void setMatchedPreviewJson(JsonNode matchedPreviewJson) {
        this.matchedPreviewJson = matchedPreviewJson;
    }

    public BigDecimal getOverallConfidence() {
        return overallConfidence;
    }

    public void setOverallConfidence(BigDecimal overallConfidence) {
        this.overallConfidence = normalizeConfidence(overallConfidence);
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public void setPromptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public void setCompletionTokens(Integer completionTokens) {
        this.completionTokens = completionTokens;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Long getLinkedReceiptId() {
        return linkedReceiptId;
    }

    public void setLinkedReceiptId(Long linkedReceiptId) {
        this.linkedReceiptId = linkedReceiptId;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
