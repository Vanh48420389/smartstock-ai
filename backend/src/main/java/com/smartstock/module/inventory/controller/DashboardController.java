package com.smartstock.module.inventory.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.inventory.dto.DashboardSummaryResponse;
import com.smartstock.module.inventory.dto.WarehouseReplayResponse;
import com.smartstock.module.inventory.service.DashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing warehouse dashboard KPI summaries and chart series.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<DashboardSummaryResponse>> getSummary(
            @RequestParam(defaultValue = "14") Integer days,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        DashboardSummaryResponse summary = dashboardService.getSummary(days, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(summary, "Lấy dữ liệu tổng quan kho thành công"));
    }

    @GetMapping("/warehouse-replay")
    public ResponseEntity<ApiResponse<WarehouseReplayResponse>> getWarehouseReplay(
            @RequestParam(defaultValue = "30") Integer days
    ) {
        WarehouseReplayResponse replay = dashboardService.getWarehouseReplay(days);
        return ResponseEntity.ok(ApiResponse.ok(replay, "Lấy dữ liệu mô phỏng kho 3D thành công"));
    }
}
