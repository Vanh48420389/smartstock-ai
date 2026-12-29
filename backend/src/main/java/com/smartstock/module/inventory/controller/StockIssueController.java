package com.smartstock.module.inventory.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.PageResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.inventory.dto.CancelDocumentRequest;
import com.smartstock.module.inventory.dto.IssueCreateRequest;
import com.smartstock.module.inventory.dto.IssueResponse;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.IssueType;
import com.smartstock.module.inventory.service.StockIssueService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * REST controller exposing outbound stock issue endpoints and ADMIN-only issue cancellation.
 */
@RestController
@RequestMapping("/api/v1/stock-issues")
public class StockIssueController {

    private final StockIssueService stockIssueService;

    public StockIssueController(StockIssueService stockIssueService) {
        this.stockIssueService = stockIssueService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<IssueResponse>>> listIssues(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) IssueType issueType,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        PageResponse<IssueResponse> result = stockIssueService.listIssues(
                keyword,
                issueType,
                status,
                fromDate,
                toDate,
                page,
                size,
                sort
        );
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu xuất kho thành công"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<IssueResponse>> getIssue(@PathVariable Long id) {
        IssueResponse issue = stockIssueService.getIssueById(id);
        return ResponseEntity.ok(ApiResponse.ok(issue, "Lấy chi tiết phiếu xuất kho thành công"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<IssueResponse>> createIssue(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody IssueCreateRequest request
    ) {
        IssueResponse created = stockIssueService.createIssue(request, currentUser);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Xuất kho thành công"));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<IssueResponse>> cancelIssue(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelDocumentRequest request
    ) {
        IssueResponse cancelled = stockIssueService.cancelIssue(id, request, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(cancelled, "Hủy phiếu xuất kho và hoàn tồn thành công"));
    }
}
