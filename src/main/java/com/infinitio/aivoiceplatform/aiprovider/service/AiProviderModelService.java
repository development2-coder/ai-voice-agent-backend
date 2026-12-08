
package com.infinitio.aivoiceplatform.aiprovider.service;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderModelResponse;

import java.util.List;

/**
 * Defines operations for managing models supported by AI providers.
 *
 * Only SUPER_ADMIN can create, update, activate or deactivate models.
 */
public interface AiProviderModelService {

    AiProviderModelResponse createModel(
            String providerPublicId,
            CreateAiProviderModelRequest request
    );

    AiProviderModelResponse updateModel(
            String modelPublicId,
            UpdateAiProviderModelRequest request
    );

    AiProviderModelResponse getModelByPublicId(
            String modelPublicId
    );

    List<AiProviderModelResponse> getModelsByProvider(
            String providerPublicId
    );

    void deactivateModel(String modelPublicId);

    void activateModel(String modelPublicId);

    void deleteModel(String modelPublicId);
}
