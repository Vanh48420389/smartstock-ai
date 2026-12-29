package com.smartstock.module.inventory.repository;

import com.smartstock.module.inventory.entity.StockReceipt;
import com.smartstock.module.inventory.entity.StockReceiptItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link StockReceipt} persistence, pessimistic state transitions, and N+1-free queries.
 */
public interface StockReceiptRepository extends JpaRepository<StockReceipt, Long>, JpaSpecificationExecutor<StockReceipt> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM StockReceipt r WHERE r.id = :id")
    Optional<StockReceipt> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT r FROM StockReceipt r
            JOIN FETCH r.supplier
            JOIN FETCH r.createdBy
            LEFT JOIN FETCH r.confirmedBy
            LEFT JOIN FETCH r.cancelledBy
            LEFT JOIN FETCH r.items i
            LEFT JOIN FETCH i.product
            WHERE r.id = :id
            """)
    Optional<StockReceipt> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT i FROM StockReceiptItem i
            JOIN FETCH i.product
            WHERE i.receipt.id IN :receiptIds
            ORDER BY i.id ASC
            """)
    List<StockReceiptItem> findItemsWithProductByReceiptIds(@Param("receiptIds") List<Long> receiptIds);

    @Override
    @EntityGraph(attributePaths = {"supplier", "createdBy", "confirmedBy", "cancelledBy"})
    Page<StockReceipt> findAll(Specification<StockReceipt> spec, Pageable pageable);
}
