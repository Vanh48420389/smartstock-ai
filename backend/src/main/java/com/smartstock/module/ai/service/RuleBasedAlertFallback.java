package com.smartstock.module.ai.service;

import com.smartstock.module.ai.dto.LowStockAiInput.LowStockProductMetrics;
import com.smartstock.module.ai.entity.AlertReasonCode;
import com.smartstock.module.ai.entity.UrgencyLevel;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * Deterministic rule-based fallback generator for AI Feature 2 low-stock alerts.
 * Guarantees 100% uptime when upstream LLM providers time out, fail, or omit candidates.
 */
@Service
public class RuleBasedAlertFallback {

    public static final String PROVIDER_NAME = "RULE_BASED";
    public static final String MODEL_NAME = "deterministic-fallback-v1";

    private static final BigDecimal CRITICAL_DAYS = new BigDecimal("2.0");
    private static final BigDecimal HIGH_DAYS = new BigDecimal("5.0");
    private static final BigDecimal EARLY_WARNING_DAYS = new BigDecimal("7.0");
    private static final BigDecimal SPIKE_PCT_THRESHOLD = new BigDecimal("50.0");
    private static final BigDecimal SPIKE_REORDER_MULTIPLIER = new BigDecimal("1.15");

    private static final int MAX_EXPLANATION_LENGTH = 500;
    private static final int MAX_ACTION_LENGTH = 250;

    public record FallbackAlertDraft(
            Long productId,
            UrgencyLevel urgencyLevel,
            AlertReasonCode reasonCode,
            String explanation,
            int suggestedReorderQty,
            String actionAdvice
    ) {
    }

    public record FallbackAnalysisResult(
            String executiveSummary,
            List<FallbackAlertDraft> alerts
    ) {
    }

    public FallbackAnalysisResult analyze(List<LowStockProductMetrics> candidates) {
        List<FallbackAlertDraft> drafts = candidates.stream()
                .map(this::buildSingleAlert)
                .toList();
        String summary = buildExecutiveSummary(candidates, drafts);
        return new FallbackAnalysisResult(summary, drafts);
    }

    public FallbackAlertDraft buildSingleAlert(LowStockProductMetrics metrics) {
        UrgencyLevel urgencyLevel = classifyUrgency(metrics);
        AlertReasonCode reasonCode = classifyReason(metrics);
        int suggestedReorderQty = computeSuggestedReorderQty(metrics.baselineReorderQty(), reasonCode);
        String explanation = truncate(buildExplanation(metrics, reasonCode), MAX_EXPLANATION_LENGTH);
        String actionAdvice = truncate(buildActionAdvice(metrics, urgencyLevel, suggestedReorderQty), MAX_ACTION_LENGTH);
        return new FallbackAlertDraft(
                metrics.productId(),
                urgencyLevel,
                reasonCode,
                explanation,
                suggestedReorderQty,
                actionAdvice
        );
    }

