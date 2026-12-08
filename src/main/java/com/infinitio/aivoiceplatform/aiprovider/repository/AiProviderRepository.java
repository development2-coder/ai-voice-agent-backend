
package com.infinitio.aivoiceplatform.aiprovider.repository;

import com.infinitio.aivoiceplatform.aiprovider.entity.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for managing AI provider master records.
 *
 * Handles provider lookup by public ID, provider code,
 * and active/deleted status.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Repository
public interface AiProviderRepository
        extends JpaRepository<AiProvider, Long> {

    /**
     * Find a provider using its unique provider code.
     *
     * Example: SARVAM, ELEVENLABS.
     */
    Optional<AiProvider> findByProviderCodeAndIsDeleted(
            String providerCode,
            Integer isDeleted
    );

    /**
     * Find an active, non-deleted provider by provider code.
     */
    Optional<AiProvider> findByProviderCodeAndIsActiveAndIsDeleted(
            String providerCode,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Find a provider using its public ID.
     */
    Optional<AiProvider> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

    /**
     * Return all non-deleted providers.
     */
    List<AiProvider> findByIsDeleted(
            Integer isDeleted
    );

    /**
     * Return only active, non-deleted providers.
     */
    List<AiProvider> findByIsActiveAndIsDeleted(
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Check whether a provider code already exists.
     */
    boolean existsByProviderCodeAndIsDeleted(
            String providerCode,
            Integer isDeleted
    );
}
