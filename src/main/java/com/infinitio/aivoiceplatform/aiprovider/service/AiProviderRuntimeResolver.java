package com.infinitio.aivoiceplatform.aiprovider.service;

import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.aiprovider.dto.runtime.ResolvedAiProvider;
import com.infinitio.aivoiceplatform.aiprovider.entity.AdminAiProviderAssignment;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProvider;
import com.infinitio.aivoiceplatform.aiprovider.entity.AiProviderModel;
import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import com.infinitio.aivoiceplatform.aiprovider.repository.AdminAiProviderAssignmentRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderCapabilityRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderModelRepository;
import com.infinitio.aivoiceplatform.aiprovider.repository.AiProviderRepository;

import com.infinitio.aivoiceplatform.agent.entity.Agent;
import com.infinitio.aivoiceplatform.agent.repository.AgentRepository;
import com.infinitio.aivoiceplatform.agentconfig.entity.AgentConfig;
import com.infinitio.aivoiceplatform.agentconfig.repository.AgentConfigRepository;
import com.infinitio.aivoiceplatform.callsession.entity.CallSession;
import com.infinitio.aivoiceplatform.callsession.repository.CallSessionRepository;
import com.infinitio.aivoiceplatform.user.entity.User;
import com.infinitio.aivoiceplatform.user.repository.UserRepository;

