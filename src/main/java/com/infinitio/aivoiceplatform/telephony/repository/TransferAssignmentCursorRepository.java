package com.infinitio.aivoiceplatform.telephony.repository;

import com.infinitio.aivoiceplatform.telephony.entity.TransferAssignmentCursor;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TransferAssignmentCursorRepository
        extends JpaRepository<TransferAssignmentCursor, Long> {

    @Modifying
    @Query(
            value = """
            INSERT IGNORE INTO transfer_assignment_cursors
            (tenant_public_id, department, last_user_id)
            VALUES (:tenantId, :department, NULL)
        """,
            nativeQuery = true
    )
    void initializeCursor(
            @Param("tenantId") String tenantId,
            @Param("department") String department
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT c
        FROM TransferAssignmentCursor c
        WHERE c.tenantPublicId = :tenantId
          AND c.department = :department
    """)
    Optional<TransferAssignmentCursor> findForUpdate(
            @Param("tenantId") String tenantId,
            @Param("department") String department
    );
}