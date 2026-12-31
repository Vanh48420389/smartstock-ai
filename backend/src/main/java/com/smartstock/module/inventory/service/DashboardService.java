package com.smartstock.module.inventory.service;

import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.inventory.dto.DashboardSummaryResponse;
import com.smartstock.module.inventory.dto.DashboardSummaryResponse.DailyMovementPoint;
import com.smartstock.module.inventory.dto.DashboardSummaryResponse.UrgentProductItem;
import com.smartstock.module.inventory.dto.WarehouseReplayResponse;
import com.smartstock.module.inventory.dto.WarehouseReplayResponse.DailyProductDelta;
import com.smartstock.module.inventory.dto.WarehouseReplayResponse.ReplayProductItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only aggregation service powering {@code GET /api/v1/dashboard/summary}.
 * Uses parameterized SQL aggregates to eliminate N+1 queries and strictly hides
 * cost-valuation metrics from {@code STAFF}.
 */
@Service
public class DashboardService {

    public static final int DEFAULT_CHART_DAYS = 14;
    public static final int MIN_CHART_DAYS = 7;
    public static final int MAX_CHART_DAYS = 30;
    private static final int TOP_URGENT_LIMIT = 5;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private static final String PRODUCT_METRICS_SQL = """
            SELECT
                COUNT(*)::BIGINT AS total_active_products,
                COUNT(*) FILTER (WHERE current_stock <= min_stock_threshold)::BIGINT AS low_stock_count,
                COUNT(*) FILTER (WHERE current_stock = 0)::BIGINT AS out_of_stock_count,
                COALESCE(SUM(current_stock), 0)::BIGINT AS total_inventory_units,
                COALESCE(SUM(current_stock::NUMERIC * import_price), 0.00) AS total_inventory_cost_value
            FROM products
            WHERE is_active = TRUE
            """;

    private static final String RECEIPT_COUNTS_SQL = """
            SELECT
                COUNT(*) FILTER (WHERE receipt_date = ?)::BIGINT AS today_count,
                COUNT(*) FILTER (WHERE receipt_date >= ? AND receipt_date <= ?)::BIGINT AS last_7d_count
            FROM stock_receipts
            WHERE status = 'CONFIRMED'
            """;

    private static final String ISSUE_COUNTS_SQL = """
            SELECT
                COUNT(*) FILTER (WHERE issue_date = ?)::BIGINT AS today_count,
                COUNT(*) FILTER (WHERE issue_date >= ? AND issue_date <= ?)::BIGINT AS last_7d_count
            FROM stock_issues
            WHERE status = 'CONFIRMED'
            """;

    private static final String DAILY_MOVEMENTS_SQL = """
            SELECT
                (created_at AT TIME ZONE 'UTC')::DATE AS movement_date,
                COALESCE(SUM(quantity_change) FILTER (WHERE quantity_change > 0), 0)::INTEGER AS total_in_qty,
                COALESCE(SUM(ABS(quantity_change)) FILTER (WHERE quantity_change < 0), 0)::INTEGER AS total_out_qty,
                COALESCE(SUM(quantity_change::NUMERIC * unit_price) FILTER (WHERE movement_type IN ('IN_RECEIPT', 'ADJUSTMENT_IN')), 0.00) AS total_in_value,
                COALESCE(SUM(ABS(quantity_change)::NUMERIC * unit_price) FILTER (WHERE movement_type = 'OUT_ISSUE'), 0.00) AS total_out_value
            FROM stock_movements
            WHERE created_at >= ? AND created_at < ?
            GROUP BY (created_at AT TIME ZONE 'UTC')::DATE
            ORDER BY movement_date ASC
            """;

    private static final String TOP_URGENT_PRODUCTS_SQL = """
            SELECT
                p.id AS product_id,
                p.sku,
                p.name AS product_name,
                p.unit,
                p.current_stock,
                p.min_stock_threshold,
                COALESCE(sales.sold_7d, 0)::INTEGER AS sold_7d,
                COALESCE(sales.sold_30d, 0)::INTEGER AS sold_30d
            FROM products p
            LEFT JOIN (
                SELECT
                    sm.product_id,
                    COALESCE(SUM(ABS(sm.quantity_change)) FILTER (
                        WHERE sm.created_at >= CURRENT_TIMESTAMP - INTERVAL '7 days'
                    ), 0)::INTEGER AS sold_7d,
                    COALESCE(SUM(ABS(sm.quantity_change)) FILTER (
                        WHERE sm.created_at >= CURRENT_TIMESTAMP - INTERVAL '30 days'
                    ), 0)::INTEGER AS sold_30d
                FROM stock_movements sm
                WHERE sm.movement_type = 'OUT_ISSUE'
                  AND sm.created_at >= CURRENT_TIMESTAMP - INTERVAL '30 days'
                GROUP BY sm.product_id
            ) sales ON sales.product_id = p.id
            WHERE p.is_active = TRUE
              AND (
                p.current_stock <= p.min_stock_threshold
                OR (
                  COALESCE(sales.sold_7d, 0) > 0
                  AND (p.current_stock * 7.0 / NULLIF(sales.sold_7d, 0)) <= 7.0
                )
              )
            ORDER BY
                CASE
                    WHEN p.current_stock = 0 THEN 0
                    WHEN p.current_stock <= p.min_stock_threshold THEN 1
                    ELSE 2
                END ASC,
                CASE
                    WHEN p.current_stock <= p.min_stock_threshold THEN (p.current_stock - p.min_stock_threshold)
                    ELSE 0
                END ASC,
                CASE
                    WHEN COALESCE(sales.sold_7d, 0) > 0 THEN (p.current_stock * 7.0 / NULLIF(sales.sold_7d, 0))
                    ELSE 999999.0
                END ASC,
                COALESCE(sales.sold_7d, 0) DESC,
                p.id ASC
            LIMIT ?
            """;

