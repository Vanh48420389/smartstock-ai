package com.smartstock.module.ai.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.ai.dto.AlertStatusUpdateResponse;
import com.smartstock.module.ai.dto.LowStockAiInput.LowStockProductMetrics;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse.AlertItemResponse;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse.AlertMetrics;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse.SummaryCounts;
import com.smartstock.module.ai.entity.AiStockAlert;
import com.smartstock.module.ai.entity.AlertReasonCode;
import com.smartstock.module.ai.entity.AlertStatus;
import com.smartstock.module.ai.entity.UrgencyLevel;
import com.smartstock.module.ai.repository.AiStockAlertRepository;
import com.smartstock.module.ai.repository.SalesVelocityQueryRepository;
import com.smartstock.module.ai.repository.SalesVelocityQueryRepository.SalesVelocityRow;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Isolates short database transactions for AI low-stock alert analytics reads, caching checks,
 * batch persistence, and status updates so DB connections are never held during LLM HTTP calls.
 */
@Service
public class AiStockAlertTxService {

    public static final Duration CACHE_TTL = Duration.ofHours(6);
    public static final Duration FORCE_REFRESH_COOLDOWN = Duration.ofMinutes(5);
    private static final BigDecimal DAYS_23 = BigDecimal.valueOf(23);
    private static final int MAX_PROVIDER_LENGTH = 50;
    private static final int MAX_MODEL_LENGTH = 100;

