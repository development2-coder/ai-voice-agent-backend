
package com.infinitio.aivoiceplatform.aiprovider.repository;

import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderCapability;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for provider capabilities.
 *
 * Determines which AI services a provider supports,
 * such as LLM, STT and TTS.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Repository
public interface AiProviderCapabilityRepository
        extends JpaRepository<AiProviderCapability, Long> {

    /**
     * Find a provider capability for a particular service.
     */
    Optional<AiProviderCapability>
    findByProvider_IdAndServiceTypeAndIsDeleted(
            Long providerId,
            AiServiceType serviceType,
            Integer isDeleted
    );

    /**
     * Find all capabilities of a provider.
     */
    List<AiProviderCapability>
    findByProvider_IdAndIsDeleted(
            Long providerId,
            Integer isDeleted
    );

    /**
     * Find active capabilities for a provider.
     */
    List<AiProviderCapability>
    findByProvider_IdAndIsActiveAndIsDeleted(
            Long providerId,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Check whether a provider supports a particular service.
     */
    boolean existsByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
            Long providerId,
            AiServiceType serviceType,
            Integer isActive,
            Integer isDeleted
    );
}
