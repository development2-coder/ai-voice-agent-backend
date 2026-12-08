
package com.infinitio.aivoiceplatform.aiprovider.service.impl;

import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderModelResponse;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderResponse;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProvider;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderCapability;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderModel;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderCapabilityRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderModelRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderRepository;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderService;
import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.exception.ConflictException;
import com.infinitio.aivoiceplatform.exception.ForbiddenException;
import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.ACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.INACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.DELETED;

/**
 * Implements Super Admin management of AI providers.
 *
 * Provider metadata and service capabilities are stored in the database.
 * Runtime API keys and base URLs are read from environment configuration.
 *
 * API keys are never persisted or returned by this service.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AiProviderServiceImpl implements AiProviderService {

    private final AiProviderRepository aiProviderRepository;

    private final AiProviderCapabilityRepository capabilityRepository;

    private final AiProviderModelRepository modelRepository;

    private final CurrentUserService currentUserService;

    private final AiProviderProperties aiProviderProperties;


    // =========================================================
    // CREATE PROVIDER
    // =========================================================

    /**
     * Registers a new AI provider and its supported capabilities.
     *
     * Only SUPER_ADMIN can register providers.
     */
    @Override
    public AiProviderResponse createProvider(
            CreateAiProviderRequest request) {

        log.info("Starting AI provider creation.");

        validateSuperAdmin();

        if (request == null) {
            log.warn("Provider creation rejected: request is null.");
            throw new IllegalArgumentException(
                    "Provider request cannot be null."
            );
        }

        String providerCode =
                request.getProviderCode()
                        .trim()
                        .toUpperCase(Locale.ROOT);

        /*
         * Check for an existing provider code.
         * Provider codes are unique even when a record is inactive.
         */
        if (aiProviderRepository.existsByProviderCodeAndIsDeleted(
                providerCode,
                NOT_DELETED)) {

            log.warn(
                    "Provider creation rejected: providerCode={} already exists.",
                    providerCode
            );

            throw new ConflictException(
                    "Provider code already exists: " + providerCode
            );
        }

        /*
         * A soft-deleted provider still occupies the unique
         * provider_code database constraint. Restore it instead
         * of attempting to insert a duplicate.
         */
        AiProvider deletedProvider =
                aiProviderRepository
                        .findByProviderCodeAndIsDeleted(
                                providerCode,
                                DELETED
                        )
                        .orElse(null);

        Long currentUserId =
                currentUserService.getCurrentUserId();

        AiProvider provider;

        if (deletedProvider != null) {

            provider = deletedProvider;

            provider.setProviderName(
                    request.getProviderName().trim()
            );

            provider.setDescription(
                    request.getDescription()
            );

            // Runtime base URL is deliberately not stored here.
            provider.setBaseUrl(null);

            provider.setIsDeleted(NOT_DELETED);
            provider.setIsActive(ACTIVE);
            provider.setDeletedAt(null);
            provider.setUpdatedBy(currentUserId);

            log.info(
                    "Restoring previously deleted provider. providerCode={}",
                    providerCode
            );

        } else {

            provider = AiProvider.builder()
                    .providerCode(providerCode)
                    .providerName(request.getProviderName().trim())
                    .description(request.getDescription())
                    .baseUrl(null)
                    .isActive(ACTIVE)
                    .isDeleted(NOT_DELETED)
                    .createdBy(currentUserId)
                    .build();
        }

        AiProvider savedProvider =
                aiProviderRepository.save(provider);

        /*
         * Create the provider's supported service capabilities.
         */
        saveCapabilities(
                savedProvider,
                request.getServiceTypes(),
                currentUserId
        );

        log.info(
                "AI provider created successfully. providerPublicId={}, providerCode={}",
                savedProvider.getPublicId(),
                savedProvider.getProviderCode()
        );

        return mapToResponse(savedProvider);
    }


    // =========================================================
    // UPDATE PROVIDER
    // =========================================================

    /**
     * Updates provider display information.
     *
     * Provider code and runtime credentials cannot be changed
     * through this operation.
     */
    @Override
    public AiProviderResponse updateProvider(
            String providerPublicId,
            UpdateAiProviderRequest request) {

        log.info(
                "Updating AI provider. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        AiProvider provider =
                getProviderEntity(providerPublicId);

        if (request == null) {
            throw new IllegalArgumentException(
                    "Provider update request cannot be null."
            );
        }

        if (provider.getIsActive() == INACTIVE) {
            log.warn(
                    "Cannot update inactive provider. providerPublicId={}",
                    providerPublicId
            );
            throw new ConflictException(
                    "Activate the provider before updating it."
            );
        }

        provider.setProviderName(
                request.getProviderName().trim()
        );

        provider.setDescription(
                request.getDescription()
        );

        /*
         * Do not persist request.getBaseUrl().
         * Runtime base URLs are configured in .env.
         */
        provider.setBaseUrl(null);

        provider.setUpdatedBy(
                currentUserService.getCurrentUserId()
        );

        AiProvider savedProvider =
                aiProviderRepository.save(provider);

        log.info(
                "AI provider updated successfully. providerPublicId={}",
                providerPublicId
        );

        return mapToResponse(savedProvider);
    }


    // =========================================================
    // GET PROVIDER BY PUBLIC ID
    // =========================================================

    /**
     * Retrieves a provider and its capabilities/models.
     */
    @Override
    @Transactional(readOnly = true)
    public AiProviderResponse getProviderByPublicId(
            String providerPublicId) {

        log.debug(
                "Fetching AI provider. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        AiProvider provider =
                getProviderEntity(providerPublicId);

        return mapToResponse(provider);
    }


    // =========================================================
    // GET ALL PROVIDERS
    // =========================================================

    /**
     * Returns all non-deleted providers.
     */
    @Override
    @Transactional(readOnly = true)
    public List<AiProviderResponse> getAllProviders() {

        log.debug("Fetching all AI providers.");

        validateSuperAdmin();

        List<AiProvider> providers =
                aiProviderRepository.findByIsDeleted(
                        NOT_DELETED
                );

        log.info(
                "Retrieved AI providers. count={}",
                providers.size()
        );

        return providers.stream()
                .map(this::mapToResponse)
                .toList();
    }


    // =========================================================
    // DEACTIVATE PROVIDER
    // =========================================================

    /**
     * Deactivates a provider without deleting its record.
     */
    @Override
    public void deactivateProvider(String providerPublicId) {

        log.info(
                "Deactivating AI provider. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        AiProvider provider =
                getProviderEntity(providerPublicId);

        if (provider.getIsActive() == INACTIVE) {
            log.warn(
                    "Provider is already inactive. providerPublicId={}",
                    providerPublicId
            );
            return;
        }

        provider.deactivate(
                currentUserService.getCurrentUserId()
        );

        aiProviderRepository.save(provider);

        log.info(
                "AI provider deactivated successfully. providerPublicId={}",
                providerPublicId
        );
    }


    // =========================================================
    // ACTIVATE PROVIDER
    // =========================================================

    /**
     * Activates a previously deactivated provider.
     */
    @Override
    public void activateProvider(String providerPublicId) {

        log.info(
                "Activating AI provider. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        AiProvider provider =
                getProviderEntity(providerPublicId);

        if (provider.getIsActive() == ACTIVE) {
            log.warn(
                    "Provider is already active. providerPublicId={}",
                    providerPublicId
            );
            return;
        }

        provider.activate(
                currentUserService.getCurrentUserId()
        );

        aiProviderRepository.save(provider);

        log.info(
                "AI provider activated successfully. providerPublicId={}",
                providerPublicId
        );
    }


    // =========================================================
    // SAVE PROVIDER CAPABILITIES
    // =========================================================

    /**
     * Creates or restores supported service capabilities.
     *
     * Example: SARVAM can support LLM, STT and TTS.
     */
    private void saveCapabilities(
            AiProvider provider,
            Set<AiServiceType> serviceTypes,
            Long currentUserId) {

        for (AiServiceType serviceType : serviceTypes) {

            AiProviderCapability capability =
                    capabilityRepository
                            .findByProvider_IdAndServiceTypeAndIsDeleted(
                                    provider.getId(),
                                    serviceType,
                                    NOT_DELETED
                            )
                            .orElse(null);

            if (capability != null) {
                log.debug(
                        "Provider capability already exists. providerCode={}, serviceType={}",
                        provider.getProviderCode(),
                        serviceType
                );
                continue;
            }

            /*
             * Restore a soft-deleted capability if it exists.
             * The database has a unique provider + service constraint.
             */
            capability =
                    capabilityRepository
                            .findByProvider_IdAndServiceTypeAndIsDeleted(
                                    provider.getId(),
                                    serviceType,
                                    DELETED
                            )
                            .orElse(null);

            if (capability != null) {

                capability.setIsDeleted(NOT_DELETED);
                capability.setIsActive(ACTIVE);
                capability.setDeletedAt(null);
                capability.setUpdatedBy(currentUserId);

            } else {

                capability = AiProviderCapability.builder()
                        .provider(provider)
                        .serviceType(serviceType)
                        .isActive(ACTIVE)
                        .isDeleted(NOT_DELETED)
                        .createdBy(currentUserId)
                        .build();
            }

            capabilityRepository.save(capability);

            log.info(
                    "Provider capability saved. providerCode={}, serviceType={}",
                    provider.getProviderCode(),
                    serviceType
            );
        }
    }


    // =========================================================
    // GET PROVIDER ENTITY
    // =========================================================

    /**
     * Finds a non-deleted provider using its public ID.
     */
    private AiProvider getProviderEntity(String providerPublicId) {

        if (providerPublicId == null || providerPublicId.isBlank()) {
            throw new ResourceNotFoundException(
                    "Provider public ID is required."
            );
        }

        return aiProviderRepository
                .findByPublicIdAndIsDeleted(
                        providerPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> {
                    log.warn(
                            "AI provider not found. providerPublicId={}",
                            providerPublicId
                    );

                    return new ResourceNotFoundException(
                            "AI provider not found."
                    );
                });
    }


    // =========================================================
    // MAP ENTITY TO RESPONSE
    // =========================================================

    /**
     * Maps provider metadata, capabilities and models to response.
     *
     * API keys are never included.
     */
    private AiProviderResponse mapToResponse(AiProvider provider) {

        List<AiProviderCapability> capabilities =
                capabilityRepository
                        .findByProvider_IdAndIsDeleted(
                                provider.getId(),
                                NOT_DELETED
                        );

        List<AiServiceType> serviceTypes =
                capabilities.stream()
                        .filter(c -> c.getIsActive() == ACTIVE)
                        .map(AiProviderCapability::getServiceType)
                        .sorted(Comparator.comparing(Enum::name))
                        .toList();

        List<AiProviderModelResponse> models =
                modelRepository
                        .findByProvider_IdAndIsDeleted(
                                provider.getId(),
                                NOT_DELETED
                        )
                        .stream()
                        .map(this::mapModelToResponse)
                        .toList();

        AiProviderProperties.ProviderConfig config =
                getProviderConfig(provider.getProviderCode());

        boolean credentialConfigured =
                config != null
                        && config.getApiKey() != null
                        && !config.getApiKey().isBlank();

        String configuredBaseUrl =
                config != null
                        ? config.getBaseUrl()
                        : null;

        return AiProviderResponse.builder()
                .publicId(provider.getPublicId())
                .providerCode(provider.getProviderCode())
                .providerName(provider.getProviderName())
                .description(provider.getDescription())
                .baseUrl(configuredBaseUrl)
                .serviceTypes(serviceTypes)
                .models(models)
                .credentialConfigured(credentialConfigured)
                .isActive(provider.getIsActive())
                .build();
    }


    /**
     * Maps provider model metadata to response.
     */
    private AiProviderModelResponse mapModelToResponse(
            AiProviderModel model) {

        return AiProviderModelResponse.builder()
                .publicId(model.getPublicId())
                .serviceType(model.getServiceType())
                .modelCode(model.getModelCode())
                .modelName(model.getModelName())
                .supportsStreaming(model.getSupportsStreaming())
                .isActive(model.getIsActive())
                .build();
    }


    // =========================================================
    // ENVIRONMENT CONFIGURATION RESOLVER
    // =========================================================

    /**
     * Returns provider configuration from .env-backed properties.
     *
     * This method never logs or returns the API key to the caller.
     */
    private AiProviderProperties.ProviderConfig getProviderConfig(
            String providerCode) {

        if (providerCode == null) {
            return null;
        }

        return switch (providerCode.toUpperCase(Locale.ROOT)) {
            case "SARVAM" -> aiProviderProperties.getSarvam();
            case "ELEVENLABS" -> aiProviderProperties.getElevenlabs();
            case "OPENAI" -> aiProviderProperties.getOpenai();
            default -> null;
        };
    }


    // =========================================================
    // SUPER ADMIN VALIDATION
    // =========================================================

    /**
     * Ensures provider master data can only be managed by SUPER_ADMIN.
     */
    private void validateSuperAdmin() {

        if (!currentUserService.isSuperAdmin()) {

            log.warn(
                    "AI provider management denied. currentUserPublicId={}, roleCode={}",
                    currentUserService.getCurrentUserPublicId(),
                    currentUserService.getCurrentRoleCode()
            );

            throw new ForbiddenException(
                    "Only Super Admin can manage AI providers."
            );
        }
    }
}
