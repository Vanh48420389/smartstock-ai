package com.smartstock.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Safe pagination and sort builder enforcing page size caps and whitelisted sort properties.
 */
public final class PaginationUtils {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private PaginationUtils() {
    }

    public static Pageable buildPageable(
            int page,
            int size,
            String sort,
            Set<String> allowedSortFields,
            String defaultSort
    ) {
        int safePage = Math.max(0, page);
        int safeSize = clampSize(size);
        Sort resolvedSort = resolveSort(sort, allowedSortFields, defaultSort);
        return PageRequest.of(safePage, safeSize, resolvedSort);
    }

    private static int clampSize(int size) {
        if (size <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private static Sort resolveSort(String sort, Set<String> allowedSortFields, String defaultSort) {
        if (allowedSortFields != null && !allowedSortFields.isEmpty()) {
            Sort parsed = parseSort(sort, allowedSortFields);
            if (parsed != null) {
                return parsed;
            }
        }
        Sort fallback = parseSort(defaultSort, null);
        return fallback != null ? fallback : Sort.unsorted();
    }

    private static Sort parseSort(String sortExpr, Set<String> allowedSortFields) {
        if (sortExpr == null || sortExpr.isBlank()) {
            return null;
        }
        String[] parts = sortExpr.split(",", -1);
        if (parts.length == 0) {
            return null;
        }
        String field = parts[0].trim();
        if (field.isEmpty()) {
            return null;
        }
        if (allowedSortFields != null && !allowedSortFields.contains(field)) {
            return null;
        }
        Sort.Direction direction = parseDirection(parts.length > 1 ? parts[1] : null);
        return Sort.by(direction, field);
    }

    private static Sort.Direction parseDirection(String rawDirection) {
        if (rawDirection != null && "desc".equalsIgnoreCase(rawDirection.trim())) {
            return Sort.Direction.DESC;
        }
        return Sort.Direction.ASC;
    }
}
