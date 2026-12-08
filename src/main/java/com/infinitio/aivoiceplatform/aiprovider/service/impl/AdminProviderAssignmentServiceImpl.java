package com.infinitio.aivoiceplatform.aiprovider.service.impl;

import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.AssignAdminProvidersRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.*;
import com.infinitio.aivoiceplatform.aiprovider.entity.AdminAiProviderAssignment;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProvider;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderModel;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.aiprovider.repository.AdminAiProviderAssignmentRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderCapabilityRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderModelRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderRepository;
import com.infinitio.aivoiceplatform.aiprovider.service.AdminProviderAssignmentService;
import com.infinitio.aivoiceplatform.auth.service.CurrentUserService;
import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.exception.ConflictException;
import com.infinitio.aivoiceplatform.exception.ForbiddenException;
import com.infinitio.aivoiceplatform.exception.ResourceNotFoundException;
import com.infinitio.aivoiceplatform.user.entity.User;
import com.infinitio.aivoiceplatform.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.ACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.INACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.DELETED;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AdminProviderAssignmentServiceImpl
        implements AdminProviderAssignmentService {

    private final AdminAiProviderAssignmentRepository assignmentRepository;

    private final AiProviderRepository providerRepository;

    private final AiProviderCapabilityRepository capabilityRepository;

    private final AiProviderModelRepository modelRepository;

    private final UserRepository userRepository;

    private final CurrentUserService currentUserService;

    private final AiProviderProperties aiProviderProperties;


    // =========================================================
    // ASSIGN PROVIDERS TO ADMIN
    // =========================================================

    @Override
    public AdminProviderAssignmentListResponse assignProviders(
            AssignAdminProvidersRequest request) {

        validateSuperAdmin();

        if (request == null
                || request.getAssignments() == null
                || request.getAssignments().isEmpty()) {

            throw new BadRequestException(
                    "At least one provider assignment is required."
            );
        }

        User admin = getAdminByPublicId(
                request.getAdminPublicId()
        );

        Long currentUserId =
                currentUserService.getCurrentUserId();

        /*
         * Prevent duplicate provider/service combinations
         * in the same request.
         */
        Set<String> uniqueAssignments = new HashSet<>();

        for (AssignAdminProvidersRequest.ProviderAssignmentItem item
                : request.getAssignments()) {

            if (item == null
                    || item.getProviderPublicId() == null
                    || item.getProviderPublicId().isBlank()
                    || item.getServiceType() == null
                    || item.getIsDefault() == null) {

                throw new BadRequestException(
                        "Provider, service type and default selection are required."
                );
            }

            String key =
                    item.getProviderPublicId().trim()
                            .toUpperCase(Locale.ROOT)
                            + "|" + item.getServiceType().name();

            if (!uniqueAssignments.add(key)) {

                throw new ConflictException(
                        "Duplicate provider assignment: " + key
                );
            }
        }

        /*
         * Group by service type.
         *
         * Every service type included in this request must
         * have exactly one default provider.
         */
        Map<AiServiceType,
                List<AssignAdminProvidersRequest.ProviderAssignmentItem>>
                groupedAssignments =
                request.getAssignments()
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        AssignAdminProvidersRequest
                                                .ProviderAssignmentItem
                                                ::getServiceType
                                )
                        );

        for (Map.Entry<AiServiceType,
                List<AssignAdminProvidersRequest.ProviderAssignmentItem>>
                entry : groupedAssignments.entrySet()) {

            long defaultCount =
                    entry.getValue()
                            .stream()
                            .filter(item ->
                                    Boolean.TRUE.equals(
                                            item.getIsDefault()
                                    )
                            )
                            .count();

            if (defaultCount != 1) {

                throw new BadRequestException(
                        "Exactly one default provider is required for "
                                + entry.getKey()
                );
            }

            /*
             * Remove the previous default for this service.
             * The newly selected default will be saved below.
             */
            List<AdminAiProviderAssignment> existingAssignments =
                    assignmentRepository
                            .findByAdmin_IdAndServiceTypeAndIsDeleted(
                                    admin.getId(),
                                    entry.getKey(),
                                    NOT_DELETED
                            );

            for (AdminAiProviderAssignment existing
                    : existingAssignments) {

                if (Boolean.TRUE.equals(existing.getIsDefault())) {

                    existing.setIsDefault(false);
                    existing.setUpdatedBy(currentUserId);

                    assignmentRepository.save(existing);
                }
            }
        }

        /*
         * Validate and save individual assignments.
         */
        for (AssignAdminProvidersRequest.ProviderAssignmentItem item
                : request.getAssignments()) {

            AiProvider provider =
                    getActiveProvider(item.getProviderPublicId());

            validateProviderCapability(
                    provider,
                    item.getServiceType()
            );

            validateEnvironmentCredential(provider);

            AiProviderModel model =
                    resolveModel(
                            provider,
                            item.getServiceType(),
                            item.getModelPublicId()
                    );

            AdminAiProviderAssignment assignment =
                    findOrCreateAssignment(
                            admin,
                            provider,
                            item.getServiceType()
                    );

            assignment.setModel(model);
            assignment.setIsDefault(item.getIsDefault());
            assignment.setIsActive(ACTIVE);
            assignment.setIsDeleted(NOT_DELETED);
            assignment.setDeletedAt(null);
            assignment.setUpdatedBy(currentUserId);

            if (assignment.getId() == null) {
                assignment.setCreatedBy(currentUserId);
            }

            assignmentRepository.save(assignment);

            log.info(
                    "Provider assigned to Admin. adminPublicId={}, " +
                            "providerCode={}, serviceType={}, model={}",
                    admin.getPublicId(),
                    provider.getProviderCode(),
                    item.getServiceType(),
                    model != null ? model.getModelCode() : "ALL"
            );
        }

        return buildAssignmentResponse(admin);
    }


    // =========================================================
    // GET ASSIGNMENTS FOR ADMIN - SUPER ADMIN
    // =========================================================

    @Override
    @Transactional(readOnly = true)
    public AdminProviderAssignmentListResponse getAssignmentsForAdmin(
            String adminPublicId) {

        validateSuperAdmin();

        User admin = getAdminByPublicId(adminPublicId);

        return buildAssignmentResponse(admin);
    }


    // =========================================================
    // GET MY ASSIGNMENTS - ADMIN
    // =========================================================

    @Override
    @Transactional(readOnly = true)
    public AdminProviderAssignmentListResponse getMyAssignments() {

        validateAdmin();

        User admin = currentUserService.getCurrentUser();

        return buildAssignmentResponse(admin);
    }


    // =========================================================
    // GET MODELS AVAILABLE TO CURRENT ADMIN
    // =========================================================

    @Override
    @Transactional(readOnly = true)
    public List<AiProviderModelResponse> getMyAssignedModels(
            String providerPublicId,
            AiServiceType serviceType) {

        validateAdmin();

        if (providerPublicId == null
                || providerPublicId.isBlank()
                || serviceType == null) {

            throw new BadRequestException(
                    "Provider public ID and service type are required."
            );
        }

        User admin = currentUserService.getCurrentUser();

        AiProvider provider =
                providerRepository
                        .findByPublicIdAndIsDeleted(
                                providerPublicId,
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "AI provider not found."
                                )
                        );

        AdminAiProviderAssignment assignment =
                assignmentRepository
                        .findByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
                                admin.getId(),
                                provider.getId(),
                                serviceType,
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ForbiddenException(
                                        "This provider is not assigned to your account."
                                )
                        );

        /*
         * If a particular model was assigned,
         * only that model is available.
         */
        if (assignment.getModel() != null) {

            AiProviderModel model = assignment.getModel();

            if (!ACTIVE.equals(model.getIsActive())
                    || !ACTIVE.equals(provider.getIsActive())) {

                throw new ConflictException(
                        "Assigned provider or model is inactive."
                );
            }

            return List.of(mapModel(model));
        }

        /*
         * If model was not restricted in the assignment,
         * return every active model for that provider/service.
         */
        return modelRepository
                .findByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
                        provider.getId(),
                        serviceType,
                        ACTIVE,
                        NOT_DELETED
                )
                .stream()
                .map(this::mapModel)
                .toList();
    }


    // =========================================================
    // REVOKE ASSIGNMENT
    // =========================================================

    @Override
    public void revokeAssignment(String assignmentPublicId) {

        validateSuperAdmin();

        AdminAiProviderAssignment assignment =
                assignmentRepository
                        .findByPublicIdAndIsDeleted(
                                assignmentPublicId,
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Provider assignment not found."
                                )
                        );

        assignment.markAsDeleted(
                currentUserService.getCurrentUserId()
        );

        assignmentRepository.save(assignment);

        log.info(
                "Provider assignment revoked. assignmentPublicId={}",
                assignmentPublicId
        );
    }


    // =========================================================
    // FIND OR CREATE ASSIGNMENT
    // =========================================================

    private AdminAiProviderAssignment findOrCreateAssignment(
            User admin,
            AiProvider provider,
            AiServiceType serviceType) {

        return assignmentRepository
                .findByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
                        admin.getId(),
                        provider.getId(),
                        serviceType,
                        NOT_DELETED
                )
                .orElseGet(() -> {

                    AdminAiProviderAssignment deletedAssignment =
                            assignmentRepository
                                    .findByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
                                            admin.getId(),
                                            provider.getId(),
                                            serviceType,
                                            DELETED
                                    )
                                    .orElse(null);

                    if (deletedAssignment != null) {

                        deletedAssignment.setIsDeleted(NOT_DELETED);
                        deletedAssignment.setIsActive(ACTIVE);
                        deletedAssignment.setDeletedAt(null);

                        return deletedAssignment;
                    }

                    return AdminAiProviderAssignment.builder()
                            .admin(admin)
                            .provider(provider)
                            .serviceType(serviceType)
                            .isDefault(false)
                            .isActive(ACTIVE)
                            .isDeleted(NOT_DELETED)
                            .createdBy(
                                    currentUserService.getCurrentUserId()
                            )
                            .build();
                });
    }


    // =========================================================
    // PROVIDER VALIDATION
    // =========================================================

    private AiProvider getActiveProvider(String providerPublicId) {

        AiProvider provider =
                providerRepository
                        .findByPublicIdAndIsDeleted(
                                providerPublicId,
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "AI provider not found."
                                )
                        );

        if (!ACTIVE.equals(provider.getIsActive())) {

            throw new ConflictException(
                    "Provider is inactive: "
                            + provider.getProviderCode()
            );
        }

        return provider;
    }


    private void validateProviderCapability(
            AiProvider provider,
            AiServiceType serviceType) {

        boolean supported =
                capabilityRepository
                        .existsByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
                                provider.getId(),
                                serviceType,
                                ACTIVE,
                                NOT_DELETED
                        );

        if (!supported) {

            throw new BadRequestException(
                    provider.getProviderName()
                            + " does not support "
                            + serviceType
            );
        }
    }


    // =========================================================
    // ENVIRONMENT CREDENTIAL VALIDATION
    // =========================================================

    private void validateEnvironmentCredential(AiProvider provider) {

        AiProviderProperties.ProviderConfig config =
                switch (provider.getProviderCode()
                        .toUpperCase(Locale.ROOT)) {

                    case "SARVAM" ->
                            aiProviderProperties.getSarvam();

                    case "ELEVENLABS" ->
                            aiProviderProperties.getElevenlabs();

                    case "OPENAI" ->
                            aiProviderProperties.getOpenai();

                    default -> null;
                };

        if (config == null
                || config.getApiKey() == null
                || config.getApiKey().isBlank()) {

            throw new ConflictException(
                    "API key is not configured in the backend .env file for "
                            + provider.getProviderCode()
            );
        }
    }


    // =========================================================
    // MODEL VALIDATION
    // =========================================================

    private AiProviderModel resolveModel(
            AiProvider provider,
            AiServiceType serviceType,
            String modelPublicId) {

        if (modelPublicId == null || modelPublicId.isBlank()) {
            return null;
        }

        AiProviderModel model =
                modelRepository
                        .findByPublicIdAndIsDeleted(
                                modelPublicId.trim(),
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Provider model not found."
                                )
                        );

        if (!model.getProvider().getId().equals(provider.getId())) {

            throw new BadRequestException(
                    "Selected model does not belong to the selected provider."
            );
        }

        if (model.getServiceType() != serviceType) {

            throw new BadRequestException(
                    "Selected model does not support " + serviceType
            );
        }

        if (!ACTIVE.equals(model.getIsActive())) {

            throw new ConflictException(
                    "Selected model is inactive."
            );
        }

        return model;
    }


    // =========================================================
    // ADMIN VALIDATION
    // =========================================================

    private User getAdminByPublicId(String adminPublicId) {

        if (adminPublicId == null || adminPublicId.isBlank()) {

            throw new BadRequestException(
                    "Admin public ID is required."
            );
        }

        User admin =
                userRepository
                        .findByPublicIdAndIsDeleted(
                                adminPublicId.trim(),
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Admin not found."
                                )
                        );

        if (admin.getRole() == null
                || admin.getRole().getRoleCode() == null
                || !"ADMIN".equalsIgnoreCase(
                admin.getRole().getRoleCode()
        )) {

            throw new BadRequestException(
                    "Provider assignments can only be made to ADMIN users."
            );
        }

        if (!ACTIVE.equals(admin.getIsActive())) {

            throw new ConflictException(
                    "Cannot assign providers to an inactive Admin."
            );
        }

        return admin;
    }


    private void validateSuperAdmin() {

        if (!currentUserService.isSuperAdmin()) {

            throw new ForbiddenException(
                    "Only Super Admin can manage Admin provider assignments."
            );
        }
    }


    private void validateAdmin() {

        if (!currentUserService.isAdmin()) {

            throw new ForbiddenException(
                    "Only Admin can view assigned providers."
            );
        }
    }


    // =========================================================
    // RESPONSE MAPPING
    // =========================================================

    private AdminProviderAssignmentListResponse buildAssignmentResponse(
            User admin) {

        List<AdminAiProviderAssignment> assignments =
                assignmentRepository
                        .findByAdmin_IdAndIsDeleted(
                                admin.getId(),
                                NOT_DELETED
                        );

        List<AdminProviderAssignmentResponse> responses =
                assignments.stream()
                        .map(this::mapAssignment)
                        .toList();

        return AdminProviderAssignmentListResponse.builder()
                .adminPublicId(admin.getPublicId())
                .adminName(admin.getFullName())
                .assignments(responses)
                .build();
    }


    private AdminProviderAssignmentResponse mapAssignment(
            AdminAiProviderAssignment assignment) {

        AiProviderModel model = assignment.getModel();

        return AdminProviderAssignmentResponse.builder()
                .publicId(assignment.getPublicId())
                .adminPublicId(
                        assignment.getAdmin().getPublicId()
                )
                .adminName(
                        assignment.getAdmin().getFullName()
                )
                .providerPublicId(
                        assignment.getProvider().getPublicId()
                )
                .providerCode(
                        assignment.getProvider().getProviderCode()
                )
                .providerName(
                        assignment.getProvider().getProviderName()
                )
                .serviceType(assignment.getServiceType())
                .modelPublicId(
                        model != null ? model.getPublicId() : null
                )
                .modelCode(
                        model != null ? model.getModelCode() : null
                )
                .modelName(
                        model != null ? model.getModelName() : null
                )
                .isDefault(assignment.getIsDefault())
                .isActive(assignment.getIsActive())
                .build();
    }


    private AiProviderModelResponse mapModel(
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
// GET ASSIGNED TTS PROVIDERS FOR LOGGED-IN ADMIN
// =========================================================

    @Override
    @Transactional(readOnly = true)
    public List<AdminProviderAssignmentResponse> getMyAssignedTtsProviders() {

        // Only Admin users can access their assigned TTS providers.
        validateAdmin();

        User admin = currentUserService.getCurrentUser();

        log.info(
                "Fetching assigned TTS providers. adminPublicId={}",
                admin.getPublicId()
        );

        /*
         * Fetch only active, non-deleted assignments.
         * The repository EntityGraph loads provider and model details.
         */
        List<AdminAiProviderAssignment> assignments =
                assignmentRepository
                        .findByAdmin_IdAndIsActiveAndIsDeleted(
                                admin.getId(),
                                ACTIVE,
                                NOT_DELETED
                        );

        /*
         * Return only TTS assignments.
         * Also exclude inactive or deleted provider records.
         */
        List<AdminProviderAssignmentResponse> response =
                assignments.stream()
                        .filter(item ->
                                item.getServiceType() == AiServiceType.TTS
                        )
                        .filter(item ->
                                item.getProvider() != null
                                        && ACTIVE.equals(
                                        item.getProvider().getIsActive()
                                )
                                        && NOT_DELETED.equals(
                                        item.getProvider().getIsDeleted()
                                )
                        )
                        .map(this::mapAssignment)
                        .toList();

        log.info(
                "Assigned TTS providers fetched. adminPublicId={}, providerCount={}",
                admin.getPublicId(),
                response.size()
        );

        return response;
    }

    // =========================================================
// GET ACTIVE ADMINS FOR PROVIDER ASSIGNMENT
// SUPER ADMIN ONLY
// =========================================================

    @Override
    @Transactional(readOnly = true)
    public List<AssignableAdminResponse> getAssignableAdmins() {

        // Only Super Admin can view the list of assignable Admins.
        validateSuperAdmin();

        log.info("Fetching active Admin users for provider assignment.");

        List<AssignableAdminResponse> admins =
                userRepository
                        .findByRole_RoleCodeAndIsActiveAndIsDeletedOrderByFullNameAsc(
                                "ADMIN",
                                ACTIVE,
                                NOT_DELETED
                        )
                        .stream()
                        .map(admin -> AssignableAdminResponse.builder()
                                .publicId(admin.getPublicId())
                                .fullName(admin.getFullName())
                                .email(admin.getEmail())
                                .build())
                        .toList();

        log.info(
                "Assignable Admin list fetched successfully. count={}",
                admins.size()
        );

        return admins;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminProviderOverviewResponse> getAllAdminProviderAssignments() {

        validateSuperAdmin();

        log.info("Fetching all active Admins with provider assignments.");

        List<User> admins = userRepository
                .findByRole_RoleCodeAndIsActiveAndIsDeletedOrderByFullNameAsc(
                        "ADMIN",
                        ACTIVE,
                        NOT_DELETED
                );

        return admins.stream()
                .map(admin -> {
                    AdminProviderAssignmentListResponse assignmentResponse =
                            buildAssignmentResponse(admin);

                    return AdminProviderOverviewResponse.builder()
                            .adminPublicId(admin.getPublicId())
                            .adminName(admin.getFullName())
                            .email(admin.getEmail())
                            .assignments(assignmentResponse.getAssignments())
                            .build();
                })
                .toList();
    }


    @Override
    @Transactional(readOnly = true)
    public void validateCurrentUserProviderModel(
            String providerCode,
            String modelCode,
            AiServiceType serviceType) {

        // Super Admin is not restricted by Admin assignments.
        if (currentUserService.isSuperAdmin()) {
            return;
        }

        // Only Admin users can use assigned provider configurations.
        validateAdmin();

        if (providerCode == null || providerCode.isBlank()
                || modelCode == null || modelCode.isBlank()
                || serviceType == null) {

            throw new BadRequestException(
                    "Provider, model and service type are required."
            );
        }

        User admin = currentUserService.getCurrentUser();

        String normalizedProviderCode =
                providerCode.trim().toUpperCase(Locale.ROOT);

        String normalizedModelCode = modelCode.trim();

        log.info(
                "Provider model validation started. adminPublicId={}, " +
                        "providerCode={}, serviceType={}, modelCode={}",
                admin.getPublicId(),
                normalizedProviderCode,
                serviceType,
                normalizedModelCode
        );

        // Verify that the provider exists and is active.
        AiProvider provider =
                providerRepository
                        .findByProviderCodeAndIsActiveAndIsDeleted(
                                normalizedProviderCode,
                                ACTIVE,
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ForbiddenException(
                                        "Selected AI provider is not available."
                                )
                        );

        // Verify that this provider is assigned to this Admin
        // for the requested service.
        AdminAiProviderAssignment assignment =
                assignmentRepository
                        .findByAdmin_IdAndProvider_IdAndServiceTypeAndIsDeleted(
                                admin.getId(),
                                provider.getId(),
                                serviceType,
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ForbiddenException(
                                        "Selected provider is not assigned for "
                                                + serviceType
                                )
                        );

        // Verify that the requested model belongs to the provider
        // and supports the requested service.
        AiProviderModel model =
                modelRepository
                        .findByProvider_IdAndServiceTypeAndModelCodeAndIsDeleted(
                                provider.getId(),
                                serviceType,
                                normalizedModelCode,
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new BadRequestException(
                                        "Selected model is not available for "
                                                + provider.getProviderName()
                                )
                        );

        // If Super Admin restricted this assignment to a specific model,
        // reject every other model.
        if (assignment.getModel() != null
                && !assignment.getModel().getId().equals(model.getId())) {

            throw new ForbiddenException(
                    "You are not authorized to use this model."
            );
        }

        log.info(
                "Agent provider assignment validated. adminPublicId={}, " +
                        "providerCode={}, serviceType={}, modelCode={}",
                admin.getPublicId(),
                normalizedProviderCode,
                serviceType,
                normalizedModelCode
        );
    }

}