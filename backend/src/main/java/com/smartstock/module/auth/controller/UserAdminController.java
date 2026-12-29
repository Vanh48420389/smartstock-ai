package com.smartstock.module.auth.controller;

import com.smartstock.common.api.ApiResponse;
import com.smartstock.common.api.PageResponse;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.auth.dto.CreateUserRequest;
import com.smartstock.module.auth.dto.UpdateUserStatusRequest;
import com.smartstock.module.auth.dto.UserDto;
import com.smartstock.module.auth.service.UserAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
 * Admin-only REST endpoints for listing, creating, and toggling user accounts.
 */
@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

    private final UserAdminService userAdminService;

    public UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<UserDto>>> listUsers(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        PageResponse<UserDto> result = userAdminService.listUsers(currentUser, page, size, sort);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách tài khoản thành công"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<UserDto>> createUser(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody CreateUserRequest request
    ) {
        UserDto created = userAdminService.createUser(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Tạo tài khoản thành công"));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<UserDto>> updateUserStatus(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request
    ) {
        UserDto updated = userAdminService.updateUserStatus(currentUser, id, request);
        return ResponseEntity.ok(ApiResponse.ok(updated, "Cập nhật trạng thái tài khoản thành công"));
    }
}