    private final AiStockAlertRepository aiStockAlertRepository;
    private final SalesVelocityQueryRepository salesVelocityQueryRepository;
    private final LowStockAnalyticsService lowStockAnalyticsService;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public AiStockAlertTxService(
            AiStockAlertRepository aiStockAlertRepository,
            SalesVelocityQueryRepository salesVelocityQueryRepository,
            LowStockAnalyticsService lowStockAnalyticsService,
            ProductRepository productRepository,
            UserRepository userRepository
    ) {
        this.aiStockAlertRepository = aiStockAlertRepository;
        this.salesVelocityQueryRepository = salesVelocityQueryRepository;
        this.lowStockAnalyticsService = lowStockAnalyticsService;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    public record ResolvedAlertDraft(
            LowStockProductMetrics metrics,
            UrgencyLevel urgencyLevel,
            AlertReasonCode reasonCode,
            String explanation,
            int suggestedReorderQty,
            String actionAdvice,
            boolean isFallback,
            String providerName,
            String modelName
    ) {
    }

    @Transactional(readOnly = true)
    public Optional<StockAlertAnalysisResponse> checkCacheOrRateLimit(int targetCoverDays, boolean forceRefresh) {
        Optional<AiStockAlert> latestOpt = aiStockAlertRepository.findTopByOrderByCreatedAtDescIdDesc();
        if (latestOpt.isEmpty()) {
            return Optional.empty();
        }
        AiStockAlert latest = latestOpt.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Duration age = Duration.between(latest.getCreatedAt(), now);
        boolean withinCooldown = age.isNegative() || age.compareTo(FORCE_REFRESH_COOLDOWN) < 0;

        if (forceRefresh) {
            if (withinCooldown) {
                long remainingSeconds = age.isNegative()
                        ? FORCE_REFRESH_COOLDOWN.toSeconds()
                        : Math.max(1L, FORCE_REFRESH_COOLDOWN.minus(age).toSeconds());
                throw new BusinessException(
                        ErrorCode.AI_RATE_LIMITED,
                        "Vui lòng đợi khoảng " + remainingSeconds + " giây trước khi yêu cầu AI phân tích lại."
                );
            }
            return Optional.empty();
        }

        boolean withinCacheTtl = age.isNegative() || age.compareTo(CACHE_TTL) < 0;
        if (withinCacheTtl && Objects.equals(latest.getTargetCoverDays(), targetCoverDays)) {
            List<AiStockAlert> batchRows = aiStockAlertRepository.findByAnalysisBatchIdOrderByIdAsc(
                    latest.getAnalysisBatchId()
            );
            return Optional.of(toBatchResponse(batchRows, batchRows, true));
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public StockAlertAnalysisResponse getLatestBatch(AlertStatus statusFilter) {
        Optional<AiStockAlert> latestOpt = aiStockAlertRepository.findTopByOrderByCreatedAtDescIdDesc();
        if (latestOpt.isEmpty()) {
            return new StockAlertAnalysisResponse(
                    null,
                    null,
                    14,
                    true,
                    false,
                    null,
                    null,
                    "Chưa có dữ liệu phân tích cảnh báo tồn kho. Nhấn 'Phân tích AI' để bắt đầu.",
                    SummaryCounts.empty(),
                    List.of()
            );
        }
        List<AiStockAlert> allBatchRows = aiStockAlertRepository.findByAnalysisBatchIdOrderByIdAsc(
                latestOpt.get().getAnalysisBatchId()
        );
        List<AiStockAlert> visibleRows = statusFilter == null
                ? allBatchRows
                : allBatchRows.stream()
                        .filter(row -> row.getAlertStatus() == statusFilter)
                        .toList();
        return toBatchResponse(allBatchRows, visibleRows, true);
    }

    @Transactional(readOnly = true)
    public List<LowStockProductMetrics> computeLowStockCandidates(int targetCoverDays, int maxItems) {
        List<SalesVelocityRow> velocityRows = salesVelocityQueryRepository.findAllActiveProductVelocities();
        return lowStockAnalyticsService.selectCandidates(velocityRows, targetCoverDays, maxItems);
    }

    @Transactional(rollbackFor = Exception.class)
    public StockAlertAnalysisResponse persistBatch(
            int targetCoverDays,
            String executiveSummary,
            List<ResolvedAlertDraft> drafts,
            Long createdByUserId
    ) {
        User actor = requireActiveUser(createdByUserId);
        List<Long> productIds = drafts.stream()
                .map(draft -> draft.metrics().productId())
                .toList();
        Map<Long, Product> productsById = productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        UUID batchId = UUID.randomUUID();
        OffsetDateTime analyzedAt = OffsetDateTime.now(ZoneOffset.UTC);
        List<AiStockAlert> entities = new ArrayList<>(drafts.size());

        for (ResolvedAlertDraft draft : drafts) {
            LowStockProductMetrics m = draft.metrics();
            Product product = productsById.get(m.productId());
            if (product == null) {
                continue;
            }
            AiStockAlert alert = new AiStockAlert(
                    batchId,
                    product,
                    m.currentStock(),
                    m.minStockThreshold(),
                    m.soldLast7d(),
                    m.soldLast30d(),
                    m.avgDaily7d(),
                    m.avgDaily30d(),
                    m.velocityChangePct(),
                    m.estimatedDaysLeft(),
                    draft.urgencyLevel(),
                    draft.reasonCode(),
                    draft.explanation(),
                    Math.max(0, draft.suggestedReorderQty()),
                    draft.actionAdvice(),
                    executiveSummary,
                    targetCoverDays,
                    draft.isFallback(),
                    truncate(draft.providerName(), MAX_PROVIDER_LENGTH),
                    truncate(draft.modelName(), MAX_MODEL_LENGTH),
                    actor,
                    analyzedAt
            );
            entities.add(alert);
        }

        List<AiStockAlert> saved = aiStockAlertRepository.saveAllAndFlush(entities);
        if (saved.isEmpty()) {
            return new StockAlertAnalysisResponse(
                    null,
                    analyzedAt,
                    targetCoverDays,
                    false,
                    false,
                    null,
                    null,
                    executiveSummary,
                    SummaryCounts.empty(),
                    List.of()
            );
        }
        return toBatchResponse(saved, saved, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public AlertStatusUpdateResponse updateAlertStatus(
            Long alertId,
            AlertStatus newStatus,
            UserPrincipal currentUser
    ) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người dùng");
        }
        AiStockAlert alert = aiStockAlertRepository.findDetailedById(alertId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy cảnh báo tồn kho"
                ));
        User actor = requireActiveUser(currentUser.getId());
        OffsetDateTime handledAt = OffsetDateTime.now(ZoneOffset.UTC);

        alert.setAlertStatus(newStatus);
        alert.setHandledBy(actor);
        alert.setHandledAt(handledAt);
        AiStockAlert saved = aiStockAlertRepository.saveAndFlush(alert);

        return new AlertStatusUpdateResponse(
                saved.getId(),
                saved.getAlertStatus(),
                actor.getFullName(),
                saved.getHandledAt()
        );
    }

    private User requireActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Tài khoản người dùng không hợp lệ hoặc đã bị khóa"
                ));
    }

    private StockAlertAnalysisResponse toBatchResponse(
            List<AiStockAlert> allBatchRows,
            List<AiStockAlert> visibleRows,
            boolean fromCache
    ) {
        AiStockAlert anchor = allBatchRows.stream()
                .filter(row -> !row.isFallback())
                .findFirst()
                .orElse(allBatchRows.get(0));
        boolean allFallback = allBatchRows.stream().allMatch(AiStockAlert::isFallback);

        int critical = 0;
        int high = 0;
        int medium = 0;
        List<AlertItemResponse> items = new ArrayList<>(visibleRows.size());
        for (AiStockAlert row : visibleRows) {
            switch (row.getUrgencyLevel()) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
            }
            items.add(toItemResponse(row));
        }

        return new StockAlertAnalysisResponse(
                anchor.getAnalysisBatchId(),
                anchor.getCreatedAt(),
                anchor.getTargetCoverDays(),
                fromCache,
                allFallback,
                anchor.getProviderName(),
                anchor.getModelName(),
                anchor.getExecutiveSummary(),
                new SummaryCounts(critical, high, medium),
                items
        );
    }

    private AlertItemResponse toItemResponse(AiStockAlert row) {
        Product product = row.getProduct();
        int sold7d = row.getSoldLast7d() != null ? row.getSoldLast7d() : 0;
        int sold30d = row.getSoldLast30d() != null ? row.getSoldLast30d() : 0;
        int soldPrev23d = Math.max(0, sold30d - sold7d);
        BigDecimal avgDailyPrev23d = BigDecimal.valueOf(soldPrev23d)
                .divide(DAYS_23, 2, RoundingMode.HALF_UP);

        AlertMetrics metrics = new AlertMetrics(
                sold7d,
                sold30d,
                row.getAvgDailySales7d(),
                avgDailyPrev23d,
                row.getAvgDailySales30d(),
                row.getVelocityChangePct(),
                row.getEstimatedDaysLeft()
        );

        return new AlertItemResponse(
                row.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getUnit(),
                row.getCurrentStockSnapshot(),
                row.getMinThresholdSnapshot(),
                metrics,
                row.getUrgencyLevel(),
                row.getReasonCode(),
                row.getAiExplanation(),
                row.getSuggestedReorderQty(),
                row.getActionAdvice(),
                row.getAlertStatus()
        );
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
