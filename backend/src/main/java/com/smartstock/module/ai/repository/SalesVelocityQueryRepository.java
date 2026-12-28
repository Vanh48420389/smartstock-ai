package com.smartstock.module.ai.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Read-only query repository reading pre-aggregated 7-day and 30-day sales velocity metrics
 * from the PostgreSQL analytical view {@code v_product_sales_velocity_30d}.
 */
@Repository
public class SalesVelocityQueryRepository {

    private static final String SELECT_ALL_ACTIVE_VELOCITIES_SQL = """
            SELECT
                product_id,
                sku,
                product_name,
                unit,
                current_stock,
                min_stock_threshold,
                sold_7d,
                sold_30d,
                sold_prev_23d,
                avg_daily_7d,
                avg_daily_30d,
                avg_daily_prev_23d,
                last_sold_at
            FROM v_product_sales_velocity_30d
            ORDER BY product_id ASC
            """;

    private final JdbcTemplate jdbcTemplate;

    public SalesVelocityQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record SalesVelocityRow(
            Long productId,
            String sku,
            String productName,
            String unit,
            int currentStock,
            int minStockThreshold,
            int sold7d,
            int sold30d,
            int soldPrev23d,
            BigDecimal avgDaily7d,
            BigDecimal avgDaily30d,
            BigDecimal avgDailyPrev23d,
            OffsetDateTime lastSoldAt
    ) {
    }

    public List<SalesVelocityRow> findAllActiveProductVelocities() {
        return jdbcTemplate.query(SELECT_ALL_ACTIVE_VELOCITIES_SQL, (rs, rowNum) -> {
            Timestamp lastSoldTs = rs.getTimestamp("last_sold_at");
            OffsetDateTime lastSoldAt = lastSoldTs != null
                    ? lastSoldTs.toInstant().atOffset(ZoneOffset.UTC)
                    : null;
            return new SalesVelocityRow(
                    rs.getLong("product_id"),
                    rs.getString("sku"),
                    rs.getString("product_name"),
                    rs.getString("unit"),
                    rs.getInt("current_stock"),
                    rs.getInt("min_stock_threshold"),
                    rs.getInt("sold_7d"),
                    rs.getInt("sold_30d"),
                    rs.getInt("sold_prev_23d"),
                    rs.getBigDecimal("avg_daily_7d"),
                    rs.getBigDecimal("avg_daily_30d"),
                    rs.getBigDecimal("avg_daily_prev_23d"),
                    lastSoldAt
            );
        });
    }
}
