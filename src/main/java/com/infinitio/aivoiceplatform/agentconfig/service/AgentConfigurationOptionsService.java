package com.infinitio.aivoiceplatform.agentconfig.service;

import com.infinitio.aivoiceplatform.agentconfig.dto.response.AgentConfigurationOptionsResponse;
import com.infinitio.aivoiceplatform.agentconfig.dto.response.ConfigurationOptionResponse;
import java.util.List;

/**
 * Service for resolving Agent Configuration selection options.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
public interface AgentConfigurationOptionsService {

    /**
     * Fetches all selectable Agent Configuration options.
     *
     * @return Agent Configuration options
     */
    AgentConfigurationOptionsResponse getOptions();

    /**
     * Fetches TTS voices available to the logged-in Admin.
     *
     * Only voices belonging to TTS providers assigned by Super Admin
     * are returned.
     *
     * @param providerCode requested TTS provider
     * @return available voices
     */
    List<ConfigurationOptionResponse> getAssignedTtsVoices(
            String providerCode,
            String language
    );
}