import com.infinitio.aivoiceplatform.stt.provider.SttProvider;
import com.infinitio.aivoiceplatform.tts.provider.TtsProvider;
import com.infinitio.aivoiceplatform.llm.provider.LlmProvider;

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
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiProviderRuntimeResolver {

    private static final String ADMIN_ROLE = "ADMIN";

    private final CallSessionRepository callSessionRepository;

    private final AgentRepository agentRepository;

    private final AgentConfigRepository agentConfigRepository;

    private final UserRepository userRepository;

    private final AiProviderRepository providerRepository;

    private final AiProviderModelRepository modelRepository;

    private final AiProviderCapabilityRepository capabilityRepository;

    private final AdminAiProviderAssignmentRepository assignmentRepository;

    private final AiProviderProperties aiProviderProperties;

    private final List<SttProvider> sttProviders;

    private final List<TtsProvider> ttsProviders;

    private final List<LlmProvider> llmProviders;


    // =========================================================
    // PUBLIC RESOLUTION METHODS
    // =========================================================

    public ResolvedAiProvider<SttProvider> resolveStt(
            String callId) {

        return resolveStt(callId, false);
    }

    public ResolvedAiProvider<SttProvider> resolveStreamingStt(
            String callId) {

        return resolveStt(callId, true);
    }

    public ResolvedAiProvider<TtsProvider> resolveTts(
            String callId) {

        RuntimeContext context = resolveContext(
                callId,
                AiServiceType.TTS,
                false
        );

        TtsProvider provider = findProviderBean(
                ttsProviders,
                context.providerCode,
                "TTS"
        );

        return new ResolvedAiProvider<>(
                provider,
                context.providerCode,
                context.modelCode,
                context.admin.getId(),
                context.agent.getPublicId()
        );
    }

    public ResolvedAiProvider<LlmProvider> resolveLlm(
            String callId) {

        RuntimeContext context = resolveContext(
                callId,
                AiServiceType.LLM,
                false
        );

        LlmProvider provider = findProviderBean(
                llmProviders,
                context.providerCode,
                "LLM"
        );

        return new ResolvedAiProvider<>(
                provider,
                context.providerCode,
                context.modelCode,
                context.admin.getId(),
                context.agent.getPublicId()
        );
    }


    // =========================================================
    // STT RESOLUTION
    // =========================================================

    private ResolvedAiProvider<SttProvider> resolveStt(
            String callId,
            boolean streaming) {

        RuntimeContext context = resolveContext(
                callId,
                AiServiceType.STT,
                streaming
        );

        SttProvider provider = findProviderBean(
                sttProviders,
                context.providerCode,
                "STT"
        );

        return new ResolvedAiProvider<>(
                provider,
                context.providerCode,
                context.modelCode,
                context.admin.getId(),
                context.agent.getPublicId()
        );
    }


    // =========================================================
    // RESOLVE CALL -> AGENT -> CONFIGURATION -> ADMIN
    // =========================================================

    private RuntimeContext resolveContext(
            String callId,
            AiServiceType serviceType,
            boolean streaming) {

        if (callId == null || callId.isBlank()) {

            throw new IllegalArgumentException(
                    "Call ID is required for provider resolution."
            );
        }

        // 1. Find the active call session.

        CallSession callSession =
                callSessionRepository
                        .findByCallIdAndIsDeleted(
                                callId,
                                NOT_DELETED
                        )
                        .filter(session ->
                                ACTIVE.equals(session.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Active call session not found."
                                )
                        );

        // 2. Resolve the Agent from CallSession.agentId.

        Agent agent =
                agentRepository
                        .findByPublicIdAndIsDeleted(
                                callSession.getAgentId(),
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Agent associated with the call was not found."
                                )
                        );

        // 3. Verify the call and Agent belong to the same tenant.

        if (agent.getTenant() == null
                || agent.getTenant().getPublicId() == null
                || !agent.getTenant().getPublicId()
                .equals(callSession.getTenantId())) {

            throw new ForbiddenException(
                    "Call session and Agent tenant do not match."
            );
        }

        // 4. Find the Agent Configuration.

        AgentConfig config =
                agentConfigRepository
                        .findByAgentIdAndIsDeleted(
                                agent.getId(),
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Active Agent Configuration not found."
                                )
                        );

        // 5. Resolve the Admin responsible for this Agent.

        User admin = resolveOwningAdmin(
                agent,
                config
        );

        // 6. Read the configured provider/model for this service.

        String configuredProvider = getConfiguredProvider(
                config,
                serviceType
        );

        String configuredModel = getConfiguredModel(
                config,
                serviceType
        );

        if (configuredProvider == null
                || configuredProvider.isBlank()
                || configuredModel == null
                || configuredModel.isBlank()) {

            throw new ConflictException(
                    "Agent Configuration does not contain a provider and model for "
                            + serviceType
            );
        }

        final String providerCode = configuredProvider
                .trim()
                .toUpperCase(Locale.ROOT);

        final String modelCode = configuredModel.trim();

        // 7. Resolve active provider from database.

        AiProvider provider =
                providerRepository
                        .findByProviderCodeAndIsActiveAndIsDeleted(
                                providerCode,
                                ACTIVE,
                                NOT_DELETED
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Configured provider is not active: "
                                                + configuredProvider
                                )
                        );

        // 8. Verify provider supports this service.

        boolean capabilityExists =
                capabilityRepository
                        .existsByProvider_IdAndServiceTypeAndIsActiveAndIsDeleted(
                                provider.getId(),
                                serviceType,
                                ACTIVE,
                                NOT_DELETED
                        );

        if (!capabilityExists) {

            throw new ConflictException(
                    provider.getProviderCode()
                            + " does not support "
                            + serviceType
            );
        }

        // 9. Verify the provider is assigned to this Admin.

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
                                        "Provider "
                                                + provider.getProviderCode()
                                                + " is not assigned to the Agent's Admin for "
                                                + serviceType
                                )
                        );

        // 10. Verify the selected model is registered and active.

        AiProviderModel model =
                modelRepository
                        .findByProvider_IdAndServiceTypeAndModelCodeAndIsDeleted(
                                provider.getId(),
                                serviceType,
                                configuredModel,
                                NOT_DELETED
                        )
                        .filter(item ->
                                ACTIVE.equals(item.getIsActive())
                        )
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Configured model is not registered or active: "
                                                + configuredModel
                                )
                        );

        // 11. If assignment is restricted to one model,
        //     ensure Agent Configuration uses that model.

        if (assignment.getModel() != null
                && !assignment.getModel().getId()
                .equals(model.getId())) {

            throw new ForbiddenException(
                    "The configured model is not permitted by the Admin assignment."
            );
        }

        // 12. Streaming STT must use a streaming-capable model.

        if (streaming
                && !Boolean.TRUE.equals(model.getSupportsStreaming())) {

            throw new ConflictException(
                    "Selected STT model does not support streaming."
            );
        }

        // 13. Verify the provider API key exists in .env.

        validateEnvironmentCredential(
                provider.getProviderCode()
        );

        log.info(
                "AI provider resolved. callId={}, adminId={}, agentId={}, " +
                        "serviceType={}, provider={}, model={}, streaming={}",
                callId,
                admin.getId(),
                agent.getPublicId(),
                serviceType,
                configuredProvider,
                configuredModel,
                streaming
        );

        return new RuntimeContext(
                admin,
                agent,
                config,
                provider,
                configuredProvider,
                configuredModel
        );
    }


    // =========================================================
    // ADMIN RESOLUTION
    // =========================================================

    private User resolveOwningAdmin(
            Agent agent,
            AgentConfig config) {

        /*
         * Prefer the Agent creator when that user is an Admin.
         */
        User agentCreator = findAdminById(
                agent.getCreatedBy(),
                agent
        );

        if (agentCreator != null) {
            return agentCreator;
        }

        /*
         * If Super Admin created the Agent, check who created
         * its Agent Configuration.
         */
        User configCreator = findAdminById(
                config.getCreatedBy(),
                agent
        );

        if (configCreator != null) {
            return configCreator;
        }

        /*
         * TenantServiceImpl creates a default ADMIN user for
         * each tenant. Use it only when exactly one eligible
         * Admin exists.
         */
        List<User> admins =
                userRepository
                        .findByTenant_IdAndRole_RoleCodeAndIsActiveAndIsDeleted(
                                agent.getTenant().getId(),
                                ADMIN_ROLE,
                                ACTIVE,
                                NOT_DELETED
                        );

        if (admins.size() == 1) {
            return admins.get(0);
        }

        if (admins.isEmpty()) {

            throw new ResourceNotFoundException(
                    "No active Admin is associated with the Agent tenant."
            );
        }

        throw new ConflictException(
                "Multiple Admin users exist in this tenant. " +
                        "The Agent must be explicitly associated with its owning Admin."
        );
    }


    private User findAdminById(
            Long userId,
            Agent agent) {

        if (userId == null) {
            return null;
        }

        User user = userRepository.findById(userId)
                .filter(item ->
                        NOT_DELETED.equals(item.getIsDeleted())
                )
                .filter(item ->
                        ACTIVE.equals(item.getIsActive())
                )
                .orElse(null);

        if (user == null
                || user.getRole() == null
                || !ADMIN_ROLE.equalsIgnoreCase(
                user.getRole().getRoleCode()
        )) {

            return null;
        }

        if (user.getTenant() == null
                || !user.getTenant().getId()
                .equals(agent.getTenant().getId())) {

            return null;
        }

        return user;
    }


    // =========================================================
    // CONFIGURATION FIELD RESOLUTION
    // =========================================================

    private String getConfiguredProvider(
            AgentConfig config,
            AiServiceType serviceType) {

        return switch (serviceType) {

            case STT -> config.getSttProvider();

            case TTS -> config.getTtsProvider();

            case LLM -> config.getLlmProvider();

            default -> throw new IllegalArgumentException(
                    "Unsupported runtime service type: " + serviceType
            );
        };
    }


    private String getConfiguredModel(
            AgentConfig config,
            AiServiceType serviceType) {

        return switch (serviceType) {

            case STT -> config.getSttModel();

            case TTS -> config.getTtsModel();

            case LLM -> config.getLlmModel();

            default -> throw new IllegalArgumentException(
                    "Unsupported runtime service type: " + serviceType
            );
        };
    }


    // =========================================================
    // ENVIRONMENT CREDENTIAL VALIDATION
    // =========================================================

    private void validateEnvironmentCredential(
            String providerCode) {

        AiProviderProperties.ProviderConfig config =
                switch (providerCode.toUpperCase(Locale.ROOT)) {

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
                    "API key is not configured in backend .env for provider "
                            + providerCode
            );
        }
    }


    // =========================================================
    // PROVIDER BEAN RESOLUTION
    // =========================================================

    private <T> T findProviderBean(
            List<T> providers,
            String providerCode,
            String serviceType) {

        List<T> matches = providers.stream()
                .filter(provider -> {

                    String code;

                    if (provider instanceof SttProvider stt) {
                        code = stt.getProviderCode();

                    } else if (provider instanceof TtsProvider tts) {
                        code = tts.getProviderCode();

                    } else if (provider instanceof LlmProvider llm) {
                        code = llm.getProviderCode();

                    } else {
                        return false;
                    }

                    return code != null
                            && code.equalsIgnoreCase(providerCode);
                })
                .toList();

        if (matches.isEmpty()) {

            throw new IllegalStateException(
                    "No " + serviceType
                            + " provider bean registered for "
                            + providerCode
            );
        }

        if (matches.size() > 1) {

            throw new IllegalStateException(
                    "Multiple " + serviceType
                            + " provider beans found for "
                            + providerCode
            );
        }

        T selected = matches.get(0);

        boolean available;

        if (selected instanceof SttProvider stt) {
            available = stt.isAvailable();

        } else if (selected instanceof TtsProvider tts) {
            available = tts.isAvailable();

        } else if (selected instanceof LlmProvider llm) {
            available = llm.isAvailable();

        } else {
            available = false;
        }

        if (!available) {

            throw new IllegalStateException(
                    serviceType + " provider is unavailable: "
                            + providerCode
            );
        }

        return selected;
    }


    // =========================================================
    // INTERNAL CONTEXT
    // =========================================================

    private record RuntimeContext(
            User admin,
            Agent agent,
            AgentConfig config,
            AiProvider provider,
            String providerCode,
            String modelCode
    ) {
    }
}