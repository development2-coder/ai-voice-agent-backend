
package com.infinitio.aivoiceplatform.aiprovider.controller;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderModelRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderModelResponse;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderModelService;
import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for AI provider model management.
 *
 * Models are registered under providers and service types
 * such as LLM, STT and TTS.
 *
 * Only Super Admin can manage provider models.
 * This restriction is enforced by the service layer.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/ai-providers")
@Tag(
        name = "AI Provider Model Management",
        description = "APIs for managing AI provider models"
)
public class AiProviderModelController {

    private final AiProviderModelService aiProviderModelService;


    /**
     * Create a model under a provider.
     */
    @Operation(summary = "Create AI Provider Model")
    @PostMapping("/{providerPublicId}/models")
    public ResponseEntity<ApiResponse<AiProviderModelResponse>> createModel(
            @PathVariable String providerPublicId,
            @Valid @RequestBody CreateAiProviderModelRequest request) {

        log.info(
                "REST request: Create Provider Model. providerPublicId={}",
                providerPublicId
        );

        AiProviderModelResponse response =
                aiProviderModelService.createModel(
                        providerPublicId,
                        request
                );

        return ResponseBuilder.created(
                response,
                "AI provider model created successfully."
        );
    }


    /**
     * Update an existing model.
     */
    @Operation(summary = "Update AI Provider Model")
    @PutMapping("/models/{modelPublicId}")
    public ResponseEntity<ApiResponse<AiProviderModelResponse>> updateModel(
            @PathVariable String modelPublicId,
            @Valid @RequestBody UpdateAiProviderModelRequest request) {

        log.info(
                "REST request: Update Provider Model. modelPublicId={}",
                modelPublicId
        );

        AiProviderModelResponse response =
                aiProviderModelService.updateModel(
                        modelPublicId,
                        request
                );

        return ResponseBuilder.success(
                response,
                "AI provider model updated successfully."
        );
    }


    /**
     * Retrieve one model by public ID.
     */
    @Operation(summary = "Get AI Provider Model By Public ID")
    @GetMapping("/models/{modelPublicId}")
    public ResponseEntity<ApiResponse<AiProviderModelResponse>> getModel(
            @PathVariable String modelPublicId) {

        log.info(
                "REST request: Get Provider Model. modelPublicId={}",
                modelPublicId
        );

        AiProviderModelResponse response =
                aiProviderModelService.getModelByPublicId(
                        modelPublicId
                );

        return ResponseBuilder.success(
                response,
                "AI provider model fetched successfully."
        );
    }


    /**
     * Retrieve all models under a provider.
     */
    @Operation(summary = "Get Models By Provider")
    @GetMapping("/{providerPublicId}/models")
    public ResponseEntity<ApiResponse<List<AiProviderModelResponse>>> getModelsByProvider(
            @PathVariable String providerPublicId) {

        log.info(
                "REST request: Get Models By Provider. providerPublicId={}",
                providerPublicId
        );

        List<AiProviderModelResponse> response =
                aiProviderModelService.getModelsByProvider(
                        providerPublicId
                );

        return ResponseBuilder.success(
                response,
                "AI provider models fetched successfully."
        );
    }


    /**
     * Deactivate a model.
     */
    @Operation(summary = "Deactivate AI Provider Model")
    @PatchMapping("/models/{modelPublicId}/deactivate")
    public ResponseEntity<ApiResponse<Void>> deactivateModel(
            @PathVariable String modelPublicId) {

        log.info(
                "REST request: Deactivate Provider Model. modelPublicId={}",
                modelPublicId
        );

        aiProviderModelService.deactivateModel(modelPublicId);

        return ResponseBuilder.success(
                null,
                "AI provider model deactivated successfully."
        );
    }


    /**
     * Activate a model.
     */
    @Operation(summary = "Activate AI Provider Model")
    @PatchMapping("/models/{modelPublicId}/activate")
    public ResponseEntity<ApiResponse<Void>> activateModel(
            @PathVariable String modelPublicId) {

        log.info(
                "REST request: Activate Provider Model. modelPublicId={}",
                modelPublicId
        );

        aiProviderModelService.activateModel(modelPublicId);

        return ResponseBuilder.success(
                null,
                "AI provider model activated successfully."
        );
    }

    @Operation(summary = "Soft Delete AI Provider Model")
    @DeleteMapping("/models/{modelPublicId}")
    public ResponseEntity<ApiResponse<Void>> deleteModel(
            @PathVariable String modelPublicId) {

        log.info(
                "REST request: Soft Delete Provider Model. modelPublicId={}",
                modelPublicId
        );

        aiProviderModelService.deleteModel(modelPublicId);

        return ResponseBuilder.success(
                null,
                "AI provider model deleted successfully."
        );
    }
}
