package com.infinitio.aivoiceplatform.complaint.repository;

import com.infinitio.aivoiceplatform.complaint.entity.ComplaintDepartmentSequence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ComplaintDepartmentSequenceRepository
        extends JpaRepository<ComplaintDepartmentSequence, Long> {

    @Modifying
    @Query(
            value = """
        INSERT INTO complaint_department_sequences
            (tenant_id, department_key, sequence_year, last_number)
        VALUES
            (:tenantId, :departmentKey, :sequenceYear, 0)
        ON DUPLICATE KEY UPDATE
            id = id
        """,
            nativeQuery = true
    )
    void createIfNotExists(
            @Param("tenantId") Long tenantId,
            @Param("departmentKey") String departmentKey,
            @Param("sequenceYear") Integer sequenceYear
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT sequence
        FROM ComplaintDepartmentSequence sequence
        WHERE sequence.tenantId = :tenantId
          AND sequence.departmentKey = :departmentKey
          AND sequence.sequenceYear = :sequenceYear
        """)
    Optional<ComplaintDepartmentSequence> findForUpdate(
            @Param("tenantId") Long tenantId,
            @Param("departmentKey") String departmentKey,
            @Param("sequenceYear") Integer sequenceYear
    );
}
