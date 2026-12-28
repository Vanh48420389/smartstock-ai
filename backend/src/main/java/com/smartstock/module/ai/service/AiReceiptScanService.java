package com.smartstock.module.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.AiInvalidDocumentException;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.storage.FileStorageService;
import com.smartstock.common.util.FileValidator;
import com.smartstock.common.util.FileValidator.ValidatedImage;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.ai.client.AiCallResult;
import com.smartstock.module.ai.client.AiProperties;
import com.smartstock.module.ai.client.AiProviderClient;
import com.smartstock.module.ai.dto.AiReceiptConfirmRequest;
import com.smartstock.module.ai.dto.AiReceiptConfirmRequest.AiReceiptConfirmItemRequest;
import com.smartstock.module.ai.dto.AiScanLogSummaryResponse;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse;
import com.smartstock.module.ai.entity.AiScanLog;
import com.smartstock.module.ai.entity.AiScanStatus;
import com.smartstock.module.ai.repository.AiScanLogRepository;
import com.smartstock.module.ai.service.AiScanLogTxService.AuthorizedImageRef;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.inventory.dto.ReceiptCreateRequest;
import com.smartstock.module.inventory.dto.ReceiptItemRequest;
import com.smartstock.module.inventory.dto.ReceiptResponse;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.service.StockReceiptService;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Orchestrates AI Vision receipt scanning (non-transactional around external I/O),
 * HITL preview retrieval, image download, RBAC-scoped log listing, confirm, and reject flows.
 */
@Service
public class AiReceiptScanService {

    private static final Logger log = LoggerFactory.getLogger(AiReceiptScanService.class);
    private static final String DEFAULT_REJECTION_REASON =
            "Ảnh tải lên không phải hóa đơn nhập hàng hoặc quá mờ không thể đọc chữ. Vui lòng chụp lại rõ nét hơn.";
    private static final String DEFAULT_LOG_SORT = "createdAt,desc";
    private static final Set<String> ALLOWED_LOG_SORT_FIELDS = Set.of(
            "id",
            "status",
            "overallConfidence",
            "latencyMs",
            "createdAt",
            "updatedAt"
    );

    private final AiProviderClient aiProviderClient;
    private final AiProperties aiProperties;
    private final FileStorageService fileStorageService;
    private final AiScanLogTxService aiScanLogTxService;
    private final ReceiptMatchingService receiptMatchingService;
    private final AiScanLogRepository aiScanLogRepository;
    private final StockReceiptService stockReceiptService;
    private final ObjectMapper objectMapper;

    public AiReceiptScanService(
            AiProviderClient aiProviderClient,
            AiProperties aiProperties,
            FileStorageService fileStorageService,
            AiScanLogTxService aiScanLogTxService,
            ReceiptMatchingService receiptMatchingService,
            AiScanLogRepository aiScanLogRepository,
            StockReceiptService stockReceiptService,
            ObjectMapper objectMapper
    ) {
        this.aiProviderClient = aiProviderClient;
        this.aiProperties = aiProperties;
        this.fileStorageService = fileStorageService;
        this.aiScanLogTxService = aiScanLogTxService;
        this.receiptMatchingService = receiptMatchingService;
        this.aiScanLogRepository = aiScanLogRepository;
        this.stockReceiptService = stockReceiptService;
        this.objectMapper = objectMapper;
    }

    public record ScanImagePayload(byte[] bytes, String mimeType) {
    }

