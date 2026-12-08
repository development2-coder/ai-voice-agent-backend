
package com.infinitio.aivoiceplatform.aiprovider.controller;

import com.infinitio.aivoiceplatform.aiprovider.dto.request.CreateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.request.UpdateAiProviderRequest;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AiProviderResponse;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderService;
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
 * REST controller for AI provider master management.
 *
 * Provider configuration is managed by Super Admin.
 * Provider API keys and runtime URLs are not accepted through
 * these endpoints; they are loaded from environment configuration.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/ai-providers")
@Tag(
        name = "AI Provider Management",
        description = "APIs for managing AI providers"
)
public class AiProviderController {

    private final AiProviderService aiProviderService;


    /**
     * Create a new AI provider.
     */
    @Operation(summary = "Create AI Provider")
    @PostMapping
    public ResponseEntity<ApiResponse<AiProviderResponse>> createProvider(
            @Valid @RequestBody CreateAiProviderRequest request) {

        log.info("REST request: Create AI Provider");

        AiProviderResponse response =
                aiProviderService.createProvider(request);

        return ResponseBuilder.created(
                response,
                "AI provider created successfully."
        );
    }


    /**
     * Update provider display information.
     */
    @Operation(summary = "Update AI Provider")
    @PutMapping("/{providerPublicId}")
    public ResponseEntity<ApiResponse<AiProviderResponse>> updateProvider(
            @PathVariable String providerPublicId,
            @Valid @RequestBody UpdateAiProviderRequest request) {

        log.info(
                "REST request: Update AI Provider. providerPublicId={}",
                providerPublicId
        );

        AiProviderResponse response =
                aiProviderService.updateProvider(
                        providerPublicId,
                        request
                );

        return ResponseBuilder.success(
                response,
                "AI provider updated successfully."
        );
    }


    /**
     * Retrieve one provider by public ID.
     */
    @Operation(summary = "Get AI Provider By Public ID")
    @GetMapping("/{providerPublicId}")
    public ResponseEntity<ApiResponse<AiProviderResponse>> getProvider(
            @PathVariable String providerPublicId) {

        log.info(
                "REST request: Get AI Provider. providerPublicId={}",
                providerPublicId
        );

        AiProviderResponse response =
                aiProviderService.getProviderByPublicId(
                        providerPublicId
                );

        return ResponseBuilder.success(
                response,
                "AI provider fetched successfully."
        );
    }


    /**
     * Retrieve all non-deleted providers.
     */
    @Operation(summary = "Get All AI Providers")
    @GetMapping
    public ResponseEntity<ApiResponse<List<AiProviderResponse>>> getAllProviders() {

        log.info("REST request: Get All AI Providers");

        List<AiProviderResponse> response =
                aiProviderService.getAllProviders();

        return ResponseBuilder.success(
                response,
                "AI providers fetched successfully."
        );
    }


    /**
     * Deactivate a provider.
     */
    @Operation(summary = "Deactivate AI Provider")
    @PatchMapping("/{providerPublicId}/deactivate")
    public ResponseEntity<ApiResponse<Void>> deactivateProvider(
            @PathVariable String providerPublicId) {

        log.info(
                "REST request: Deactivate AI Provider. providerPublicId={}",
                providerPublicId
        );

        aiProviderService.deactivateProvider(providerPublicId);

        return ResponseBuilder.success(
                null,
                "AI provider deactivated successfully."
        );
    }


    /**
     * Activate a provider.
     */
    @Operation(summary = "Activate AI Provider")
    @PatchMapping("/{providerPublicId}/activate")
    public ResponseEntity<ApiResponse<Void>> activateProvider(
            @PathVariable String providerPublicId) {

        log.info(
                "REST request: Activate AI Provider. providerPublicId={}",
                providerPublicId
        );

        aiProviderService.activateProvider(providerPublicId);

        return ResponseBuilder.success(
                null,
                "AI provider activated successfully."
        );
    }
}
