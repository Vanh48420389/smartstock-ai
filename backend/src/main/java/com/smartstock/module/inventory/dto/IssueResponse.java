package com.smartstock.module.inventory.dto;

import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.IssueType;
import com.smartstock.module.inventory.entity.StockIssue;
import com.smartstock.module.inventory.entity.StockIssueItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Response DTO for an outbound stock issue header and its line items.
 */
public record IssueResponse(
        Long id,
        String issueCode,
        IssueType issueType,
        String customerName,
        String customerPhone,
        LocalDate issueDate,
        DocumentStatus status,
        BigDecimal totalAmount,
        String note,
        String createdBy,
        String confirmedBy,
        OffsetDateTime confirmedAt,
        String cancelledBy,
        OffsetDateTime cancelledAt,
        String cancelReason,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<IssueItemResponse> items
) {
    public static IssueResponse from(StockIssue issue) {
        return from(issue, issue.getItems());
    }

    public static IssueResponse from(StockIssue issue, List<StockIssueItem> issueItems) {
        List<IssueItemResponse> itemResponses = issueItems == null
                ? List.of()
                : issueItems.stream().map(IssueItemResponse::from).toList();

        return new IssueResponse(
                issue.getId(),
                issue.getIssueCode(),
                issue.getIssueType(),
                issue.getCustomerName(),
                issue.getCustomerPhone(),
                issue.getIssueDate(),
                issue.getStatus(),
                scaleMoney(issue.getTotalAmount()),
                issue.getNote(),
                issue.getCreatedBy() != null ? issue.getCreatedBy().getFullName() : null,
                issue.getConfirmedBy() != null ? issue.getConfirmedBy().getFullName() : null,
                issue.getConfirmedAt(),
                issue.getCancelledBy() != null ? issue.getCancelledBy().getFullName() : null,
                issue.getCancelledAt(),
                issue.getCancelReason(),
                issue.getCreatedAt(),
                issue.getUpdatedAt(),
                itemResponses
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
