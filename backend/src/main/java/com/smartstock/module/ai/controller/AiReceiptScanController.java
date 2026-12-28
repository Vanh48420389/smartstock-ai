package com.smartstock.module.ai.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.PageResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.ai.dto.AiReceiptConfirmRequest;
import com.smartstock.module.ai.dto.AiScanLogSummaryResponse;
import com.smartstock.module.ai.dto.ReceiptScanPreviewResponse;
import com.smartstock.module.ai.entity.AiScanStatus;
import com.smartstock.module.ai.service.AiReceiptScanService;
import com.smartstock.module.ai.service.AiReceiptScanService.ScanImagePayload;
import com.smartstock.module.inventory.dto.ReceiptResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST controller exposing AI Vision receipt scanning, HITL draft review, image retrieval,
 * confirmation into stock receipts, rejection, and RBAC-scoped scan history logs.
 */
@RestController
@Validated
@RequestMapping("/api/v1/ai/receipts")
public class AiReceiptScanController {

    private final AiReceiptScanService aiReceiptScanService;

    public AiReceiptScanController(AiReceiptScanService aiReceiptScanService) {
        this.aiReceiptScanService = aiReceiptScanService;
    }

    public record RejectScanRequest(
            @Size(max = 500, message = "Lý do từ chối tối đa 500 ký tự")
            String reason
    ) {
    }

    @PostMapping(value = "/scan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReceiptScanPreviewResponse>> scanInvoice(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "note", required = false)
            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
            String note
    ) {
        ReceiptScanPreviewResponse preview = aiReceiptScanService.scanInvoice(file, note, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(
                preview,
                "Trích xuất hóa đơn thành công. Vui lòng kiểm tra và đối khớp sản phẩm trước khi xác nhận."
        ));
    }

    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<PageResponse<AiScanLogSummaryResponse>>> listScanLogs(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestParam(required = false) AiScanStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        PageResponse<AiScanLogSummaryResponse> result = aiReceiptScanService.listScanLogs(
                status,
                page,
                size,
                sort,
                currentUser
        );
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy lịch sử quét hóa đơn AI thành công"));
    }

    @GetMapping("/{scanLogId}")
    public ResponseEntity<ApiResponse<ReceiptScanPreviewResponse>> getScanPreview(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long scanLogId
    ) {
        ReceiptScanPreviewResponse preview = aiReceiptScanService.getScanPreview(scanLogId, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(preview, "Lấy bản nháp quét hóa đơn thành công"));
    }

    @GetMapping("/{scanLogId}/image")
    public ResponseEntity<byte[]> getScanImage(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long scanLogId
    ) {
        ScanImagePayload image = aiReceiptScanService.getScanImage(scanLogId, currentUser);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.mimeType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(image.bytes());
    }

    @PostMapping("/{scanLogId}/confirm")
    public ResponseEntity<ApiResponse<ReceiptResponse>> confirmScan(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long scanLogId,
            @Valid @RequestBody AiReceiptConfirmRequest request
    ) {
        ReceiptResponse created = aiReceiptScanService.confirmScan(scanLogId, request, currentUser);
        String message = Boolean.TRUE.equals(request.saveAsDraft())
                ? "Lưu nháp phiếu nhập từ AI Scan thành công"
                : "Xác nhận phiếu nhập từ AI Scan thành công và đã cập nhật tồn kho";
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, message));
    }

    @PostMapping("/{scanLogId}/reject")
    public ResponseEntity<ApiResponse<AiScanLogSummaryResponse>> rejectScan(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long scanLogId,
            @Valid @RequestBody(required = false) RejectScanRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        AiScanLogSummaryResponse rejected = aiReceiptScanService.rejectScan(scanLogId, reason, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(rejected, "Hủy bỏ bản nháp quét hóa đơn AI thành công"));
    }
}
