package com.infinitio.aivoiceplatform.llm.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;

import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.llm.config.LlmProperties;
import com.infinitio.aivoiceplatform.llm.constant.LlmMessages;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationRequestDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmGenerationResponseDto;
import com.infinitio.aivoiceplatform.llm.dto.runtime.LlmMessageDto;
import com.infinitio.aivoiceplatform.llm.provider.LlmProvider;
import com.infinitio.aivoiceplatform.llm.service.LlmRuntimeService;
import com.infinitio.aivoiceplatform.runtimepersistence.RuntimePersistenceService;
import com.infinitio.aivoiceplatform.aiprovider.dto.runtime.ResolvedAiProvider;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderRuntimeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implements runtime LLM business operations.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmRuntimeServiceImpl
        implements LlmRuntimeService {

    /**
     * Resolves the LLM provider and model configured for the
     * Agent associated with the active call.
     */
    private final AiProviderRuntimeResolver aiProviderRuntimeResolver;

    private final LlmProperties llmProperties;

    private final RuntimePersistenceService
            runtimePersistenceService;

    @Override
    public LlmGenerationResponseDto generate(
            LlmGenerationRequestDto request) {

        validateRequest(request);

        log.info(
                "Starting LLM generation. callId={}, language={}, messageCount={}, finalResponse={}",
                request.getCallId(),
                request.getLanguage(),
                request.getMessages().size(),
                request.isFinalResponse()
        );

        long startTime = System.currentTimeMillis();

        String resolvedProviderCode = "UNRESOLVED";
        String resolvedModelCode = "UNRESOLVED";

        try {

            // STEP 1: Validate the requested conversation language.
            validateLanguage(request.getLanguage());

            // STEP 2: Validate all incoming conversation messages.
            validateMessages(
                    request.getMessages(),
                    request.getCallId()
            );

            /*
             * STEP 3: Resolve the LLM provider dynamically.
             *
             * The resolver checks:
             * - Active call session
             * - Agent associated with the call
             * - Agent's tenant and owning Admin
             * - Agent Configuration
             * - Provider activation and LLM capability
             * - Admin's provider assignment
             * - Selected model activation and assignment
             * - Provider API key availability
             */
            log.info(
                    "Resolving LLM provider for active call. callId={}",
                    request.getCallId()
            );

            ResolvedAiProvider<LlmProvider> resolved =
                    aiProviderRuntimeResolver.resolveLlm(
                            request.getCallId()
                    );

            // STEP 4: Obtain the selected provider implementation.
            LlmProvider selectedProvider =
                    resolved.getProvider();

            resolvedProviderCode =
                    resolved.getProviderCode();

            resolvedModelCode =
                    resolved.getModelCode();

            /*
             * STEP 5: Pass the resolved provider and model to the
             * provider implementation.
             *
             * Never trust provider/model values supplied by an API caller.
             * The backend resolver is the source of truth.
             */
            request.setProvider(resolvedProviderCode);
            request.setModel(resolvedModelCode);

            log.info(
                    "LLM provider selected successfully. callId={}, provider={}, model={}, adminId={}, agentId={}",
                    request.getCallId(),
                    resolvedProviderCode,
                    resolvedModelCode,
                    resolved.getAdminId(),
                    resolved.getAgentPublicId()
            );

            // STEP 6: Verify provider availability before execution.
            if (!selectedProvider.isAvailable()) {

                log.error(
                        "Selected LLM provider is unavailable. callId={}, provider={}, model={}",
                        request.getCallId(),
                        resolvedProviderCode,
                        resolvedModelCode
                );

                throw new IllegalStateException(
                        LlmMessages.PROVIDER_UNAVAILABLE
                );
            }

            // STEP 7: Execute generation using the selected provider.
            log.info(
                    "Sending LLM generation request to provider. callId={}, provider={}, model={}",
                    request.getCallId(),
                    resolvedProviderCode,
                    resolvedModelCode
            );

            LlmGenerationResponseDto response =
                    selectedProvider.generate(request);

            long latencyMs =
                    System.currentTimeMillis() - startTime;

            // STEP 8: Validate the provider response.
            if (response == null) {

                log.error(
                        "LLM provider returned null response. callId={}, provider={}, model={}, latencyMs={}",
                        request.getCallId(),
                        resolvedProviderCode,
                        resolvedModelCode,
                        latencyMs
                );

                throw new IllegalStateException(
                        LlmMessages.EMPTY_PROVIDER_RESPONSE
                );
            }

            if (response.getContent() == null
                    || response.getContent().isBlank()) {

                log.error(
                        "LLM provider returned empty generated content. callId={}, provider={}, model={}",
                        request.getCallId(),
                        resolvedProviderCode,
                        resolvedModelCode
                );

                throw new IllegalStateException(
                        LlmMessages.EMPTY_PROVIDER_RESPONSE
                );
            }

            // STEP 9: Populate common runtime response metadata.
            response.setCallId(request.getCallId());

            if (response.getLatencyMs() == null) {
                response.setLatencyMs(latencyMs);
            }

            if (response.getLanguage() == null
                    || response.getLanguage().isBlank()) {
                response.setLanguage(request.getLanguage());
            }

            response.setFinalResponse(
                    request.isFinalResponse()
            );

            /*
             * Always use the resolved provider/model as fallback.
             * This prevents Sarvam's static model configuration
             * from being used for another provider.
             */
            if (response.getProvider() == null
                    || response.getProvider().isBlank()) {
                response.setProvider(resolvedProviderCode);
            }

            if (response.getModel() == null
                    || response.getModel().isBlank()) {
                response.setModel(resolvedModelCode);
            }

            log.info(
                    "LLM generation completed successfully. callId={}, provider={}, model={}, latencyMs={}, inputTokens={}, outputTokens={}, totalTokens={}",
                    request.getCallId(),
                    response.getProvider(),
                    response.getModel(),
                    response.getLatencyMs(),
                    response.getInputTokens(),
                    response.getOutputTokens(),
                    response.getTotalTokens()
            );

            // STEP 10: Persist the LLM request and response.
            runtimePersistenceService.saveLlm(
                    request,
                    response
            );

            log.debug(
                    "LLM runtime persistence completed. callId={}, provider={}, model={}",
                    request.getCallId(),
                    response.getProvider(),
                    response.getModel()
            );

            return response;

        } catch (BadRequestException exception) {

            log.warn(
                    "LLM generation validation failed. callId={}, reason={}",
                    request.getCallId(),
                    exception.getMessage()
            );

            throw exception;

        } catch (Exception exception) {

            long latencyMs =
                    System.currentTimeMillis() - startTime;

            log.error(
                    "LLM generation failed. callId={}, provider={}, model={}, latencyMs={}, errorType={}, errorMessage={}",
                    request.getCallId(),
                    resolvedProviderCode,
                    resolvedModelCode,
                    latencyMs,
                    exception.getClass().getSimpleName(),
                    exception.getMessage(),
                    exception
            );

            throw new IllegalStateException(
                    LlmMessages.GENERATION_FAILED,
                    exception
            );
        }
    }

    private void validateRequest(
            LlmGenerationRequestDto request) {

        if (request == null) {

            throw new BadRequestException(
                    LlmMessages
                            .GENERATION_REQUEST_REQUIRED
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {

            throw new BadRequestException(
                    LlmMessages.CALL_ID_REQUIRED
            );
        }

        if (request.getLanguage() == null
                || request.getLanguage().isBlank()) {

            throw new BadRequestException(
                    LlmMessages.LANGUAGE_REQUIRED
            );
        }

        if (request.getMessages() == null
                || request.getMessages().isEmpty()) {

            throw new BadRequestException(
                    LlmMessages.MESSAGES_REQUIRED
            );
        }
    }

    private void validateLanguage(
            String language) {

        List<String> supportedLanguages =
                llmProperties
                        .getSupportedLanguages();

        if (supportedLanguages == null
                || supportedLanguages.isEmpty()) {

            log.warn(
                    "No LLM supported languages are configured."
            );

            return;
        }

        boolean supported =
                supportedLanguages.stream()
                        .filter(
                                configuredLanguage ->
                                        configuredLanguage != null
                        )
                        .anyMatch(
                                configuredLanguage ->
                                        configuredLanguage
                                                .equalsIgnoreCase(
                                                        language
                                                )
                        );

        if (!supported) {

            throw new BadRequestException(
                    LlmMessages
                            .LANGUAGE_NOT_SUPPORTED
            );
        }
    }

    private void validateMessages(
            List<LlmMessageDto> messages,
            String callId) {

        for (LlmMessageDto message : messages) {

            if (message == null) {

                throw new BadRequestException(
                        LlmMessages
                                .MESSAGE_CONTENT_REQUIRED
                );
            }

            if (message.getRole() == null
                    || message.getRole().isBlank()) {

                throw new BadRequestException(
                        LlmMessages
                                .MESSAGE_ROLE_REQUIRED
                );
            }

            if (message.getContent() == null
                    || message.getContent().isBlank()) {

                throw new BadRequestException(
                        LlmMessages
                                .MESSAGE_CONTENT_REQUIRED
                );
            }
        }
    }

//    private void validateProvider() {
//
//        if (llmProvider == null) {
//
//            throw new IllegalStateException(
//                    LlmMessages
//                            .PROVIDER_NOT_CONFIGURED
//            );
//        }
//
//        if (!llmProvider.isAvailable()) {
//
//            throw new IllegalStateException(
//                    LlmMessages
//                            .PROVIDER_UNAVAILABLE
//            );
//        }
//    }
}