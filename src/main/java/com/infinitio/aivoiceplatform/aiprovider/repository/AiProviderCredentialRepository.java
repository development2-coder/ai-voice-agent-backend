
package com.infinitio.aivoiceplatform.aiprovider.repository;

import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderCredential;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repository for centrally managed AI provider credentials.
 *
 * Credentials must be encrypted before persistence.
 * Never return decrypted credentials through API responses.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Repository
public interface AiProviderCredentialRepository
        extends JpaRepository<AiProviderCredential, Long> {

    /**
     * Find credentials associated with a provider.
     */
    Optional<AiProviderCredential>
    findByProvider_IdAndIsDeleted(
            Long providerId,
            Integer isDeleted
    );

    /**
     * Find active credentials for a provider.
     */
    Optional<AiProviderCredential>
    findByProvider_IdAndIsActiveAndIsDeleted(
            Long providerId,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Check whether credentials already exist for a provider.
     */
    boolean existsByProvider_IdAndIsDeleted(
            Long providerId,
            Integer isDeleted
    );
}
