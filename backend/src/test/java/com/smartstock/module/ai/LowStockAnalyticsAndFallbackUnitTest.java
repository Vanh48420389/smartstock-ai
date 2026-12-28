package com.smartstock.module.ai;

import com.smartstock.module.ai.dto.LowStockAiInput.LowStockProductMetrics;
import com.smartstock.module.ai.entity.AlertReasonCode;
import com.smartstock.module.ai.entity.UrgencyLevel;
import com.smartstock.module.ai.repository.SalesVelocityQueryRepository.SalesVelocityRow;
import com.smartstock.module.ai.service.LowStockAnalyticsService;
import com.smartstock.module.ai.service.RuleBasedAlertFallback;
import com.smartstock.module.ai.service.RuleBasedAlertFallback.FallbackAlertDraft;
import com.smartstock.module.ai.service.RuleBasedAlertFallback.FallbackAnalysisResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LowStockAnalyticsAndFallbackUnitTest {

    private final LowStockAnalyticsService analyticsService = new LowStockAnalyticsService();
    private final RuleBasedAlertFallback fallback = new RuleBasedAlertFallback();

    @Test
    void computeMetrics_matchesArchitectureDocExactMathVector() {
        SalesVelocityRow row = row(12L, "AQUA-500ML", "Nước suối Aquafina 500ml", "chai", 18, 30, 84, 234);

        LowStockProductMetrics metrics = analyticsService.computeMetrics(row, 14);

        assertThat(metrics.productId()).isEqualTo(12L);
        assertThat(metrics.currentStock()).isEqualTo(18);
        assertThat(metrics.minStockThreshold()).isEqualTo(30);
        assertThat(metrics.soldLast7d()).isEqualTo(84);
        assertThat(metrics.soldLast30d()).isEqualTo(234);
        assertThat(metrics.avgDaily7d()).isEqualByComparingTo("12.00");
        assertThat(metrics.avgDailyPrev23d()).isEqualByComparingTo("6.52");
        assertThat(metrics.avgDaily30d()).isEqualByComparingTo("7.80");
        assertThat(metrics.velocityChangePct()).isEqualByComparingTo("84.05");
        assertThat(metrics.effectiveDailyRate()).isEqualByComparingTo("10.74");
        assertThat(metrics.estimatedDaysLeft()).isEqualByComparingTo("1.7");
        assertThat(metrics.baselineReorderQty()).isEqualTo(133);
        assertThat(analyticsService.isCandidate(metrics)).isTrue();
    }

    @Test
    void computeMetrics_steadyOrZeroSales_handlesNullVelocityAndDaysLeft() {
        SalesVelocityRow steadyRow = row(15L, "COCA-330ML", "Coca-Cola 330ml", "lon", 24, 24, 49, 195);
        LowStockProductMetrics steady = analyticsService.computeMetrics(steadyRow, 14);

        // avgDaily7d = 7.00, avgDaily30d = 6.50, avgDailyPrev23d = 146/23 = 6.35
        // effectiveDailyRate = 0.7*7.00 + 0.3*6.50 = 6.85
        assertThat(steady.avgDaily7d()).isEqualByComparingTo("7.00");
        assertThat(steady.avgDailyPrev23d()).isEqualByComparingTo("6.35");
        assertThat(steady.avgDaily30d()).isEqualByComparingTo("6.50");
        assertThat(steady.velocityChangePct()).isEqualByComparingTo("10.24");
        assertThat(steady.effectiveDailyRate()).isEqualByComparingTo("6.85");
        assertThat(steady.estimatedDaysLeft()).isEqualByComparingTo("3.5");
        // targetStock = max(48, ceil(6.85 * 14 = 95.9)) = 96 -> reorder = 96 - 24 = 72
        assertThat(steady.baselineReorderQty()).isEqualTo(72);

        SalesVelocityRow newDemandRow = row(16L, "NEW-01", "Sản phẩm mới hot", "hộp", 10, 15, 21, 21);
        LowStockProductMetrics newDemand = analyticsService.computeMetrics(newDemandRow, 14);
        assertThat(newDemand.avgDailyPrev23d()).isEqualByComparingTo("0.00");
        assertThat(newDemand.velocityChangePct()).isNull();

        SalesVelocityRow slowZeroRow = row(17L, "SLOW-01", "Sản phẩm bán chậm", "cái", 5, 10, 0, 0);
        LowStockProductMetrics slowZero = analyticsService.computeMetrics(slowZeroRow, 14);
        assertThat(slowZero.avgDaily7d()).isEqualByComparingTo("0.00");
        assertThat(slowZero.avgDaily30d()).isEqualByComparingTo("0.00");
        assertThat(slowZero.velocityChangePct()).isNull();
        assertThat(slowZero.effectiveDailyRate()).isEqualByComparingTo("0.00");
        assertThat(slowZero.estimatedDaysLeft()).isNull();
        // targetStock = max(20, 0) = 20 -> reorder = 20 - 5 = 15
        assertThat(slowZero.baselineReorderQty()).isEqualTo(15);
        assertThat(analyticsService.isCandidate(slowZero)).isTrue();

        SalesVelocityRow outOfStockRow = row(18L, "OOS-01", "Sản phẩm hết hàng", "chai", 0, 10, 0, 0);
        LowStockProductMetrics outOfStock = analyticsService.computeMetrics(outOfStockRow, 14);
        assertThat(outOfStock.estimatedDaysLeft()).isEqualByComparingTo("0.0");
    }

    @Test
    void selectCandidates_includesEarlyWarningAndExcludesHealthy_andSortsAndCaps() {
        SalesVelocityRow earlyWarning = row(2L, "EARLY-01", "Sắp hết sớm", "chai", 40, 30, 42, 180);
        // 42/7 = 6.00, 180/30 = 6.00 -> effectiveDailyRate = 6.00 -> estimatedDaysLeft = 40/6 = 6.7 <= 7.0 -> INCLUDED
        SalesVelocityRow healthy = row(3L, "HEALTHY-01", "Đủ hàng", "chai", 120, 30, 42, 180);
        // estimatedDaysLeft = 120/6 = 20.0 > 7.0 and currentStock > minThreshold -> EXCLUDED
        SalesVelocityRow outOfStock = row(9L, "OOS-01", "Hết hàng", "chai", 0, 5, 0, 0);
        SalesVelocityRow criticalLow = row(4L, "CRIT-01", "Gần hết", "chai", 5, 20, 35, 150);
        // 35/7 = 5.00 -> daysLeft = 1.0
        SalesVelocityRow slowTieA = row(8L, "SLOW-A", "Chậm A", "chai", 2, 10, 0, 0); // deficit 8
        SalesVelocityRow slowTieB = row(6L, "SLOW-B", "Chậm B", "chai", 5, 20, 0, 0); // deficit 15 -> before slowTieA
        SalesVelocityRow slowTieC = row(5L, "SLOW-C", "Chậm C", "chai", 2, 10, 0, 0); // deficit 8, id 5 < 8

        List<LowStockProductMetrics> selected = analyticsService.selectCandidates(
                List.of(healthy, slowTieA, earlyWarning, slowTieB, slowTieC, outOfStock, criticalLow),
                14,
                20
        );

        assertThat(selected).extracting(LowStockProductMetrics::productId)
                .containsExactly(9L, 4L, 2L, 6L, 5L, 8L);

        // Test clamping of targetCoverDays (1..90) and maxItems (1..20)
        List<SalesVelocityRow> manyLowStock = new ArrayList<>();
        for (long i = 1; i <= 25; i++) {
            manyLowStock.add(row(i, "LOW-" + i, "Low " + i, "chai", 0, 10, 0, 0));
        }
        assertThat(analyticsService.selectCandidates(manyLowStock, 14, 50)).hasSize(20);
        assertThat(analyticsService.selectCandidates(manyLowStock, 14, 0)).hasSize(1);
        assertThat(analyticsService.clampTargetCoverDays(0)).isEqualTo(1);
        assertThat(analyticsService.clampTargetCoverDays(150)).isEqualTo(90);
        assertThat(analyticsService.clampTargetCoverDays(null)).isEqualTo(14);
        assertThat(analyticsService.clampMaxItems(null)).isEqualTo(20);
    }

    @Test
    void fallback_classifiesAllUrgencyAndReasonCodes_andAppliesRoundingAndVietnameseText() {
        // 1. OUT_OF_STOCK -> CRITICAL
        LowStockProductMetrics outOfStock = analyticsService.computeMetrics(
                row(1L, "OOS-1", "Sữa đặc Ngôi Sao", "lon", 0, 10, 14, 60), 14);
        // 2. SALES_SPIKE + daysLeft <= 2.0 -> CRITICAL, baseline=133 -> +15% = 152.95 -> ceil 153 -> round10 = 160
        LowStockProductMetrics spikeCritical = analyticsService.computeMetrics(
                row(2L, "AQUA-500ML", "Nước suối Aquafina 500ml", "chai", 18, 30, 84, 234), 14);
        // 3. New demand spike (prev23d == 0, sold7d > 0) below threshold & daysLeft <= 5.0 -> HIGH + SALES_SPIKE
        LowStockProductMetrics newSpikeHigh = analyticsService.computeMetrics(
                row(3L, "NEW-HOT", "Trà đào mới", "chai", 6, 12, 14, 14), 14);
        // 4. PROJECTED_STOCKOUT (currentStock > minThreshold, daysLeft <= 5.0) -> HIGH
        LowStockProductMetrics projectedHigh = analyticsService.computeMetrics(
                row(4L, "PROJ-1", "Mì ly nhanh", "ly", 25, 10, 42, 180), 14);
        // 5. BELOW_THRESHOLD_STEADY (daysLeft > 5.0) -> MEDIUM, rounding to multiple of 5 when 20 <= qty < 100
        // stock=28, min=30, sold7d=21 (3/d), sold30d=120 (4/d) -> eff=4.00 -> daysLeft=7.0 -> target=max(60, 56)=60 -> base=32 -> round5=35
        LowStockProductMetrics steadyMedium = analyticsService.computeMetrics(
                row(5L, "STD-1", "Nước ngọt chai", "chai", 28, 30, 21, 120), 14);
        // 6. SLOW_MOVING_LOW_STOCK (zero sales in 30d) -> MEDIUM
        LowStockProductMetrics slowMedium = analyticsService.computeMetrics(
                row(6L, "SLW-1", "Gia vị đặc biệt", "hộp", 4, 10, 0, 0), 14);

        FallbackAnalysisResult result = fallback.analyze(List.of(
                outOfStock, spikeCritical, newSpikeHigh, projectedHigh, steadyMedium, slowMedium
        ));

        assertThat(result.executiveSummary())
                .contains("2 mức nguy kịch")
                .contains("2 mức cao")
                .contains("2 mức trung bình")
                .contains("Sữa đặc Ngôi Sao");

        List<FallbackAlertDraft> drafts = result.alerts();
        assertThat(drafts).hasSize(6);

        assertThat(drafts.get(0).urgencyLevel()).isEqualTo(UrgencyLevel.CRITICAL);
        assertThat(drafts.get(0).reasonCode()).isEqualTo(AlertReasonCode.OUT_OF_STOCK);
        assertThat(drafts.get(0).suggestedReorderQty()).isGreaterThanOrEqualTo(0);
        assertThat(drafts.get(0).explanation()).contains("0 lon").contains("ngưỡng 10");

        assertThat(drafts.get(1).urgencyLevel()).isEqualTo(UrgencyLevel.CRITICAL);
        assertThat(drafts.get(1).reasonCode()).isEqualTo(AlertReasonCode.SALES_SPIKE);
        assertThat(drafts.get(1).suggestedReorderQty()).isEqualTo(160);
        assertThat(drafts.get(1).explanation()).contains("18 chai").contains("84.05%").contains("1.7 ngày");

        assertThat(drafts.get(2).urgencyLevel()).isEqualTo(UrgencyLevel.HIGH);
        assertThat(drafts.get(2).reasonCode()).isEqualTo(AlertReasonCode.SALES_SPIKE);
        assertThat(drafts.get(2).explanation()).contains("nhu cầu bán mới");

        assertThat(drafts.get(3).urgencyLevel()).isEqualTo(UrgencyLevel.HIGH);
        assertThat(drafts.get(3).reasonCode()).isEqualTo(AlertReasonCode.PROJECTED_STOCKOUT);

        assertThat(drafts.get(4).urgencyLevel()).isEqualTo(UrgencyLevel.MEDIUM);
        assertThat(drafts.get(4).reasonCode()).isEqualTo(AlertReasonCode.BELOW_THRESHOLD_STEADY);
        assertThat(drafts.get(4).suggestedReorderQty()).isEqualTo(35);

        assertThat(drafts.get(5).urgencyLevel()).isEqualTo(UrgencyLevel.MEDIUM);
        assertThat(drafts.get(5).reasonCode()).isEqualTo(AlertReasonCode.SLOW_MOVING_LOW_STOCK);
        assertThat(drafts.get(5).suggestedReorderQty()).isEqualTo(16); // max(20,0)-4 = 16 (<20 no rounding)

        assertThat(drafts).allSatisfy(draft -> {
            assertThat(draft.explanation()).hasSizeBetween(20, 500);
            assertThat(draft.actionAdvice()).hasSizeBetween(10, 250);
            assertThat(draft.suggestedReorderQty()).isGreaterThanOrEqualTo(0);
        });
    }

    private static SalesVelocityRow row(
            long productId,
            String sku,
            String name,
            String unit,
            int currentStock,
            int minThreshold,
            int sold7d,
            int sold30d
    ) {
        int soldPrev23d = Math.max(0, sold30d - sold7d);
        BigDecimal avg7d = BigDecimal.valueOf(sold7d).divide(BigDecimal.valueOf(7), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal avg30d = BigDecimal.valueOf(sold30d).divide(BigDecimal.valueOf(30), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal avgPrev23d = BigDecimal.valueOf(soldPrev23d).divide(BigDecimal.valueOf(23), 2, java.math.RoundingMode.HALF_UP);
        OffsetDateTime lastSold = sold30d > 0 ? OffsetDateTime.now(ZoneOffset.UTC).minusDays(1) : null;
        return new SalesVelocityRow(
                productId, sku, name, unit, currentStock, minThreshold,
                sold7d, sold30d, soldPrev23d, avg7d, avg30d, avgPrev23d, lastSold
        );
    }
}
