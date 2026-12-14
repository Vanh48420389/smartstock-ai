package com.smartstock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SmartStockContextIntegrationTest {

    private final JdbcTemplate jdbcTemplate;
    private final TestRestTemplate restTemplate;

    @Autowired
    SmartStockContextIntegrationTest(JdbcTemplate jdbcTemplate, TestRestTemplate restTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.restTemplate = restTemplate;
    }

    @Test
    void contextBootsAndFlywayV1MigratesAllTablesViewsAndSequences() {
        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """,
                String.class
        );

        assertThat(tables).contains(
                "users",
                "suppliers",
                "products",
                "ai_scan_logs",
                "stock_receipts",
                "stock_receipt_items",
                "stock_issues",
                "stock_issue_items",
                "stock_movements",
                "ai_stock_alerts"
        );

        List<String> views = jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.views
                WHERE table_schema = 'public'
                """,
                String.class
        );
        assertThat(views).contains("v_product_sales_velocity_30d");

        List<String> sequences = jdbcTemplate.queryForList(
                """
                SELECT sequence_name
                FROM information_schema.sequences
                WHERE sequence_schema = 'public'
                """,
                String.class
        );
        assertThat(sequences).contains("seq_stock_receipt_code", "seq_stock_issue_code");
    }

    @Test
    void actuatorHealth_returns200Up_andAttachesTraceIdHeader() {
        ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                "/actuator/health",
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<>() {}
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo("UP");
        assertThat(response.getHeaders().getFirst("X-Trace-Id")).isNotBlank();
    }
}
