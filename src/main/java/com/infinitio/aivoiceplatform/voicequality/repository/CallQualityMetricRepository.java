package com.infinitio.aivoiceplatform.voicequality.repository;

import com.infinitio.aivoiceplatform.voicequality.entity.CallQualityMetric;

import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

import java.util.Optional;

@Repository
public interface CallQualityMetricRepository
        extends JpaRepository<CallQualityMetric, Long> {

    Optional<CallQualityMetric> findByCallPublicIdAndIsDeleted(
            String callPublicId,
            Integer isDeleted
    );

    List<CallQualityMetric> findByTenantIdAndCreatedAtBetweenAndIsDeleted(
            String tenantId,
            LocalDateTime from,
            LocalDateTime to,
            Integer isDeleted
    );

    List<CallQualityMetric> findByTenantIdAndIsDeleted(
            String tenantId,
            Integer isDeleted
    );

    long countByTenantIdAndCreatedAtBetweenAndIsDeleted(
            String tenantId,
            LocalDateTime from,
            LocalDateTime to,
            Integer isDeleted
    );

    List<CallQualityMetric> findByIsDeleted(Integer isDeleted);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT q
    FROM CallQualityMetric q
    WHERE q.callPublicId = :callId
      AND q.isDeleted = :isDeleted
""")
    Optional<CallQualityMetric> findForUpdate(
            @Param("callId") String callId,
            @Param("isDeleted") Integer isDeleted
    );

    List<CallQualityMetric> findByCreatedAtBetweenAndIsDeleted(
            LocalDateTime from,
            LocalDateTime to,
            Integer isDeleted
    );
}