package com.smartstock.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.FileValidator.ValidatedImage;
import com.smartstock.module.ai.client.AiCallResult;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.entity.AiScanLog;
import com.smartstock.module.ai.entity.AiScanStatus;
import com.smartstock.module.ai.repository.AiScanLogRepository;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Isolates short database transactions for {@link AiScanLog} lifecycle writes and metadata reads
 * so HikariCP connections are never held open during external AI calls or file storage I/O.
 */
@Service
public class AiScanLogTxService {

    private static final int MAX_PROVIDER_LENGTH = 50;
    private static final int MAX_MODEL_LENGTH = 100;

    private final AiScanLogRepository aiScanLogRepository;
    private final UserRepository userRepository;

    public AiScanLogTxService(
            AiScanLogRepository aiScanLogRepository,
            UserRepository userRepository
    ) {
        this.aiScanLogRepository = aiScanLogRepository;
        this.userRepository = userRepository;
    }

    public record AuthorizedImageRef(String storagePath, String mimeType) {
    }

    @Transactional(rollbackFor = Exception.class)
    public AiScanLog createProcessingLog(
            ValidatedImage image,
            String storagePath,
            String providerName,
            String modelName,
            Long createdByUserId
    ) {
        User actor = userRepository.findById(createdByUserId)
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Tài khoản người dùng không hợp lệ hoặc đã bị khóa"
                ));
        AiScanLog log = new AiScanLog(
                image.originalFileName(),
                storagePath,
                image.mimeType(),
                image.sizeBytes(),
                truncate(providerName, MAX_PROVIDER_LENGTH, "UNKNOWN"),
                truncate(modelName, MAX_MODEL_LENGTH, "unknown"),
                actor
        );
        return aiScanLogRepository.saveAndFlush(log);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markFailedProviderError(
            Long scanLogId,
            String errorMessage,
            String providerName,
            String modelName,
            Integer latencyMs
    ) {
        AiScanLog log = findOrThrow(scanLogId);
        log.setStatus(AiScanStatus.FAILED);
        log.setErrorMessage(errorMessage);
        if (providerName != null && !providerName.isBlank()) {
            log.setProviderName(truncate(providerName, MAX_PROVIDER_LENGTH, log.getProviderName()));
        }
        if (modelName != null && !modelName.isBlank()) {
            log.setModelName(truncate(modelName, MAX_MODEL_LENGTH, log.getModelName()));
        }
        log.setLatencyMs(latencyMs);
        aiScanLogRepository.saveAndFlush(log);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markFailedInvalidDocument(
            Long scanLogId,
            AiCallResult<ExtractedInvoiceSchema> aiResult,
            String rejectionReason,
            JsonNode extractedJson,
            BigDecimal overallConfidence
    ) {
        AiScanLog log = findOrThrow(scanLogId);
        log.setStatus(AiScanStatus.FAILED);
        applyAiMetadata(log, aiResult);
        log.setExtractedJson(extractedJson);
        log.setOverallConfidence(overallConfidence);
        log.setErrorMessage(rejectionReason);
        aiScanLogRepository.saveAndFlush(log);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markExtracted(
            Long scanLogId,
            AiCallResult<ExtractedInvoiceSchema> aiResult,
            JsonNode extractedJson,
            JsonNode matchedPreviewJson,
            BigDecimal overallConfidence
    ) {
        AiScanLog log = findOrThrow(scanLogId);
        log.setStatus(AiScanStatus.EXTRACTED);
        applyAiMetadata(log, aiResult);
        log.setExtractedJson(extractedJson);
        log.setMatchedPreviewJson(matchedPreviewJson);
        log.setOverallConfidence(overallConfidence);
        log.setErrorMessage(null);
        aiScanLogRepository.saveAndFlush(log);
    }

    @Transactional(readOnly = true)
    public AuthorizedImageRef getAuthorizedImageRef(Long scanLogId, UserPrincipal currentUser) {
        AiScanLog log = findDetailedOrThrow(scanLogId);
        assertCanAccess(log, currentUser);
        return new AuthorizedImageRef(log.getImageStoragePath(), log.getImageMimeType());
    }

    private void applyAiMetadata(AiScanLog log, AiCallResult<ExtractedInvoiceSchema> aiResult) {
        log.setProviderName(truncate(aiResult.providerName(), MAX_PROVIDER_LENGTH, log.getProviderName()));
        log.setModelName(truncate(aiResult.modelName(), MAX_MODEL_LENGTH, log.getModelName()));
        log.setRawAiResponse(aiResult.rawResponse());
        log.setPromptTokens(aiResult.promptTokens());
        log.setCompletionTokens(aiResult.completionTokens());
        log.setLatencyMs(aiResult.latencyMs());
    }

    private AiScanLog findOrThrow(Long scanLogId) {
        return aiScanLogRepository.findById(scanLogId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhật ký quét hóa đơn"
                ));
    }

    private AiScanLog findDetailedOrThrow(Long scanLogId) {
        return aiScanLogRepository.findDetailedById(scanLogId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhật ký quét hóa đơn"
                ));
    }

    static void assertCanAccess(AiScanLog log, UserPrincipal currentUser) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người dùng");
        }
        boolean isAdmin = currentUser.getRole() == Role.ADMIN;
        boolean isOwner = log.getCreatedBy() != null && log.getCreatedBy().getId().equals(currentUser.getId());
        if (!isAdmin && !isOwner) {
            throw new BusinessException(
                    ErrorCode.FORBIDDEN,
                    "Bạn không có quyền truy cập bản quét hóa đơn này"
            );
        }
    }

    private static String truncate(String value, int maxLen, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
