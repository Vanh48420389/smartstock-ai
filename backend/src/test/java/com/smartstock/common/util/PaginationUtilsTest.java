package com.smartstock.common.util;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PaginationUtilsTest {

    private static final Set<String> ALLOWED_FIELDS = Set.of("id", "name", "sku", "createdAt");
    private static final String DEFAULT_SORT = "createdAt,desc";

    @Test
    void buildPageable_clampsOversizedPageSizeTo100() {
        Pageable pageable = PaginationUtils.buildPageable(1, 99999, "name,asc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(pageable.getPageNumber()).isEqualTo(1);
        assertThat(pageable.getPageSize()).isEqualTo(100);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "name"));
    }

    @Test
    void buildPageable_defaultsZeroOrNegativeSizeTo20() {
        Pageable zeroSize = PaginationUtils.buildPageable(0, 0, "name,asc", ALLOWED_FIELDS, DEFAULT_SORT);
        Pageable negativeSize = PaginationUtils.buildPageable(0, -10, "name,asc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(zeroSize.getPageSize()).isEqualTo(20);
        assertThat(negativeSize.getPageSize()).isEqualTo(20);
    }

    @Test
    void buildPageable_clampsNegativePageToZero() {
        Pageable pageable = PaginationUtils.buildPageable(-5, 15, "sku,desc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(15);
    }

    @Test
    void buildPageable_fallsBackToDefaultSortWhenFieldNotWhitelisted() {
        Pageable pageable = PaginationUtils.buildPageable(0, 20, "nonExistentField,desc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    @Test
    void buildPageable_usesDefaultSortWhenSortBlankOrNull() {
        Pageable nullSort = PaginationUtils.buildPageable(0, 20, null, ALLOWED_FIELDS, DEFAULT_SORT);
        Pageable blankSort = PaginationUtils.buildPageable(0, 20, "   ", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(nullSort.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
        assertThat(blankSort.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    @Test
    void buildPageable_acceptsWhitelistedSortWithoutDirection() {
        Pageable pageable = PaginationUtils.buildPageable(0, 25, "sku", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "sku"));
    }

    @Test
    void buildPageable_acceptsWhitelistedSortWithDescDirection() {
        Pageable pageable = PaginationUtils.buildPageable(0, 25, "name,desc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "name"));
    }

    @Test
    void buildPageable_fallsBackToDefaultSortWhenSortIsCommaOnly() {
        Pageable singleComma = PaginationUtils.buildPageable(0, 20, ",", ALLOWED_FIELDS, DEFAULT_SORT);
        Pageable multiComma = PaginationUtils.buildPageable(0, 20, ",,,", ALLOWED_FIELDS, DEFAULT_SORT);
        Pageable leadingComma = PaginationUtils.buildPageable(0, 20, ",desc", ALLOWED_FIELDS, DEFAULT_SORT);

        assertThat(singleComma.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
        assertThat(multiComma.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
        assertThat(leadingComma.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
