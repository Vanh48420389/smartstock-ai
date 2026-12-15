package com.smartstock.module.inventory.repository;

import com.smartstock.module.inventory.entity.StockIssue;
import com.smartstock.module.inventory.entity.StockIssueItem;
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
 * Repository for {@link StockIssue} persistence, pessimistic cancellation locks, and N+1-free queries.
 */
public interface StockIssueRepository extends JpaRepository<StockIssue, Long>, JpaSpecificationExecutor<StockIssue> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StockIssue s WHERE s.id = :id")
    Optional<StockIssue> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT s FROM StockIssue s
            JOIN FETCH s.createdBy
            LEFT JOIN FETCH s.confirmedBy
            LEFT JOIN FETCH s.cancelledBy
            LEFT JOIN FETCH s.items i
            LEFT JOIN FETCH i.product
            WHERE s.id = :id
            """)
    Optional<StockIssue> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT i FROM StockIssueItem i
            JOIN FETCH i.product
            WHERE i.issue.id IN :issueIds
            ORDER BY i.id ASC
            """)
    List<StockIssueItem> findItemsWithProductByIssueIds(@Param("issueIds") List<Long> issueIds);

    @Override
    @EntityGraph(attributePaths = {"createdBy", "confirmedBy", "cancelledBy"})
    Page<StockIssue> findAll(Specification<StockIssue> spec, Pageable pageable);
}
