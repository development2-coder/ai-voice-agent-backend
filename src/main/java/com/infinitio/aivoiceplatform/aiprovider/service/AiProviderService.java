
package com.infinitio.aivoiceplatform.aiprovider.service;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderResponse;

import java.util.List;

/**
 * Service interface for AI provider management.
 *
 * Responsible for registering, updating, retrieving,
 * activating and deactivating AI providers.
 *
 * Only Super Admin will be allowed to manage providers.
 */
public interface AiProviderService {

    AiProviderResponse createProvider(CreateAiProviderRequest request);

    AiProviderResponse updateProvider(
            String providerPublicId,
            UpdateAiProviderRequest request
    );

    AiProviderResponse getProviderByPublicId(String providerPublicId);

    List<AiProviderResponse> getAllProviders();

    void deactivateProvider(String providerPublicId);

    void activateProvider(String providerPublicId);
}
