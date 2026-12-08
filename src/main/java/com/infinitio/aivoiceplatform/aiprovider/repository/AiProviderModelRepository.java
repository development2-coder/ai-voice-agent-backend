
package com.infinitio.aivoiceplatform.aiprovider.repository;

import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderModel;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for AI provider models.
 *
 * Stores and retrieves models supported by each provider
 * for specific services such as LLM, STT and TTS.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Repository
public interface AiProviderModelRepository
        extends JpaRepository<AiProviderModel, Long> {

    /**
     * Find a model using its public ID.
     */
    Optional<AiProviderModel> findByPublicIdAndIsDeleted(
            String publicId,
            Integer isDeleted
    );

    /**
     * Find all models belonging to a provider and service.
     */
    List<AiProviderModel>
    findByProvider_IdAndServiceTypeAndIsDeleted(
            Long providerId,
            AiServiceType serviceType,
            Integer isDeleted
    );

    /**
     * Find active models belonging to a provider and service.
     */
    List<AiProviderModel>
    findByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
            Long providerId,
            AiServiceType serviceType,
            Integer isActive,
            Integer isDeleted
    );

    /**
     * Find a specific model code for a provider and service.
     */
    Optional<AiProviderModel>
    findByProvider_IdAndServiceTypeAndModelCodeAndIsDeleted(
            Long providerId,
            AiServiceType serviceType,
            String modelCode,
            Integer isDeleted
    );

    /**
     * Check whether a model belongs to the given provider and service.
     */
    boolean existsByIdAndProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
            Long modelId,
            Long providerId,
            AiServiceType serviceType,
            Integer isActive,
            Integer isDeleted
    );


    /**
     * Find all models belonging to a provider.
     *
     * Used when displaying all configured models
     * for a provider, regardless of service type.
     */
    List<AiProviderModel> findByProvider_IdAndIsDeleted(
            Long providerId,
            Integer isDeleted
    );

    boolean existsByProvider_IdAndServiceTypeAndModelCodeAndIsDeletedAndIdNot(
            Long providerId,
            AiServiceType serviceType,
            String modelCode,
            Integer isDeleted,
            Long modelId
    );

}
