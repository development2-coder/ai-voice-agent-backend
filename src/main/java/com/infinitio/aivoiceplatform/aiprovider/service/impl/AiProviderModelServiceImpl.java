
package com.infinitio.aivoiceplatform.aiprovider.service.impl;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderModelResponse;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProvider;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderModel;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderCapabilityRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderModelRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderRepository;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderModelService;
import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.exception.ConflictException;
import com.infinitio.aivoiceplatform.exception.ForbiddenException;
import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.ACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.INACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.DELETED;

/**
 * Implements AI provider model management.
 *
 * A model must belong to an existing active provider and
 * to a service capability enabled for that provider.
 *
 * Examples:
 * SARVAM + LLM + sarvam-105b-conversations
 * SARVAM + STT + saaras:v4-realtime
 * ELEVENLABS + TTS + eleven_multilingual_v2
 *
 * Only SUPER_ADMIN can manage provider models.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AiProviderModelServiceImpl implements AiProviderModelService {

    private final AiProviderModelRepository modelRepository;

    private final AiProviderRepository providerRepository;

    private final AiProviderCapabilityRepository capabilityRepository;

    private final CurrentUserService currentUserService;


    // =========================================================
    // CREATE MODEL
    // =========================================================

    /**
     * Adds a model under a provider.
     *
     * Validates:
     * 1. Current user is SUPER_ADMIN.
     * 2. Provider exists and is active.
     * 3. Provider supports the requested service type.
     * 4. Model code is not already registered.
     */
    @Override
    public AiProviderModelResponse createModel(
            String providerPublicId,
            CreateAiProviderModelRequest request) {

        log.info(
                "Starting provider model creation. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        if (request == null) {
            throw new BadRequestException(
                    "Model request cannot be null."
            );
        }

        if (request.getServiceType() == null) {
            throw new BadRequestException(
                    "Service type is required."
            );
        }

        AiProvider provider =
                getActiveProvider(providerPublicId);

        String modelCode =
                request.getModelCode().trim();

        /*
         * Confirm that the provider supports this service.
         * For example, a TTS model cannot be added to a provider
         * that has no TTS capability.
         */
        boolean capabilityExists =
                capabilityRepository
                        .existsByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
                                provider.getId(),
                                request.getServiceType(),
                                ACTIVE,
                                NOT_DELETED
                        );

        if (!capabilityExists) {
            log.warn(
                    "Model creation rejected: provider does not support service. providerCode={}, serviceType={}",
                    provider.getProviderCode(),
                    request.getServiceType()
            );

            throw new BadRequestException(
                    "Provider does not support service type: "
                            + request.getServiceType()
            );
        }

        /*
         * Search including soft-deleted records because the
         * database unique key also applies to deleted records.
         */
        AiProviderModel existingModel =
                modelRepository
                        .findByProvider_IdAndServiceTypeAndModelCodeAndIsDeleted(
                                provider.getId(),
                                request.getServiceType(),
                                modelCode,
                                NOT_DELETED
                        )
                        .orElse(null);

        if (existingModel != null) {
            log.warn(
                    "Duplicate model rejected. providerCode={}, serviceType={}, modelCode={}",
                    provider.getProviderCode(),
                    request.getServiceType(),
                    modelCode
            );

            throw new ConflictException(
                    "This model is already registered for the provider."
            );
        }

        /*
         * If the same model was soft-deleted earlier, restore it
         * instead of inserting a duplicate database record.
         */
        AiProviderModel deletedModel =
                modelRepository
                        .findByProvider_IdAndServiceTypeAndModelCodeAndIsDeleted(
                                provider.getId(),
                                request.getServiceType(),
                                modelCode,
                                DELETED
                        )
                        .orElse(null);

        Long currentUserId =
                currentUserService.getCurrentUserId();

        AiProviderModel model;

        if (deletedModel != null) {

            model = deletedModel;
            model.setModelName(request.getModelName().trim());
            model.setSupportsStreaming(request.getSupportsStreaming());
            model.setIsDeleted(NOT_DELETED);
            model.setIsActive(ACTIVE);
            model.setDeletedAt(null);
            model.setUpdatedBy(currentUserId);

            log.info(
                    "Restoring previously deleted model. providerCode={}, modelCode={}",
                    provider.getProviderCode(),
                    modelCode
            );

        } else {

            model = AiProviderModel.builder()
                    .provider(provider)
                    .serviceType(request.getServiceType())
                    .modelCode(modelCode)
                    .modelName(request.getModelName().trim())
                    .supportsStreaming(request.getSupportsStreaming())
                    .isActive(ACTIVE)
                    .isDeleted(NOT_DELETED)
                    .createdBy(currentUserId)
                    .build();
        }

        AiProviderModel savedModel =
                modelRepository.save(model);

        log.info(
                "Provider model created successfully. modelPublicId={}, providerCode={}, serviceType={}, modelCode={}",
                savedModel.getPublicId(),
                provider.getProviderCode(),
                savedModel.getServiceType(),
                savedModel.getModelCode()
        );

        return mapToResponse(savedModel);
    }


    // =========================================================
    // UPDATE MODEL
    // =========================================================

    /**
     * Updates model display name and streaming support.
     *
     * Model code and service type remain unchanged so that
     * existing Admin assignments are not silently affected.
     */

    @Override
    public AiProviderModelResponse updateModel(
            String modelPublicId,
            UpdateAiProviderModelRequest request) {

        log.info(
                "Updating provider model. modelPublicId={}",
                modelPublicId
        );

        validateSuperAdmin();

        if (request == null) {
            throw new BadRequestException(
                    "Model update request cannot be null."
            );
        }

        AiProviderModel model = getModelEntity(modelPublicId);

        if (model.getIsActive() == INACTIVE) {
            throw new ConflictException(
                    "Activate the model before updating it."
            );
        }

        String newModelCode = request.getModelCode().trim();

        boolean duplicateExists =
                modelRepository
                        .existsByProvider_IdAndServiceTypeAndModelCodeAndIsDeletedAndIdNot(
                                model.getProvider().getId(),
                                model.getServiceType(),
                                newModelCode,
                                NOT_DELETED,
                                model.getId()
                        );

        if (duplicateExists) {
            throw new ConflictException(
                    "This model code is already registered for this provider and service type."
            );
        }

        model.setModelCode(newModelCode);
        model.setModelName(request.getModelName().trim());
        model.setSupportsStreaming(request.getSupportsStreaming());
        model.setUpdatedBy(currentUserService.getCurrentUserId());

        AiProviderModel savedModel =
                modelRepository.save(model);

        log.info(
                "Provider model updated successfully. modelPublicId={}, modelCode={}",
                modelPublicId,
                savedModel.getModelCode()
        );

        return mapToResponse(savedModel);
    }



    // =========================================================
    // GET MODEL BY PUBLIC ID
    // =========================================================

    /**
     * Retrieves a non-deleted model.
     */
    @Override
    @Transactional(readOnly = true)
    public AiProviderModelResponse getModelByPublicId(
            String modelPublicId) {

        log.debug(
                "Fetching provider model. modelPublicId={}",
                modelPublicId
        );

        validateSuperAdmin();

        return mapToResponse(
                getModelEntity(modelPublicId)
        );
    }


    // =========================================================
    // GET MODELS BY PROVIDER
    // =========================================================

    /**
     * Retrieves all non-deleted models belonging to a provider.
     */
    @Override
    @Transactional(readOnly = true)
    public List<AiProviderModelResponse> getModelsByProvider(
            String providerPublicId) {

        log.debug(
                "Fetching provider models. providerPublicId={}",
                providerPublicId
        );

        validateSuperAdmin();

        AiProvider provider =
                getProviderEntity(providerPublicId);

        List<AiProviderModel> models =
                modelRepository.findByProvider_IdAndIsDeleted(
                        provider.getId(),
                        NOT_DELETED
                );

        log.info(
                "Provider models retrieved. providerCode={}, count={}",
                provider.getProviderCode(),
                models.size()
        );

        return models.stream()
                .map(this::mapToResponse)
                .toList();
    }


    // =========================================================
    // DEACTIVATE MODEL
    // =========================================================

    /**
     * Deactivates a model without deleting its database record.
     */
    @Override
    public void deactivateModel(String modelPublicId) {

        log.info(
                "Deactivating provider model. modelPublicId={}",
                modelPublicId
        );

        validateSuperAdmin();

        AiProviderModel model =
                getModelEntity(modelPublicId);

        if (model.getIsActive() == INACTIVE) {
            log.warn(
                    "Model is already inactive. modelPublicId={}",
                    modelPublicId
            );
            return;
        }

        model.deactivate(
                currentUserService.getCurrentUserId()
        );

        modelRepository.save(model);

        log.info(
                "Provider model deactivated successfully. modelPublicId={}",
                modelPublicId
        );
    }


    // =========================================================
    // ACTIVATE MODEL
    // =========================================================

    /**
     * Activates a previously deactivated model.
     *
     * The parent provider and capability must also be active.
     */
    @Override
    public void activateModel(String modelPublicId) {

        log.info(
                "Activating provider model. modelPublicId={}",
                modelPublicId
        );

        validateSuperAdmin();

        AiProviderModel model =
                getModelEntity(modelPublicId);

        if (model.getIsActive() == ACTIVE) {
            log.warn(
                    "Model is already active. modelPublicId={}",
                    modelPublicId
            );
            return;
        }

        if (!ACTIVE.equals(model.getProvider().getIsActive())) {
            throw new ConflictException(
                    "Cannot activate a model under an inactive provider."
            );
        }

        boolean capabilityExists =
                capabilityRepository
                        .existsByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
                                model.getProvider().getId(),
                                model.getServiceType(),
                                ACTIVE,
                                NOT_DELETED
                        );

        if (!capabilityExists) {
            throw new ConflictException(
                    "Cannot activate model because its provider capability is inactive."
            );
        }

        model.activate(
                currentUserService.getCurrentUserId()
        );

        modelRepository.save(model);

        log.info(
                "Provider model activated successfully. modelPublicId={}",
                modelPublicId
        );
    }


    // =========================================================
    // PROVIDER LOOKUP
    // =========================================================

    /**
     * Returns an active, non-deleted provider.
     */
    private AiProvider getActiveProvider(String providerPublicId) {

        AiProvider provider =
                getProviderEntity(providerPublicId);

        if (!ACTIVE.equals(provider.getIsActive())) {
            log.warn(
                    "Model operation rejected: provider is inactive. providerPublicId={}",
                    providerPublicId
            );

            throw new ConflictException(
                    "Cannot manage models under an inactive provider."
            );
        }

        return provider;
    }


    /**
     * Finds a non-deleted provider by public ID.
     */
    private AiProvider getProviderEntity(String providerPublicId) {

        if (providerPublicId == null || providerPublicId.isBlank()) {
            throw new BadRequestException(
                    "Provider public ID is required."
            );
        }

        return providerRepository
                .findByPublicIdAndIsDeleted(
                        providerPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> {
                    log.warn(
                            "Provider not found. providerPublicId={}",
                            providerPublicId
                    );

                    return new ResourceNotFoundException(
                            "AI provider not found."
                    );
                });
    }


    // =========================================================
    // MODEL LOOKUP
    // =========================================================

    /**
     * Finds a non-deleted model by public ID.
     */
    private AiProviderModel getModelEntity(String modelPublicId) {

        if (modelPublicId == null || modelPublicId.isBlank()) {
            throw new BadRequestException(
                    "Model public ID is required."
            );
        }

        return modelRepository
                .findByPublicIdAndIsDeleted(
                        modelPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> {
                    log.warn(
                            "Provider model not found. modelPublicId={}",
                            modelPublicId
                    );

                    return new ResourceNotFoundException(
                            "AI provider model not found."
                    );
                });
    }


    // =========================================================
    // RESPONSE MAPPING
    // =========================================================

    /**
     * Converts the model entity to its API response.
     */
    private AiProviderModelResponse mapToResponse(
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
    // SUPER ADMIN VALIDATION
    // =========================================================

    /**
     * Restricts model management to SUPER_ADMIN.
     */
    private void validateSuperAdmin() {

        if (!currentUserService.isSuperAdmin()) {

            log.warn(
                    "Provider model management denied. userPublicId={}, roleCode={}",
                    currentUserService.getCurrentUserPublicId(),
                    currentUserService.getCurrentRoleCode()
            );

            throw new ForbiddenException(
                    "Only Super Admin can manage provider models."
            );
        }
    }

    @Override
    public void deleteModel(String modelPublicId) {

        log.info(
                "Soft deleting provider model. modelPublicId={}",
                modelPublicId
        );

        validateSuperAdmin();

        AiProviderModel model = getModelEntity(modelPublicId);

        model.markAsDeleted(
                currentUserService.getCurrentUserId()
        );

        modelRepository.save(model);

        log.info(
                "Provider model soft deleted successfully. modelPublicId={}",
                modelPublicId
        );
    }
}
