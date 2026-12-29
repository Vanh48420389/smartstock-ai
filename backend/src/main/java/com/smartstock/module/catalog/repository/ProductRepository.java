package com.smartstock.module.catalog.repository;

import com.smartstock.module.catalog.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for {@link Product} persistence, pessimistic locking for inventory operations, and PostgreSQL fuzzy search.
 */
public interface ProductRepository extends JpaRepository<Product, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id ASC")
    List<Product> findAllByIdInOrderByIdAscForUpdate(@Param("ids") List<Long> ids);

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsBySkuIgnoreCaseAndIdNot(String sku, Long id);

    boolean existsByBarcode(String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, Long id);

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
