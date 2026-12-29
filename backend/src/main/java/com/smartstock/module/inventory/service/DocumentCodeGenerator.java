package com.smartstock.module.inventory.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Generates concurrency-safe document codes ({@code PN-YYYYMMDD-XXXX}, {@code PX-YYYYMMDD-XXXX})
 * backed by PostgreSQL sequences.
 */
@Component
public class DocumentCodeGenerator {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private final JdbcTemplate jdbcTemplate;

    public DocumentCodeGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String nextReceiptCode(LocalDate documentDate) {
        Long sequence = jdbcTemplate.queryForObject("SELECT nextval('seq_stock_receipt_code')", Long.class);
        long value = sequence != null ? sequence : 1L;
        return formatCode("PN", documentDate, value);
    }

    public String nextIssueCode(LocalDate documentDate) {
        Long sequence = jdbcTemplate.queryForObject("SELECT nextval('seq_stock_issue_code')", Long.class);
        long value = sequence != null ? sequence : 1L;
        return formatCode("PX", documentDate, value);
    }

    private String formatCode(String prefix, LocalDate documentDate, long sequence) {
        LocalDate effectiveDate = documentDate != null ? documentDate : LocalDate.now(ZoneOffset.UTC);
        return String.format("%s-%s-%04d", prefix, effectiveDate.format(DATE_FORMATTER), sequence);
    }
}
