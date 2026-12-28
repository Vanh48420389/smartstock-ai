package com.smartstock.module.ai.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.ai.client.AiCallResult;
import com.smartstock.module.ai.client.AiProviderClient;
import com.smartstock.module.ai.dto.AlertStatusUpdateResponse;
import com.smartstock.module.ai.dto.AnalyzeStockAlertsRequest;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiInput.LowStockProductMetrics;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema.LowStockAiAlertItem;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse.SummaryCounts;
import com.smartstock.module.ai.entity.AlertReasonCode;
import com.smartstock.module.ai.entity.AlertStatus;
import com.smartstock.module.ai.entity.UrgencyLevel;
import com.smartstock.module.ai.service.AiStockAlertTxService.ResolvedAlertDraft;
import com.smartstock.module.ai.service.RuleBasedAlertFallback.FallbackAlertDraft;
import com.smartstock.module.ai.service.RuleBasedAlertFallback.FallbackAnalysisResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Orchestrates AI Feature 2 low-stock alert analysis:
 * cache/rate-limit check -> deterministic velocity computation -> non-transactional LLM call
 * with hallucination stripping & omission backfill -> graceful rule-based fallback -> batch persistence.
 */
@Service
public class AiStockAlertService {

    private static final Logger log = LoggerFactory.getLogger(AiStockAlertService.class);
    private static final String HEALTHY_EXECUTIVE_SUMMARY =
            "Tồn kho hiện tại ổn định, chưa có mặt hàng nào dưới ngưỡng tối thiểu hoặc có nguy cơ hết hàng trong 7 ngày tới.";
    private static final int MAX_EXPLANATION_LENGTH = 500;
    private static final int MAX_ACTION_LENGTH = 250;

    private static final Comparator<ResolvedAlertDraft> ALERT_DISPLAY_COMPARATOR = (a, b) -> {
        int urgencyCmp = Integer.compare(urgencyRank(a.urgencyLevel()), urgencyRank(b.urgencyLevel()));
        if (urgencyCmp != 0) {
            return urgencyCmp;
        }
        return LowStockAnalyticsService.CANDIDATE_PRIORITY_COMPARATOR.compare(a.metrics(), b.metrics());
    };

    private final AiProviderClient aiProviderClient;
    private final LowStockAnalyticsService lowStockAnalyticsService;
    private final RuleBasedAlertFallback ruleBasedAlertFallback;
    private final AiStockAlertTxService aiStockAlertTxService;

    public AiStockAlertService(
            AiProviderClient aiProviderClient,
            LowStockAnalyticsService lowStockAnalyticsService,
            RuleBasedAlertFallback ruleBasedAlertFallback,
            AiStockAlertTxService aiStockAlertTxService
    ) {
        this.aiProviderClient = aiProviderClient;
        this.lowStockAnalyticsService = lowStockAnalyticsService;
        this.ruleBasedAlertFallback = ruleBasedAlertFallback;
        this.aiStockAlertTxService = aiStockAlertTxService;
    }

    public StockAlertAnalysisResponse getLatestAlerts(AlertStatus status) {
        return aiStockAlertTxService.getLatestBatch(status);
    }

    /**
     * Deliberately non-transactional so database connections are released before calling {@link AiProviderClient}.
     */
    public StockAlertAnalysisResponse analyzeStockAlerts(
            AnalyzeStockAlertsRequest rawRequest,
            UserPrincipal currentUser
    ) {
        if (currentUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực người dùng");
        }

        AnalyzeStockAlertsRequest request = rawRequest != null ? rawRequest : AnalyzeStockAlertsRequest.defaults();
        int targetCoverDays = lowStockAnalyticsService.clampTargetCoverDays(request.targetCoverDays());
        int maxItems = lowStockAnalyticsService.clampMaxItems(request.maxItems());
        boolean forceRefresh = request.isForceRefresh();

        Optional<StockAlertAnalysisResponse> cached = aiStockAlertTxService.checkCacheOrRateLimit(
                targetCoverDays,
                forceRefresh
        );
        if (cached.isPresent()) {
            return cached.get();
        }

        List<LowStockProductMetrics> candidates = aiStockAlertTxService.computeLowStockCandidates(
                targetCoverDays,
                maxItems
        );
        if (candidates.isEmpty()) {
            return new StockAlertAnalysisResponse(
                    null,
                    OffsetDateTime.now(ZoneOffset.UTC),
                    targetCoverDays,
                    false,
                    false,
                    null,
                    null,
                    HEALTHY_EXECUTIVE_SUMMARY,
                    SummaryCounts.empty(),
                    List.of()
            );
        }

        LowStockAiInput aiInput = new LowStockAiInput(LocalDate.now(ZoneOffset.UTC), targetCoverDays, candidates);
        ResolvedBatch resolved = callLlmWithGuardAndFallback(aiInput, candidates);

        return aiStockAlertTxService.persistBatch(
                targetCoverDays,
                resolved.executiveSummary(),
                resolved.drafts(),
                currentUser.getId()
        );
    }