    private static final String ACTIVE_PRODUCTS_FOR_REPLAY_SQL = """
            SELECT id, sku, name, category, unit, current_stock, min_stock_threshold
            FROM products
            WHERE is_active = TRUE
            ORDER BY COALESCE(NULLIF(TRIM(category), ''), 'Khác') ASC, sku ASC
            """;

    private static final String DAILY_PRODUCT_DELTAS_SQL = """
            SELECT
                (sm.created_at AT TIME ZONE 'UTC')::DATE AS movement_date,
                sm.product_id,
                COALESCE(SUM(sm.quantity_change), 0)::INTEGER AS net_change,
                COALESCE(SUM(sm.quantity_change) FILTER (WHERE sm.quantity_change > 0), 0)::INTEGER AS in_qty,
                COALESCE(SUM(ABS(sm.quantity_change)) FILTER (WHERE sm.movement_type = 'OUT_ISSUE'), 0)::INTEGER AS out_qty
            FROM stock_movements sm
            INNER JOIN products p ON p.id = sm.product_id
            WHERE p.is_active = TRUE
              AND sm.created_at >= ?
              AND sm.created_at < ?
            GROUP BY (sm.created_at AT TIME ZONE 'UTC')::DATE, sm.product_id
            ORDER BY movement_date ASC, sm.product_id ASC
            """;

    private final JdbcTemplate jdbcTemplate;

    public DashboardService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(Integer rawDays, UserPrincipal currentUser) {
        int chartDays = clampChartDays(rawDays);
        boolean includeCostValues = currentUser != null && currentUser.getRole() == Role.ADMIN;

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate last7dStart = today.minusDays(6L);
        LocalDate chartStartDate = today.minusDays(chartDays - 1L);

        ProductMetrics productMetrics = queryProductMetrics(includeCostValues);
        DocumentCounts receiptCounts = queryDocumentCounts(RECEIPT_COUNTS_SQL, today, last7dStart);
        DocumentCounts issueCounts = queryDocumentCounts(ISSUE_COUNTS_SQL, today, last7dStart);
        List<DailyMovementPoint> dailyMovements = queryDailyMovements(chartStartDate, today, chartDays, includeCostValues);
        List<UrgentProductItem> topUrgentProducts = queryTopUrgentProducts();

        return new DashboardSummaryResponse(
                productMetrics.totalActiveProducts(),
                productMetrics.lowStockCount(),
                productMetrics.outOfStockCount(),
                productMetrics.totalInventoryUnits(),
                productMetrics.totalInventoryCostValue(),
                receiptCounts.todayCount(),
                issueCounts.todayCount(),
                receiptCounts.last7dCount(),
                issueCounts.last7dCount(),
                chartDays,
                dailyMovements,
                topUrgentProducts
        );
    }

    @Transactional(readOnly = true)
    public WarehouseReplayResponse getWarehouseReplay(Integer rawDays) {
        int days = clampReplayDays(rawDays);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate startDate = today.minusDays(days - 1L);

        List<LocalDate> timelineDates = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            timelineDates.add(startDate.plusDays(i));
        }

        List<ReplayProductItem> products = jdbcTemplate.query(
                ACTIVE_PRODUCTS_FOR_REPLAY_SQL,
                (rs, rowNum) -> new ReplayProductItem(
                        rs.getLong("id"),
                        rs.getString("sku"),
                        rs.getString("name"),
                        rs.getString("category"),
                        rs.getString("unit"),
                        rs.getInt("current_stock"),
                        rs.getInt("min_stock_threshold")
                )
        );

        OffsetDateTime startInstant = startDate.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
        OffsetDateTime endExclusiveInstant = today.plusDays(1L).atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();

