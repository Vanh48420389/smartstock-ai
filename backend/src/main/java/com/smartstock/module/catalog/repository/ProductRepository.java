package com.smartstock.module.catalog.repository;

import com.smartstock.module.catalog.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link Product} persistence, pessimistic locking for inventory operations, and PostgreSQL fuzzy search.
 */
public interface ProductRepository extends JpaRepository<Product, Long> {

    interface ProductSimilarityProjection {
        Long getId();

        String getSku();

        String getName();

        String getUnit();

        Integer getCurrentStock();

        BigDecimal getImportPrice();

        Double getScore();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id ASC")
    List<Product> findAllByIdInOrderByIdAscForUpdate(@Param("ids") List<Long> ids);

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsBySkuIgnoreCaseAndIdNot(String sku, Long id);

    boolean existsByBarcode(String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, Long id);

    @Query("SELECT p FROM Product p WHERE p.isActive = TRUE AND UPPER(p.sku) = UPPER(:sku)")
    Optional<Product> findActiveBySkuIgnoreCase(@Param("sku") String sku);

    @Query("SELECT p FROM Product p WHERE p.isActive = TRUE AND p.barcode = :barcode")
    Optional<Product> findActiveByBarcode(@Param("barcode") String barcode);

    @Query(
            value = """
                    SELECT p.id AS id,
                           p.sku AS sku,
                           p.name AS name,
                           p.unit AS unit,
                           p.current_stock AS currentStock,
                           p.import_price AS importPrice,
                           CAST(similarity(unaccent(LOWER(p.name)), unaccent(LOWER(CAST(:rawName AS TEXT)))) AS DOUBLE PRECISION) AS score
                    FROM products p
                    WHERE p.is_active = TRUE
                      AND similarity(unaccent(LOWER(p.name)), unaccent(LOWER(CAST(:rawName AS TEXT)))) >= :minScore
                    ORDER BY score DESC, p.id ASC
                    LIMIT :limit
                    """,
            nativeQuery = true
    )
    List<ProductSimilarityProjection> findTopActiveByNameSimilarity(
            @Param("rawName") String rawName,
            @Param("minScore") double minScore,
            @Param("limit") int limit
    );

    @Query(
            value = """
                    SELECT p.*
                    FROM products p
                    WHERE (:includeInactive = TRUE OR p.is_active = TRUE)
                      AND (CAST(:category AS TEXT) IS NULL OR LOWER(p.category) = LOWER(CAST(:category AS TEXT)))
                      AND (:lowStockOnly = FALSE OR p.current_stock <= p.min_stock_threshold)
                      AND (
                          CAST(:keyword AS TEXT) IS NULL
                          OR p.sku ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR COALESCE(p.barcode, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR p.name ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR unaccent(p.name) ILIKE unaccent('%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%') ESCAPE '!'
                          OR (
                              LENGTH(CAST(:keyword AS TEXT)) >= 3
                              AND word_similarity(unaccent(LOWER(CAST(:keyword AS TEXT))), unaccent(LOWER(p.name))) >= 0.6
                          )
                      )
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM products p
                    WHERE (:includeInactive = TRUE OR p.is_active = TRUE)
                      AND (CAST(:category AS TEXT) IS NULL OR LOWER(p.category) = LOWER(CAST(:category AS TEXT)))
                      AND (:lowStockOnly = FALSE OR p.current_stock <= p.min_stock_threshold)
                      AND (
                          CAST(:keyword AS TEXT) IS NULL
                          OR p.sku ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR COALESCE(p.barcode, '') ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR p.name ILIKE '%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%' ESCAPE '!'
                          OR unaccent(p.name) ILIKE unaccent('%' || replace(replace(replace(CAST(:keyword AS TEXT), '!', '!!'), '%', '!%'), '_', '!_') || '%') ESCAPE '!'
                          OR (
                              LENGTH(CAST(:keyword AS TEXT)) >= 3
                              AND word_similarity(unaccent(LOWER(CAST(:keyword AS TEXT))), unaccent(LOWER(p.name))) >= 0.6
                          )
                      )
                    """,
            nativeQuery = true
    )
    Page<Product> searchProducts(
            @Param("keyword") String keyword,
            @Param("category") String category,
            @Param("lowStockOnly") boolean lowStockOnly,
            @Param("includeInactive") boolean includeInactive,
            Pageable pageable
    );
}
