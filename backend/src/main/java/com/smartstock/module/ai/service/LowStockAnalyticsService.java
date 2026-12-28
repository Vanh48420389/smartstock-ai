package com.smartstock.module.ai.service;

import com.smartstock.module.ai.dto.AnalyzeStockAlertsRequest;
import com.smartstock.module.ai.dto.LowStockAiInput.LowStockProductMetrics;
import com.smartstock.module.ai.repository.SalesVelocityQueryRepository.SalesVelocityRow;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * Deterministic analytics engine computing 7-day and 30-day sales velocity metrics,
 * early-warning candidate filtering, priority ranking, and baseline reorder quantities
 * prior to any LLM call ("Compute First, Explain Second").
 */
@Service
public class LowStockAnalyticsService {

    public static final int MIN_TARGET_COVER_DAYS = 1;
    public static final int MAX_TARGET_COVER_DAYS = 90;
    public static final int MIN_MAX_ITEMS = 1;
    public static final int MAX_MAX_ITEMS = 20;

    private static final BigDecimal DAYS_7 = BigDecimal.valueOf(7);
    private static final BigDecimal DAYS_23 = BigDecimal.valueOf(23);
    private static final BigDecimal DAYS_30 = BigDecimal.valueOf(30);
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal WEIGHT_RECENT_7D = new BigDecimal("0.7");
    private static final BigDecimal WEIGHT_BASELINE_30D = new BigDecimal("0.3");
    private static final BigDecimal ZERO_DAYS = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
    private static final BigDecimal EARLY_WARNING_DAYS = new BigDecimal("7.0");

    public static final Comparator<LowStockProductMetrics> CANDIDATE_PRIORITY_COMPARATOR = (a, b) -> {
        boolean aOut = a.currentStock() == 0;
        boolean bOut = b.currentStock() == 0;
        if (aOut != bOut) {
            return aOut ? -1 : 1;
        }
        BigDecimal aDays = a.estimatedDaysLeft();
        BigDecimal bDays = b.estimatedDaysLeft();
        if (aDays != null && bDays != null) {
            int daysCmp = aDays.compareTo(bDays);
            if (daysCmp != 0) {
                return daysCmp;
            }
        } else if (aDays != null || bDays != null) {
            return aDays != null ? -1 : 1;
        }
        int aDeficit = a.minStockThreshold() - a.currentStock();
        int bDeficit = b.minStockThreshold() - b.currentStock();
        int deficitCmp = Integer.compare(bDeficit, aDeficit);
        if (deficitCmp != 0) {
            return deficitCmp;
        }
        return Long.compare(
                a.productId() != null ? a.productId() : Long.MAX_VALUE,
                b.productId() != null ? b.productId() : Long.MAX_VALUE
        );
    };

    public int clampTargetCoverDays(Integer raw) {
        if (raw == null) {
            return AnalyzeStockAlertsRequest.DEFAULT_TARGET_COVER_DAYS;
        }
        return Math.max(MIN_TARGET_COVER_DAYS, Math.min(MAX_TARGET_COVER_DAYS, raw));
    }

    public int clampMaxItems(Integer raw) {
        if (raw == null) {
            return AnalyzeStockAlertsRequest.DEFAULT_MAX_ITEMS;
        }
        return Math.max(MIN_MAX_ITEMS, Math.min(MAX_MAX_ITEMS, raw));
    }

    public LowStockProductMetrics computeMetrics(SalesVelocityRow row, int targetCoverDays) {
        int clampedCoverDays = clampTargetCoverDays(targetCoverDays);
        int currentStock = Math.max(0, row.currentStock());
        int minThreshold = Math.max(0, row.minStockThreshold());
        int soldLast7d = Math.max(0, row.sold7d());
        int soldLast30d = Math.max(0, row.sold30d());
        int soldPrev23d = Math.max(0, row.soldPrev23d());

        BigDecimal avgDaily7d = BigDecimal.valueOf(soldLast7d).divide(DAYS_7, 2, RoundingMode.HALF_UP);
        BigDecimal avgDaily30d = BigDecimal.valueOf(soldLast30d).divide(DAYS_30, 2, RoundingMode.HALF_UP);
        BigDecimal avgDailyPrev23d = BigDecimal.valueOf(soldPrev23d).divide(DAYS_23, 2, RoundingMode.HALF_UP);

        BigDecimal velocityChangePct = null;
        if (avgDailyPrev23d.compareTo(BigDecimal.ZERO) > 0) {
            velocityChangePct = avgDaily7d.subtract(avgDailyPrev23d)
                    .multiply(ONE_HUNDRED)
                    .divide(avgDailyPrev23d, 2, RoundingMode.HALF_UP);
        }

        BigDecimal effectiveDailyRate;
        if (avgDaily7d.compareTo(avgDaily30d) > 0) {
            effectiveDailyRate = WEIGHT_RECENT_7D.multiply(avgDaily7d)
                    .add(WEIGHT_BASELINE_30D.multiply(avgDaily30d))
                    .setScale(2, RoundingMode.HALF_UP);
        } else {
            effectiveDailyRate = avgDaily30d;
        }

        BigDecimal estimatedDaysLeft;
        if (currentStock == 0) {
            estimatedDaysLeft = ZERO_DAYS;
        } else if (effectiveDailyRate.compareTo(BigDecimal.ZERO) > 0) {
            estimatedDaysLeft = BigDecimal.valueOf(currentStock)
                    .divide(effectiveDailyRate, 1, RoundingMode.HALF_UP);
        } else {
            estimatedDaysLeft = null;
        }

        long coverUnits = effectiveDailyRate
                .multiply(BigDecimal.valueOf(clampedCoverDays))
                .setScale(0, RoundingMode.CEILING)
                .longValueExact();
        long targetStock = Math.max((long) minThreshold * 2L, coverUnits);
        long reorderDiff = targetStock - currentStock;
        int baselineReorderQty = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, reorderDiff));

        return new LowStockProductMetrics(
                row.productId(),
                row.sku(),
                row.productName(),
                row.unit(),
                currentStock,
                minThreshold,
                soldLast7d,
                soldLast30d,
                avgDaily7d,
                avgDailyPrev23d,
                avgDaily30d,
                velocityChangePct,
                effectiveDailyRate,
                estimatedDaysLeft,
                baselineReorderQty
        );
    }

    public boolean isCandidate(LowStockProductMetrics metrics) {
        if (metrics.currentStock() <= metrics.minStockThreshold()) {
            return true;
        }
        return metrics.estimatedDaysLeft() != null
                && metrics.estimatedDaysLeft().compareTo(EARLY_WARNING_DAYS) <= 0;
    }

    public List<LowStockProductMetrics> selectCandidates(
            List<SalesVelocityRow> rows,
            int targetCoverDays,
            int maxItems
    ) {
        int clampedCoverDays = clampTargetCoverDays(targetCoverDays);
        int clampedMaxItems = clampMaxItems(maxItems);

        return rows.stream()
                .map(row -> computeMetrics(row, clampedCoverDays))
                .filter(this::isCandidate)
                .sorted(CANDIDATE_PRIORITY_COMPARATOR)
                .limit(clampedMaxItems)
                .toList();
    }
}