        List<DailyProductDelta> dailyDeltas = jdbcTemplate.query(
                DAILY_PRODUCT_DELTAS_SQL,
                (rs, rowNum) -> new DailyProductDelta(
                        rs.getObject("movement_date", LocalDate.class),
                        rs.getLong("product_id"),
                        rs.getInt("net_change"),
                        rs.getInt("in_qty"),
                        rs.getInt("out_qty")
                ),
                Timestamp.from(startInstant.toInstant()),
                Timestamp.from(endExclusiveInstant.toInstant())
        );

        return new WarehouseReplayResponse(
                days,
                startDate,
                today,
                timelineDates,
                products,
                dailyDeltas
        );
    }

    private int clampChartDays(Integer rawDays) {
        int requested = rawDays != null ? rawDays : DEFAULT_CHART_DAYS;
        return Math.max(MIN_CHART_DAYS, Math.min(MAX_CHART_DAYS, requested));
    }

    private int clampReplayDays(Integer rawDays) {
        int requested = rawDays != null ? rawDays : MAX_CHART_DAYS;
        return Math.max(MIN_CHART_DAYS, Math.min(MAX_CHART_DAYS, requested));
    }

    private ProductMetrics queryProductMetrics(boolean includeCostValues) {
        return jdbcTemplate.queryForObject(PRODUCT_METRICS_SQL, (rs, rowNum) -> {
            BigDecimal costValue = includeCostValues
                    ? InventorySupport.normalizeMoney(rs.getBigDecimal("total_inventory_cost_value"))
                    : null;
            return new ProductMetrics(
                    rs.getLong("total_active_products"),
                    rs.getLong("low_stock_count"),
                    rs.getLong("out_of_stock_count"),
                    rs.getLong("total_inventory_units"),
                    costValue
            );
        });
    }

    private DocumentCounts queryDocumentCounts(String sql, LocalDate today, LocalDate last7dStart) {
        Date todaySql = Date.valueOf(today);
        Date last7dStartSql = Date.valueOf(last7dStart);
        return jdbcTemplate.queryForObject(
                sql,
                (rs, rowNum) -> new DocumentCounts(
                        rs.getLong("today_count"),
                        rs.getLong("last_7d_count")
                ),
                todaySql,
                last7dStartSql,
                todaySql
        );
    }

    private List<DailyMovementPoint> queryDailyMovements(
            LocalDate startDate,
            LocalDate today,
            int chartDays,
            boolean includeCostValues
    ) {
        OffsetDateTime startInstant = startDate.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
        OffsetDateTime endExclusiveInstant = today.plusDays(1L).atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();

        Map<LocalDate, DailyMovementPoint> byDate = new HashMap<>();
        jdbcTemplate.query(
                DAILY_MOVEMENTS_SQL,
                rs -> {
                    LocalDate date = rs.getDate("movement_date").toLocalDate();
                    BigDecimal inValue = includeCostValues
                            ? InventorySupport.normalizeMoney(rs.getBigDecimal("total_in_value"))
                            : null;
                    BigDecimal outValue = InventorySupport.normalizeMoney(rs.getBigDecimal("total_out_value"));
                    byDate.put(date, new DailyMovementPoint(
                            date,
                            rs.getInt("total_in_qty"),
                            rs.getInt("total_out_qty"),
                            inValue,
                            outValue
                    ));
                },
                Timestamp.from(startInstant.toInstant()),
                Timestamp.from(endExclusiveInstant.toInstant())
        );

        List<DailyMovementPoint> series = new ArrayList<>(chartDays);
        BigDecimal zeroInValue = includeCostValues ? ZERO_MONEY : null;
        for (int i = 0; i < chartDays; i++) {
            LocalDate date = startDate.plusDays(i);
            DailyMovementPoint existing = byDate.get(date);
            series.add(existing != null
                    ? existing
                    : new DailyMovementPoint(date, 0, 0, zeroInValue, ZERO_MONEY));
        }
        return series;
    }

    private List<UrgentProductItem> queryTopUrgentProducts() {
        return jdbcTemplate.query(
                TOP_URGENT_PRODUCTS_SQL,
                (rs, rowNum) -> new UrgentProductItem(
                        rs.getLong("product_id"),
                        rs.getString("sku"),
                        rs.getString("product_name"),
                        rs.getString("unit"),
                        rs.getInt("current_stock"),
                        rs.getInt("min_stock_threshold"),
                        rs.getInt("sold_7d"),
                        rs.getInt("sold_30d")
                ),
                TOP_URGENT_LIMIT
        );
    }

    private record ProductMetrics(
            long totalActiveProducts,
            long lowStockCount,
            long outOfStockCount,
            long totalInventoryUnits,
            BigDecimal totalInventoryCostValue
    ) {
    }

    private record DocumentCounts(long todayCount, long last7dCount) {
    }
}
