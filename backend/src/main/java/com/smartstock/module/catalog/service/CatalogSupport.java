package com.smartstock.module.catalog.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.UserPrincipal;
import com.smartstock.module.auth.entity.Role;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Package-private helper methods shared across catalog services.
 */
final class CatalogSupport {

    private CatalogSupport() {
    }

    static String normalizeUpperCode(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    static String normalizeNullable(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static void requireAdmin(UserPrincipal currentUser) {
        if (currentUser == null || currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
        }
    }

    static Pageable toNativePageable(Pageable safePageable, Map<String, String> sortColumnMap, String defaultColumn) {
        List<Sort.Order> mappedOrders = safePageable.getSort().stream()
                .map(order -> new Sort.Order(
                        order.getDirection(),
                        sortColumnMap.getOrDefault(order.getProperty(), defaultColumn)
                ))
                .toList();
        return PageRequest.of(safePageable.getPageNumber(), safePageable.getPageSize(), Sort.by(mappedOrders));
    }
}
