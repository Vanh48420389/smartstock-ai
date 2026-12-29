package com.smartstock.module.catalog.repository;

import com.smartstock.module.catalog.entity.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link Supplier} persistence, uniqueness validation, and PostgreSQL fuzzy search.
 */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    interface SupplierSimilarityProjection {
        Long getId();

        String getCode();

        String getName();

        Double getScore();
    }

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    @Query("""
            SELECT s FROM Supplier s
            WHERE s.isActive = TRUE
              AND s.taxCode IS NOT NULL
              AND TRIM(s.taxCode) = :taxCode
            ORDER BY s.id ASC
            """)
    List<Supplier> findActiveByExactTaxCode(@Param("taxCode") String taxCode);

    @Query(
            value = """
                    SELECT s.*
                    FROM suppliers s
                    WHERE s.is_active = TRUE
                      AND s.phone IS NOT NULL
                      AND regexp_replace(s.phone, '[^0-9]', '', 'g') = :normalizedPhone
                    ORDER BY s.id ASC
                    LIMIT 1
                    """,
            nativeQuery = true
    )
    Optional<Supplier> findFirstActiveByNormalizedPhone(@Param("normalizedPhone") String normalizedPhone);

    @Query(
            value = """
                    SELECT s.id AS id,
                           s.code AS code,
                           s.name AS name,
                           CAST(similarity(unaccent(LOWER(s.name)), unaccent(LOWER(CAST(:rawName AS TEXT)))) AS DOUBLE PRECISION) AS score
                    FROM suppliers s
                    WHERE s.is_active = TRUE
                      AND similarity(unaccent(LOWER(s.name)), unaccent(LOWER(CAST(:rawName AS TEXT)))) >= :minScore
                    ORDER BY score DESC, s.id ASC
                    LIMIT :limit
                    """,
            nativeQuery = true
    )
    List<SupplierSimilarityProjection> findTopActiveByNameSimilarity(
            @Param("rawName") String rawName,
            @Param("minScore") double minScore,
            @Param("limit") int limit
    );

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
