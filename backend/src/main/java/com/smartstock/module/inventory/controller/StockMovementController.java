package com.smartstock.module.inventory.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.PageResponse;
import com.smartstock.module.inventory.dto.StockMovementResponse;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.service.StockMovementService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * REST controller for querying the append-only {@code stock_movements} ledger.
 */
@RestController
@RequestMapping("/api/v1/stock-movements")
public class StockMovementController {

    private final StockMovementService stockMovementService;

    public StockMovementController(StockMovementService stockMovementService) {
        this.stockMovementService = stockMovementService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<StockMovementResponse>>> listMovements(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        PageResponse<StockMovementResponse> result = stockMovementService.listMovements(
                productId,
                movementType,
                fromDate,
                toDate,
                page,
                size,
                sort
        );
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy lịch sử biến động tồn kho thành công"));
    }
}
