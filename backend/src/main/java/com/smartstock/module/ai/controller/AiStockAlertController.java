package com.smartstock.module.ai.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.ai.dto.AlertStatusUpdateResponse;
import com.smartstock.module.ai.dto.AnalyzeStockAlertsRequest;
import com.smartstock.module.ai.dto.StockAlertAnalysisResponse;
import com.smartstock.module.ai.dto.UpdateAlertStatusRequest;
import com.smartstock.module.ai.entity.AlertStatus;
import com.smartstock.module.ai.service.AiStockAlertService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing AI Feature 2 low-stock velocity analytics, cached batch reads,
 * on-demand LLM analysis with rate-limiting and rule-based fallback, and alert status updates.
 */
@RestController
@RequestMapping("/api/v1/ai/stock-alerts")
public class AiStockAlertController {

    private final AiStockAlertService aiStockAlertService;

    public AiStockAlertController(AiStockAlertService aiStockAlertService) {
        this.aiStockAlertService = aiStockAlertService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<StockAlertAnalysisResponse>> getLatestStockAlerts(
            @RequestParam(required = false) AlertStatus status
    ) {
        StockAlertAnalysisResponse response = aiStockAlertService.getLatestAlerts(status);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy danh sách cảnh báo tồn kho thành công"));
    }

    @PostMapping("/analyze")
    public ResponseEntity<ApiResponse<StockAlertAnalysisResponse>> analyzeStockAlerts(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody(required = false) AnalyzeStockAlertsRequest request
    ) {
        StockAlertAnalysisResponse response = aiStockAlertService.analyzeStockAlerts(request, currentUser);
        String message = response.fromCache()
                ? "Trả về kết quả phân tích cảnh báo tồn kho từ bộ nhớ đệm"
                : "Phân tích cảnh báo tồn kho hoàn tất";
        return ResponseEntity.ok(ApiResponse.ok(response, message));
    }

    @PatchMapping("/{alertId}/status")
    public ResponseEntity<ApiResponse<AlertStatusUpdateResponse>> updateAlertStatus(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long alertId,
            @Valid @RequestBody UpdateAlertStatusRequest request
    ) {
        AlertStatusUpdateResponse response = aiStockAlertService.updateAlertStatus(
                alertId,
                request.alertStatus(),
                currentUser
        );
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật trạng thái cảnh báo thành công"));
    }
}
