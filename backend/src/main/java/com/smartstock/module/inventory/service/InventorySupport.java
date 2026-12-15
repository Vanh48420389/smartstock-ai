package com.smartstock.module.inventory.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Package-private utility helpers shared across inventory services.
 */
final class InventorySupport {

    private InventorySupport() {
    }

    static BigDecimal normalizeMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal computeLineTotal(BigDecimal unitPrice, int quantity) {
        return normalizeMoney(unitPrice)
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
    }

    static String normalizeNullable(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static String escapeLikePattern(String lowercaseValue) {
        return lowercaseValue
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
    }

    static User requireActiveUser(UserPrincipal currentUser, UserRepository userRepository) {
        if (currentUser == null || currentUser.getId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Chưa xác thực hoặc phiên đăng nhập đã hết hạn");
        }
        User user = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Tài khoản không tồn tại hoặc phiên đăng nhập không hợp lệ"
                ));
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Tài khoản đã bị vô hiệu hóa");
        }
        return user;
    }

    static void requireAdmin(UserPrincipal currentUser) {
        if (currentUser == null || currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
        }
    }
}
