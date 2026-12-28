package com.smartstock.module.ai.repository;

import com.smartstock.module.ai.entity.AiScanLog;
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

import java.util.Optional;

/**
 * Repository for {@link AiScanLog} persistence, pessimistic state transitions, and RBAC-scoped queries.
 */
public interface AiScanLogRepository extends JpaRepository<AiScanLog, Long>, JpaSpecificationExecutor<AiScanLog> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM AiScanLog l WHERE l.id = :id")
    Optional<AiScanLog> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"createdBy"})
    @Query("SELECT l FROM AiScanLog l WHERE l.id = :id")
    Optional<AiScanLog> findDetailedById(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"createdBy"})
    Page<AiScanLog> findAll(Specification<AiScanLog> spec, Pageable pageable);
}