    public AlertStatusUpdateResponse updateAlertStatus(
            Long alertId,
            AlertStatus alertStatus,
            UserPrincipal currentUser
    ) {
        return aiStockAlertTxService.updateAlertStatus(alertId, alertStatus, currentUser);
    }

    private record ResolvedBatch(String executiveSummary, List<ResolvedAlertDraft> drafts) {
    }

    private ResolvedBatch callLlmWithGuardAndFallback(
            LowStockAiInput aiInput,
            List<LowStockProductMetrics> candidates
    ) {
        AiCallResult<LowStockAiOutputSchema> aiResult;
        try {
            aiResult = aiProviderClient.analyzeLowStock(aiInput);
            if (aiResult == null || aiResult.parsed() == null || aiResult.parsed().alerts() == null) {
                throw new BusinessException(
                        ErrorCode.AI_PROVIDER_ERROR,
                        "Dịch vụ AI trả về phản hồi cảnh báo tồn kho rỗng"
                );
            }
        } catch (RuntimeException ex) {
            log.warn("AI low-stock analysis failed ({}); degrading to rule-based fallback: {}",
                    ex.getClass().getSimpleName(), ex.getMessage());
            return buildFullFallbackBatch(candidates);
        }

        return reconcileLlmOutput(aiResult, candidates);
    }

    private ResolvedBatch buildFullFallbackBatch(List<LowStockProductMetrics> candidates) {
        FallbackAnalysisResult fallbackResult = ruleBasedAlertFallback.analyze(candidates);
        Map<Long, LowStockProductMetrics> metricsById = new LinkedHashMap<>();
        for (LowStockProductMetrics candidate : candidates) {
            metricsById.put(candidate.productId(), candidate);
        }
        List<ResolvedAlertDraft> drafts = fallbackResult.alerts().stream()
                .map(draft -> toFallbackResolvedDraft(metricsById.get(draft.productId()), draft))
                .sorted(ALERT_DISPLAY_COMPARATOR)
                .toList();
        List<UrgencyLevel> urgencies = drafts.stream()
                .map(ResolvedAlertDraft::urgencyLevel)
                .toList();
        LowStockProductMetrics mostUrgent = drafts.isEmpty() ? null : drafts.get(0).metrics();
        String executiveSummary = ruleBasedAlertFallback.buildExecutiveSummaryFromUrgencies(urgencies, mostUrgent);
        return new ResolvedBatch(executiveSummary, drafts);
    }

