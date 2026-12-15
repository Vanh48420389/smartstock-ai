package com.smartstock.module.catalog.repository;

import com.smartstock.module.catalog.entity.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link Supplier} persistence, uniqueness validation, and PostgreSQL fuzzy search.
 */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    @Query(
            value = """
                    SELECT s.*
                    FROM suppliers s
                    WHERE (:includeInactive = TRUE OR s.is_active = TRUE)
                      AND (
                          CAST(:keyword AS TEXT) IS NULL
                          OR s.code ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR s.name ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR unaccent(s.name) ILIKE unaccent('%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%') ESCAPE '!'
                          OR COALESCE(s.phone, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR COALESCE(s.tax_code, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR (
                              LENGTH(CAST(:keyword AS TEXT)) >= 3
                              AND word_similarity(unaccent(LOWER(CAST(:keyword AS TEXT))), unaccent(LOWER(s.name))) >= 0.6
                          )
                      )
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM suppliers s
                    WHERE (:includeInactive = TRUE OR s.is_active = TRUE)
                      AND (
                          CAST(:keyword AS TEXT) IS NULL
                          OR s.code ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR s.name ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR unaccent(s.name) ILIKE unaccent('%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%') ESCAPE '!'
                          OR COALESCE(s.phone, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR COALESCE(s.tax_code, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR (
                              LENGTH(CAST(:keyword AS TEXT)) >= 3
                              AND word_similarity(unaccent(LOWER(CAST(:keyword AS TEXT))), unaccent(LOWER(s.name))) >= 0.6
                          )
                      )
                    """,
            nativeQuery = true
    )
    Page<Supplier> searchSuppliers(
            @Param("keyword") String keyword,
            @Param("includeInactive") boolean includeInactive,
            Pageable pageable
    );
}