    public String buildExecutiveSummary(
            List<LowStockProductMetrics> candidates,
            List<FallbackAlertDraft> drafts
    ) {
        if (drafts.isEmpty()) {
            return "Tồn kho hiện tại ổn định, chưa có mặt hàng nào dưới ngưỡng tối thiểu hoặc có nguy cơ hết hàng trong 7 ngày tới.";
        }
        int critical = 0;
        int high = 0;
        int medium = 0;
        for (FallbackAlertDraft draft : drafts) {
            switch (draft.urgencyLevel()) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
            }
        }
        LowStockProductMetrics mostUrgent = candidates.get(0);
        return buildSummaryText(drafts.size(), critical, high, medium, mostUrgent);
    }

    public String buildExecutiveSummaryFromUrgencies(
            List<UrgencyLevel> urgencyLevels,
            LowStockProductMetrics mostUrgent
    ) {
        if (urgencyLevels.isEmpty() || mostUrgent == null) {
            return "Tồn kho hiện tại ổn định, chưa có mặt hàng nào dưới ngưỡng tối thiểu hoặc có nguy cơ hết hàng trong 7 ngày tới.";
        }
        int critical = 0;
        int high = 0;
        int medium = 0;
        for (UrgencyLevel level : urgencyLevels) {
            switch (level) {
                case CRITICAL -> critical++;
                case HIGH -> high++;
                case MEDIUM -> medium++;
            }
        }
        return buildSummaryText(urgencyLevels.size(), critical, high, medium, mostUrgent);
    }

    public static String buildSummaryText(
            int total,
            int critical,
            int high,
            int medium,
            LowStockProductMetrics mostUrgent
    ) {
        String urgencyDetail;
        if (mostUrgent.currentStock() == 0) {
            urgencyDetail = "đã hết hàng";
        } else if (mostUrgent.estimatedDaysLeft() != null) {
            urgencyDetail = "còn " + mostUrgent.currentStock() + " " + mostUrgent.unit()
                    + ", dự kiến hết sau " + mostUrgent.estimatedDaysLeft().toPlainString() + " ngày";
        } else {
            urgencyDetail = "còn " + mostUrgent.currentStock() + " " + mostUrgent.unit()
                    + " (dưới ngưỡng " + mostUrgent.minStockThreshold() + " " + mostUrgent.unit() + ")";
        }
        return "Hiện có " + total + " mặt hàng cần lưu ý ("
                + critical + " mức nguy kịch, "
                + high + " mức cao, "
                + medium + " mức trung bình). "
                + "Ưu tiên xử lý sớm nhất: " + mostUrgent.name() + " (" + urgencyDetail + ").";
    }

    public static UrgencyLevel classifyUrgency(LowStockProductMetrics m) {
        if (m.currentStock() == 0
                || (m.estimatedDaysLeft() != null && m.estimatedDaysLeft().compareTo(CRITICAL_DAYS) <= 0)) {
            return UrgencyLevel.CRITICAL;
        }
        boolean daysHigh = m.estimatedDaysLeft() != null && m.estimatedDaysLeft().compareTo(HIGH_DAYS) <= 0;
        boolean spikeBelowThreshold = m.velocityChangePct() != null
                && m.velocityChangePct().compareTo(SPIKE_PCT_THRESHOLD) >= 0
                && m.currentStock() <= m.minStockThreshold();
        if (daysHigh || spikeBelowThreshold) {
            return UrgencyLevel.HIGH;
        }
        return UrgencyLevel.MEDIUM;
    }

    public static AlertReasonCode classifyReason(LowStockProductMetrics m) {
        if (m.currentStock() == 0) {
            return AlertReasonCode.OUT_OF_STOCK;
        }
        boolean pctSpike = m.velocityChangePct() != null && m.velocityChangePct().compareTo(SPIKE_PCT_THRESHOLD) >= 0;
        boolean newDemandSpike = m.avgDailyPrev23d() != null
                && m.avgDailyPrev23d().compareTo(BigDecimal.ZERO) == 0
                && m.soldLast7d() > 0;
        if (pctSpike || newDemandSpike) {
            return AlertReasonCode.SALES_SPIKE;
        }
        if (m.currentStock() > m.minStockThreshold()
                && m.estimatedDaysLeft() != null
                && m.estimatedDaysLeft().compareTo(EARLY_WARNING_DAYS) <= 0) {
            return AlertReasonCode.PROJECTED_STOCKOUT;
        }
        if (m.effectiveDailyRate() != null && m.effectiveDailyRate().compareTo(BigDecimal.ZERO) > 0) {
            return AlertReasonCode.BELOW_THRESHOLD_STEADY;
        }
        return AlertReasonCode.SLOW_MOVING_LOW_STOCK;
    }

    public static int computeSuggestedReorderQty(int baselineReorderQty, AlertReasonCode reasonCode) {
        long qty = Math.max(0, baselineReorderQty);
        if (reasonCode == AlertReasonCode.SALES_SPIKE && qty > 0) {
            qty = BigDecimal.valueOf(qty)
                    .multiply(SPIKE_REORDER_MULTIPLIER)
                    .setScale(0, RoundingMode.CEILING)
                    .longValueExact();
        }
        if (qty >= 100) {
            qty = ((qty + 9) / 10) * 10;
        } else if (qty >= 20) {
            qty = ((qty + 4) / 5) * 5;
        }
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, qty));
    }

    private String buildExplanation(LowStockProductMetrics m, AlertReasonCode reasonCode) {
        String unit = m.unit();
        String avg7 = formatDecimal(m.avgDaily7d());
        String avg30 = formatDecimal(m.avgDaily30d());
        String daysText = m.estimatedDaysLeft() != null
                ? "dự kiến hết hàng sau " + m.estimatedDaysLeft().toPlainString() + " ngày"
                : "chưa phát sinh giao dịch bán trong 30 ngày qua";

        return switch (reasonCode) {
            case OUT_OF_STOCK -> m.name() + " hiện còn 0 " + unit
                    + " (ngưỡng " + m.minStockThreshold() + " " + unit + "). "
                    + "Tốc độ bán 7 ngày gần nhất " + avg7 + " " + unit + "/ngày "
                    + "(trung bình 30 ngày " + avg30 + " " + unit + "/ngày), cần bổ sung hàng ngay để tránh gián đoạn bán.";
            case SALES_SPIKE -> {
                String spikeDetail;
                if (m.velocityChangePct() != null) {
                    spikeDetail = "tăng " + m.velocityChangePct().toPlainString() + "% so với 23 ngày trước đó";
                } else {
                    spikeDetail = "phát sinh nhu cầu bán mới đột biến trong 7 ngày qua";
                }
                yield "Tồn kho " + m.name() + " còn " + m.currentStock() + " " + unit
                        + " (ngưỡng " + m.minStockThreshold() + " " + unit + "). "
                        + "Sức bán 7 ngày đạt " + avg7 + " " + unit + "/ngày (30 ngày: " + avg30 + "), "
                        + spikeDetail + "; " + daysText + ".";
            }
            case PROJECTED_STOCKOUT -> m.name() + " hiện còn " + m.currentStock() + " " + unit
                    + " (vẫn trên ngưỡng " + m.minStockThreshold() + " " + unit + "). "
                    + "Tuy nhiên với tốc độ bán 7 ngày " + avg7 + " " + unit + "/ngày (30 ngày: " + avg30 + "), "
                    + "mặt hàng " + daysText + ".";
            case BELOW_THRESHOLD_STEADY -> m.name() + " còn " + m.currentStock() + " " + unit
                    + ", dưới hoặc chạm ngưỡng " + m.minStockThreshold() + " " + unit + ". "
                    + "Tốc độ bán ổn định " + avg7 + " " + unit + "/ngày (30 ngày: " + avg30 + "), "
                    + daysText + ".";
            case SLOW_MOVING_LOW_STOCK -> m.name() + " còn " + m.currentStock() + " " + unit
                    + ", dưới ngưỡng " + m.minStockThreshold() + " " + unit + ". "
                    + "Trong 30 ngày gần nhất chưa ghi nhận lượt bán (" + avg30 + " " + unit + "/ngày), "
                    + "nên rà soát nhu cầu thực tế trước khi nhập thêm.";
        };
    }

    private String buildActionAdvice(LowStockProductMetrics m, UrgencyLevel urgencyLevel, int reorderQty) {
        return switch (urgencyLevel) {
            case CRITICAL -> "Liên hệ nhà cung cấp đặt nhập gấp " + reorderQty + " " + m.unit() + " trong hôm nay.";
            case HIGH -> "Lên đơn nhập khoảng " + reorderQty + " " + m.unit() + " trong 1-2 ngày tới để tránh đứt hàng.";
            case MEDIUM -> "Theo dõi và cân nhắc bổ sung " + reorderQty + " " + m.unit() + " ở đợt nhập hàng kế tiếp.";
        };
    }

    private static String formatDecimal(BigDecimal value) {
        return value != null ? value.setScale(2, RoundingMode.HALF_UP).toPlainString() : "0.00";
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen - 3).trim() + "...";
    }

    public static LowStockProductMetrics findMostUrgent(
            List<LowStockProductMetrics> orderedCandidates,
            Map<Long, ?> includedProductIds
    ) {
        return orderedCandidates.stream()
                .filter(c -> includedProductIds.containsKey(c.productId()))
                .findFirst()
                .orElse(orderedCandidates.isEmpty() ? null : orderedCandidates.get(0));
    }
}
