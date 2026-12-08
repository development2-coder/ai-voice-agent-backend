
package com.infinitio.aivoiceplatform.aiprovider.repository;

import com.infinitio.aivoiceplatform.aiprovider.entity.AdminAiProviderAssignment;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for Admin-specific AI provider assignments.
 *
 * Super Admin assigns providers to individual Admin users.
 * These assignments determine which providers an Admin
 * is permitted to use.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Repository
public interface AdminAiProviderAssignmentRepository
        extends JpaRepository<AdminAiProviderAssignment, Long> {

    /**
     * Find all assignments for an Admin.
     *
     * Provider and model are fetched to avoid lazy-loading
     * problems when preparing assignment responses.
     */
    @EntityGraph(attributePaths = {"provider", "model"})
    List<AdminAiProviderAssignment>
    findByAdmin_IdAndIsDeleted(
            Long adminId,
            Integer isDeleted
    );

    /**
     * Find active assignments for an Admin.
     */
    @EntityGraph(attributePaths = {"provider", "model"})
    List<AdminAiProviderAssignment>
    findByAdmin_IdAndIsActiveAndIsDeleted(
            Long adminId,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Find assignments for a particular Admin and service.
     */
    @EntityGraph(attributePaths = {"provider", "model"})
    List<AdminAiProviderAssignment>
    findByAdmin_IdAndServiceTypeAndIsDeleted(
            Long adminId,
            AiServiceType serviceType,
            Integer isDeleted
    );

    /**
     * Find the default provider assigned to an Admin
     * for a particular service.
     */
    @EntityGraph(attributePaths = {"provider", "model"})
    Optional<AdminAiProviderAssignment>
    findByAdmin_IdAndServiceTypeAndIsDefaultTrueAndIsActiveAndIsDeleted(
            Long adminId,
            AiServiceType serviceType,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Find a specific provider assignment for an Admin.
     */
    Optional<AdminAiProviderAssignment>
    findByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
            Long adminId,
            Long providerId,
            AiServiceType serviceType,
            Integer isDeleted
    );

    /**
     * Find assignment by public ID.
     */
    Optional<AdminAiProviderAssignment>
    findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

    /**
     * Check whether a provider has already been assigned
     * to an Admin for a particular service.
     */
    boolean existsByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
            Long adminId,
            Long providerId,
            AiServiceType serviceType,
            Integer isDeleted
    );

    /**
     * Check whether an active default assignment exists
     * for an Admin and service.
     */
    boolean existsByAdmin_IdAndServiceTypeAndIsDefaultTrueAndIsActiveAndIsDeleted(
            Long adminId,
            AiServiceType serviceType,
            Integer isActive,
            Integer isDeleted
    );
}
