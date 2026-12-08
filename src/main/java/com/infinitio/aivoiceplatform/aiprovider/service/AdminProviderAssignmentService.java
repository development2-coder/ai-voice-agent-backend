package com.infinitio.aivoiceplatform.aiprovider.service;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.AssignAdminProvidersRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.*;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;

import java.util.List;

public interface AdminProviderAssignmentService {

    AdminProviderAssignmentListResponse assignProviders(
            AssignAdminProvidersRequest request
    );

    AdminProviderAssignmentListResponse getAssignmentsForAdmin(
            String adminPublicId
    );

    AdminProviderAssignmentListResponse getMyAssignments();

    List<AiProviderModelResponse> getMyAssignedModels(
            String providerPublicId,
            AiServiceType serviceType
    );

    void revokeAssignment(String assignmentPublicId);

    /**
     * Returns only the active TTS providers assigned
     * to the currently logged-in Admin.
     */
    List<AdminProviderAssignmentResponse> getMyAssignedTtsProviders();

    List<AssignableAdminResponse> getAssignableAdmins();

    List<AdminProviderOverviewResponse> getAllAdminProviderAssignments();

    void validateCurrentUserProviderModel(
            String providerCode,
            String modelCode,
            AiServiceType serviceType
    );
}