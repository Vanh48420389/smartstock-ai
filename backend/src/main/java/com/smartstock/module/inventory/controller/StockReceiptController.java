package com.smartstock.module.inventory.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.PageResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.inventory.dto.CancelDocumentRequest;
import com.smartstock.module.inventory.dto.ReceiptConfirmRequest;
import com.smartstock.module.inventory.dto.ReceiptCreateRequest;
import com.smartstock.module.inventory.dto.ReceiptResponse;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.service.StockReceiptService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * REST controller exposing stock receipt workflows (list, detail, draft/confirm creation, confirm, cancel).
 */
@RestController
@RequestMapping("/api/v1/stock-receipts")
public class StockReceiptController {

    private final StockReceiptService stockReceiptService;

    public StockReceiptController(StockReceiptService stockReceiptService) {
        this.stockReceiptService = stockReceiptService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ReceiptResponse>>> listReceipts(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(required = false) ReceiptSource source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        PageResponse<ReceiptResponse> result = stockReceiptService.listReceipts(
                keyword,
                supplierId,
                status,
                source,
                fromDate,
                toDate,
                page,
                size,
                sort
        );
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu nhập kho thành công"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ReceiptResponse>> getReceipt(@PathVariable Long id) {
        ReceiptResponse receipt = stockReceiptService.getReceiptById(id);
        return ResponseEntity.ok(ApiResponse.ok(receipt, "Lấy chi tiết phiếu nhập kho thành công"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ReceiptResponse>> createReceipt(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody ReceiptCreateRequest request
    ) {
        ReceiptResponse created = stockReceiptService.createReceipt(request, ReceiptSource.MANUAL, null, currentUser);
        String message = request.shouldConfirmImmediately()
                ? "Tạo và xác nhận phiếu nhập kho thành công"
                : "Tạo phiếu nhập kho nháp thành công";
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, message));
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<ApiResponse<ReceiptResponse>> confirmReceipt(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long id,
            @RequestBody(required = false) ReceiptConfirmRequest request
    ) {
        ReceiptResponse confirmed = stockReceiptService.confirmReceipt(id, request, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(confirmed, "Xác nhận phiếu nhập kho thành công"));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<ReceiptResponse>> cancelReceipt(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelDocumentRequest request
    ) {
        ReceiptResponse cancelled = stockReceiptService.cancelReceipt(id, request, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(cancelled, "Hủy phiếu nhập kho thành công"));
    }
}
