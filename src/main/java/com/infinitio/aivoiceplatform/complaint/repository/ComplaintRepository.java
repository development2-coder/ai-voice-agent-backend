package com.infinitio.aivoiceplatform.complaint.repository;

import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ComplaintRepository
        extends JpaRepository<Complaint, Long> {

    Optional<Complaint> findByComplaintNumberAndTenant_PublicIdAndIsDeleted(
            String complaintNumber,
            String tenantPublicId,
            Integer isDeleted
    );

    Optional<Complaint> findByPublicIdAndTenant_PublicIdAndIsDeleted(
            String publicId,
            String tenantPublicId,
            Integer isDeleted
    );

    List<Complaint>
    findByAssignedSupervisor_PublicIdAndTenant_PublicIdAndIsDeletedOrderByCreatedAtDesc(
            String supervisorPublicId,
            String tenantPublicId,
            Integer isDeleted
    );

    List<Complaint>
    findByTenant_PublicIdAndDepartmentIgnoreCaseAndIsDeletedOrderByCreatedAtDesc(
            String tenantPublicId,
            String department,
            Integer isDeleted
    );

    List<Complaint>
    findByTenant_PublicIdAndStatusAndIsDeletedOrderByCreatedAtDesc(
            String tenantPublicId,
            ComplaintStatus status,
            Integer isDeleted
    );

    boolean existsByComplaintNumber(String complaintNumber);


    Optional<Complaint> findByCall_PublicIdAndIsDeleted(
            String callPublicId,
            Integer isDeleted
    );

    List<Complaint>
    findByTenant_PublicIdAndIsDeletedOrderByCreatedAtDesc(
            String tenantPublicId,
            Integer isDeleted
    );

    List<Complaint> findByIsDeletedOrderByCreatedAtDesc(
            Integer isDeleted
    );

    Optional<Complaint> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

}