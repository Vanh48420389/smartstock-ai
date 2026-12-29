package com.smartstock.module.auth.service;

import com.smartstock.common.api.PageResponse;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.common.util.PaginationUtils;
import com.smartstock.module.auth.dto.CreateUserRequest;
import com.smartstock.module.auth.dto.UpdateUserStatusRequest;
import com.smartstock.module.auth.dto.UserDto;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Admin-only user account management service enforcing RBAC and duplicate/self-deactivation invariants.
 */
@Service
public class UserAdminService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "username", "fullName", "role", "isActive", "lastLoginAt", "createdAt"
    );
    private static final String DEFAULT_SORT = "createdAt,desc";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAdminService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserDto> listUsers(UserPrincipal currentUser, int page, int size, String sort) {
        requireAdmin(currentUser);
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Page<UserDto> usersPage = userRepository.findAll(pageable).map(UserDto::from);
        return PageResponse.from(usersPage);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserDto createUser(UserPrincipal currentUser, CreateUserRequest request) {
        requireAdmin(currentUser);

        String username = request.username().trim();
        String fullName = request.fullName().trim();
        String email = normalizeNullableEmail(request.email());
        Role role = request.role() != null ? request.role() : Role.STAFF;

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Tên đăng nhập đã tồn tại");
        }
        if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Email đã được sử dụng");
        }

        User user = new User(
                username,
                passwordEncoder.encode(request.password()),
                fullName,
                email,
                role,
                true
        );
        User saved = userRepository.save(user);
        return UserDto.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserDto updateUserStatus(UserPrincipal currentUser, Long targetUserId, UpdateUserStatusRequest request) {
        requireAdmin(currentUser);

        if (currentUser.getId().equals(targetUserId) && Boolean.FALSE.equals(request.isActive())) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Không thể tự vô hiệu hóa tài khoản quản trị đang đăng nhập"
            );
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy tài khoản người dùng"
                ));

        target.setActive(request.isActive());
        User saved = userRepository.save(target);
        return UserDto.from(saved);
    }

    private void requireAdmin(UserPrincipal currentUser) {
        if (currentUser == null || currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
        }
    }

    private String normalizeNullableEmail(String rawEmail) {
        if (rawEmail == null) {
            return null;
        }
        String trimmed = rawEmail.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