    /**
     * Deliberately non-transactional so database connections are released before external storage and AI calls.
     */
    public ReceiptScanPreviewResponse scanInvoice(
            MultipartFile file,
            String note,
            UserPrincipal currentUser
    ) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người dùng");
        }

        ValidatedImage validated = FileValidator.validateInvoiceImage(file);
        String storagePath = fileStorageService.store(validated.bytes(), validated.extension());
        String initialProvider = aiProperties.provider();
        String initialModel = resolveConfiguredModel(initialProvider);

        AiScanLog processingLog;
        try {
            processingLog = aiScanLogTxService.createProcessingLog(
                    validated,
                    storagePath,
                    initialProvider,
                    initialModel,
                    currentUser.getId()
            );
        } catch (RuntimeException ex) {
            fileStorageService.deleteIfExists(storagePath);
            throw ex;
        }

        Long scanLogId = processingLog.getId();
        String normalizedNote = normalizeNullable(note);
        long callStartNanos = System.nanoTime();

        AiCallResult<ExtractedInvoiceSchema> aiResult;
        try {
            aiResult = aiProviderClient.extractInvoiceFromImage(
                    validated.bytes(),
                    validated.mimeType(),
                    normalizedNote
            );
            if (aiResult == null || aiResult.parsed() == null) {
                throw new BusinessException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Dịch vụ AI không trả về dữ liệu trích xuất hợp lệ"
                );
            }
        } catch (RuntimeException ex) {
            int elapsedMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - callStartNanos) / 1_000_000L);
            String sanitizedFallback = "Không thể kết nối dịch vụ AI để trích xuất hóa đơn";
            if (ex instanceof BusinessException be) {
                String errorMsg = (be.getMessage() != null && !be.getMessage().isBlank())
                        ? be.getMessage()
                        : sanitizedFallback;
                aiScanLogTxService.markFailedProviderError(scanLogId, errorMsg, initialProvider, initialModel, elapsedMs);
                if (be.getErrorCode() == ErrorCode.AI_PROVIDER_ERROR
                        || be.getErrorCode() == ErrorCode.AI_RATE_LIMITED) {
                    throw be;
                }
                throw new BusinessException(ErrorCode.AI_PROVIDER_ERROR, sanitizedFallback, be);
            }
            aiScanLogTxService.markFailedProviderError(scanLogId, sanitizedFallback, initialProvider, initialModel, elapsedMs);
            log.warn("Unexpected AI provider failure on scanLogId={}: {}", scanLogId, ex.getClass().getSimpleName());
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    sanitizedFallback,
                    ex
            );
        }

        try {
            ExtractedInvoiceSchema extracted = aiResult.parsed();
            JsonNode extractedJson = objectMapper.valueToTree(extracted);
            BigDecimal confidence = ReceiptMatchingService.normalizeConfidence(extracted.overallConfidence());

            if (!Boolean.TRUE.equals(extracted.isValidInvoice())
                    || extracted.items() == null
                    || extracted.items().isEmpty()) {
                String rejectionReason = normalizeNullable(extracted.rejectionReason());
                if (rejectionReason == null) {
                    rejectionReason = DEFAULT_REJECTION_REASON;
                }
                aiScanLogTxService.markFailedInvalidDocument(
                        scanLogId,
                        aiResult,
                        rejectionReason,
                        extractedJson,
                        confidence
                );
                throw new AiInvalidDocumentException(scanLogId, AiScanStatus.FAILED.name(), rejectionReason);
            }

            ReceiptScanPreviewResponse preview = receiptMatchingService.buildPreview(
                    scanLogId,
                    aiResult.providerName(),
                    aiResult.modelName(),
                    aiResult.latencyMs(),
                    extracted
            );
            JsonNode matchedPreviewJson = objectMapper.valueToTree(preview);
            aiScanLogTxService.markExtracted(
                    scanLogId,
                    aiResult,
                    extractedJson,
                    matchedPreviewJson,
                    confidence
            );

            return preview;
        } catch (AiInvalidDocumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            int elapsedMs = aiResult.latencyMs() > 0
                    ? aiResult.latencyMs()
                    : (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - callStartNanos) / 1_000_000L);
            String sanitizedFallback = "Lỗi xử lý dữ liệu hóa đơn sau khi trích xuất từ AI";
            if (ex instanceof BusinessException be) {
                String errorMsg = (be.getMessage() != null && !be.getMessage().isBlank())
                        ? be.getMessage()
                        : sanitizedFallback;
                aiScanLogTxService.markFailedProviderError(
                        scanLogId, errorMsg, aiResult.providerName(), aiResult.modelName(), elapsedMs);
                throw be;
            }
            log.warn("Post-AI processing failure on scanLogId={}: {}", scanLogId, ex.getClass().getSimpleName());
            aiScanLogTxService.markFailedProviderError(
                    scanLogId, sanitizedFallback, aiResult.providerName(), aiResult.modelName(), elapsedMs);
            throw new BusinessException(ErrorCode.AI_PROVIDER_ERROR, sanitizedFallback, ex);
        }
    }

    @Transactional(readOnly = true)
    public ReceiptScanPreviewResponse getScanPreview(Long scanLogId, UserPrincipal currentUser) {
        AiScanLog scanLog = aiScanLogRepository.findDetailedById(scanLogId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhật ký quét hóa đơn"
                ));
        AiScanLogTxService.assertCanAccess(scanLog, currentUser);

        if (scanLog.getMatchedPreviewJson() == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Bản quét chưa có dữ liệu trích xuất hợp lệ để xem trước"
            );
        }

        try {
            ReceiptScanPreviewResponse stored = objectMapper.treeToValue(
                    scanLog.getMatchedPreviewJson(),
                    ReceiptScanPreviewResponse.class
            );
            return stored.withStatus(scanLog.getStatus());
        } catch (JsonProcessingException ex) {
            throw new BusinessException(
                    ErrorCode.AI_PROVIDER_ERROR,
                    "Không thể đọc dữ liệu bản nháp đã lưu của lần quét",
                    ex
            );
        }
    }

    public ScanImagePayload getScanImage(Long scanLogId, UserPrincipal currentUser) {
        AuthorizedImageRef imageRef = aiScanLogTxService.getAuthorizedImageRef(scanLogId, currentUser);
        byte[] bytes = fileStorageService.load(imageRef.storagePath());
        return new ScanImagePayload(bytes, imageRef.mimeType());
    }

    @Transactional(rollbackFor = Exception.class)
    public ReceiptResponse confirmScan(
            Long scanLogId,
            AiReceiptConfirmRequest request,
            UserPrincipal currentUser
    ) {
        AiScanLog scanLog = aiScanLogRepository.findByIdForUpdate(scanLogId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhật ký quét hóa đơn"
                ));
        AiScanLogTxService.assertCanAccess(scanLog, currentUser);

        if (scanLog.getStatus() != AiScanStatus.EXTRACTED) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Chỉ có thể xác nhận bản quét AI ở trạng thái EXTRACTED"
            );
        }

        boolean confirmImmediately = !Boolean.TRUE.equals(request.saveAsDraft());
        List<ReceiptItemRequest> receiptItems = request.items().stream()
                .map(this::toReceiptItemRequest)
                .toList();

        ReceiptCreateRequest receiptRequest = new ReceiptCreateRequest(
                request.supplierId(),
                request.invoiceNumber(),
                request.receiptDate(),
                confirmImmediately,
                request.updateProductImportPrice(),
                request.note(),
                receiptItems
        );

        ReceiptResponse created = stockReceiptService.createReceipt(
                receiptRequest,
                ReceiptSource.AI_SCAN,
                scanLogId,
                currentUser
        );

        scanLog.setStatus(AiScanStatus.CONFIRMED);
        scanLog.setLinkedReceiptId(created.id());
        aiScanLogRepository.saveAndFlush(scanLog);
        return created;
    }

    @Transactional(rollbackFor = Exception.class)
    public AiScanLogSummaryResponse rejectScan(
            Long scanLogId,
            String reason,
            UserPrincipal currentUser
    ) {
        AiScanLog scanLog = aiScanLogRepository.findByIdForUpdate(scanLogId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhật ký quét hóa đơn"
                ));
        AiScanLogTxService.assertCanAccess(scanLog, currentUser);

        if (scanLog.getStatus() != AiScanStatus.EXTRACTED) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Chỉ có thể hủy bỏ bản quét AI ở trạng thái EXTRACTED"
            );
        }

        scanLog.setStatus(AiScanStatus.REJECTED);
        String normalizedReason = normalizeNullable(reason);
        if (normalizedReason != null) {
            scanLog.setErrorMessage(normalizedReason);
        }
        AiScanLog saved = aiScanLogRepository.saveAndFlush(scanLog);
        return AiScanLogSummaryResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<AiScanLogSummaryResponse> listScanLogs(
            AiScanStatus status,
            int page,
            int size,
            String sort,
            UserPrincipal currentUser
    ) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người dùng");
        }
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_LOG_SORT_FIELDS, DEFAULT_LOG_SORT);
        boolean isAdmin = currentUser.getRole() == Role.ADMIN;
        Long currentUserId = currentUser.getId();

        Specification<AiScanLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!isAdmin) {
                predicates.add(cb.equal(root.get("createdBy").get("id"), currentUserId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<AiScanLogSummaryResponse> mapped = aiScanLogRepository.findAll(spec, pageable)
                .map(AiScanLogSummaryResponse::from);
        return PageResponse.from(mapped);
    }

    private ReceiptItemRequest toReceiptItemRequest(AiReceiptConfirmItemRequest item) {
        return new ReceiptItemRequest(
                item.productId(),
                item.quantity(),
                item.unitPrice(),
                item.rawExtractedName(),
                item.note()
        );
    }

    private String resolveConfiguredModel(String provider) {
        if ("GEMINI".equals(provider)) {
            return aiProperties.gemini().model();
        }
        if ("OPENROUTER".equals(provider)) {
            return aiProperties.openrouter().model();
        }
        return "unknown";
    }

    private static String normalizeNullable(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