    private ResolvedBatch reconcileLlmOutput(
            AiCallResult<LowStockAiOutputSchema> aiResult,
            List<LowStockProductMetrics> candidates
    ) {
        LowStockAiOutputSchema parsed = aiResult.parsed();
        Map<Long, LowStockProductMetrics> candidateById = new LinkedHashMap<>();
        for (LowStockProductMetrics candidate : candidates) {
            candidateById.put(candidate.productId(), candidate);
        }

        Set<Long> seenProductIds = new HashSet<>();
        List<ResolvedAlertDraft> resolvedDrafts = new ArrayList<>(candidates.size());
        boolean droppedHallucinatedOrInvalid = false;

        for (LowStockAiAlertItem item : parsed.alerts()) {
            if (item == null || item.productId() == null) {
                droppedHallucinatedOrInvalid = true;
                continue;
            }
            Long productId = item.productId();
            LowStockProductMetrics candidate = candidateById.get(productId);
            if (candidate == null) {
                log.warn("Dropping hallucinated productId={} returned by AI provider={}",
                        productId, aiResult.providerName());
                droppedHallucinatedOrInvalid = true;
                continue;
            }
            if (!seenProductIds.add(productId)) {
                log.warn("Dropping duplicate productId={} returned by AI provider={}",
                        productId, aiResult.providerName());
                continue;
            }

            UrgencyLevel urgency = parseUrgency(item.urgencyLevel());
            AlertReasonCode reasonCode = parseReasonCode(item.reasonCode());
            String explanation = normalizeAndClamp(item.explanation(), MAX_EXPLANATION_LENGTH);
            String actionAdvice = normalizeAndClamp(item.actionAdvice(), MAX_ACTION_LENGTH);

            if (urgency == null || reasonCode == null || explanation == null || actionAdvice == null) {
                log.warn("Invalid AI fields for productId={}; backfilling with rule-based fallback", productId);
                FallbackAlertDraft fb = ruleBasedAlertFallback.buildSingleAlert(candidate);
                resolvedDrafts.add(toFallbackResolvedDraft(candidate, fb));
                droppedHallucinatedOrInvalid = true;
                continue;
            }

            int reorderQty = item.suggestedReorderQty() != null
                    ? Math.max(0, item.suggestedReorderQty())
                    : Math.max(0, candidate.baselineReorderQty());

            resolvedDrafts.add(new ResolvedAlertDraft(
                    candidate,
                    urgency,
                    reasonCode,
                    explanation,
                    reorderQty,
                    actionAdvice,
                    false,
                    aiResult.providerName(),
                    aiResult.modelName()
            ));
        }

        // Backfill any candidate omitted by the LLM so no critical low-stock product is dropped
        for (LowStockProductMetrics candidate : candidates) {
            if (!seenProductIds.contains(candidate.productId())) {
                log.warn("AI omitted candidate productId={}; backfilling with rule-based fallback",
                        candidate.productId());
                FallbackAlertDraft fb = ruleBasedAlertFallback.buildSingleAlert(candidate);
                resolvedDrafts.add(toFallbackResolvedDraft(candidate, fb));
            }
        }

        resolvedDrafts.sort(ALERT_DISPLAY_COMPARATOR);

        boolean allBackfilled = resolvedDrafts.stream().allMatch(ResolvedAlertDraft::isFallback);
        String executiveSummary = normalizeAndClamp(parsed.executiveSummary(), 1000);
        if (executiveSummary == null || allBackfilled || droppedHallucinatedOrInvalid) {
            List<UrgencyLevel> urgencies = resolvedDrafts.stream().map(ResolvedAlertDraft::urgencyLevel).toList();
            executiveSummary = ruleBasedAlertFallback.buildExecutiveSummaryFromUrgencies(
                    urgencies,
                    resolvedDrafts.get(0).metrics()
            );
        }

        return new ResolvedBatch(executiveSummary, resolvedDrafts);
    }

    private static ResolvedAlertDraft toFallbackResolvedDraft(
            LowStockProductMetrics metrics,
            FallbackAlertDraft draft
    ) {
        return new ResolvedAlertDraft(
                metrics,
                draft.urgencyLevel(),
                draft.reasonCode(),
                draft.explanation(),
                Math.max(0, draft.suggestedReorderQty()),
                draft.actionAdvice(),
                true,
                RuleBasedAlertFallback.PROVIDER_NAME,
                RuleBasedAlertFallback.MODEL_NAME
        );
    }

    private static UrgencyLevel parseUrgency(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UrgencyLevel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static AlertReasonCode parseReasonCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return AlertReasonCode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String normalizeAndClamp(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen).trim() : trimmed;
    }

    private static int urgencyRank(UrgencyLevel level) {
        return switch (level) {
            case CRITICAL -> 0;
            case HIGH -> 1;
            case MEDIUM -> 2;
        };
    }
}
