package com.smartstock.module.ai.repository;

import com.smartstock.module.ai.entity.AiStockAlert;
import com.smartstock.module.ai.entity.AlertStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link AiStockAlert} batch caching, status updates, and eager-graph reads.
 */
public interface AiStockAlertRepository extends JpaRepository<AiStockAlert, Long> {

    Optional<AiStockAlert> findTopByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"product", "handledBy", "createdBy"})
    List<AiStockAlert> findByAnalysisBatchIdOrderByIdAsc(UUID analysisBatchId);

    @EntityGraph(attributePaths = {"product", "handledBy", "createdBy"})
    List<AiStockAlert> findByAnalysisBatchIdAndAlertStatusOrderByIdAsc(UUID analysisBatchId, AlertStatus alertStatus);

    @EntityGraph(attributePaths = {"product", "handledBy", "createdBy"})
    @Query("SELECT a FROM AiStockAlert a WHERE a.id = :id")
    Optional<AiStockAlert> findDetailedById(@Param("id") Long id);
}
