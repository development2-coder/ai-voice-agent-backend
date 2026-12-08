package com.infinitio.aivoiceplatform.agentconfig.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.infinitio.aivoiceplatform.agentconfig.config.AgentConfigurationOptionsProperties;
import com.infinitio.aivoiceplatform.agentconfig.dto.response.AgentConfigurationOptionsResponse;
import com.infinitio.aivoiceplatform.agentconfig.dto.response.ConfigurationOptionResponse;
import com.infinitio.aivoiceplatform.agentconfig.service.AgentConfigurationOptionsService;
import com.infinitio.aivoiceplatform.llm.config.LlmProperties;
import com.infinitio.aivoiceplatform.stt.config.SttProperties;
import com.infinitio.aivoiceplatform.tts.config.TtsProperties;
import org.springframework.core.ParameterizedTypeReference;
import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.aiprovider.dto.response.AdminProviderAssignmentResponse;
import com.infinitio.aivoiceplatform.aiprovider.service.AdminProviderAssignmentService;
import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.exception.ForbiddenException;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.*;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves selectable Agent Configuration options.
 *
 * <p>
 * Language options are derived from the configured STT, LLM and TTS
 * runtime capabilities. Speaker options are derived from the configured
 * TTS speakers. Greeting options are loaded from external application
 * configuration.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentConfigurationOptionsServiceImpl
        implements AgentConfigurationOptionsService {

    private final SttProperties sttProperties;

    private final LlmProperties llmProperties;

    private final TtsProperties ttsProperties;

    private final AgentConfigurationOptionsProperties
            optionsProperties;

    private final AdminProviderAssignmentService adminProviderAssignmentService;

    private final AiProviderProperties aiProviderProperties;

    /**
     * {@inheritDoc}
     */
    @Override
    public AgentConfigurationOptionsResponse getOptions() {

        log.info(
                "Fetching Agent Configuration options."
        );

        List<ConfigurationOptionResponse> languages =
                buildLanguageOptions();

        List<ConfigurationOptionResponse> speakers =
                buildSpeakerOptions();

        List<ConfigurationOptionResponse> greetings =
                buildGreetingOptions();

        log.info(
                "Agent Configuration options resolved successfully. " +
                        "languageCount={}, speakerCount={}, greetingCount={}",
                languages.size(),
                speakers.size(),
                greetings.size()
        );

        return AgentConfigurationOptionsResponse
                .builder()
                .languages(languages)
                .speakers(speakers)
                .greetings(greetings)
                .build();
    }

    /**
     * Builds language options from the configured runtime services.
     *
     * <p>
     * A language is exposed when it is supported by all configured
     * voice-runtime components that advertise supported languages.
     * If one runtime does not advertise any language list, it is treated
     * as unrestricted and does not remove languages from the result.
     * </p>
     *
     * @return language options
     */
    private List<ConfigurationOptionResponse>
    buildLanguageOptions() {

        List<String> sttLanguages =
                normalizeValues(
                        sttProperties.getSupportedLanguages()
                );

        List<String> llmLanguages =
                normalizeValues(
                        llmProperties.getSupportedLanguages()
                );

        List<String> ttsLanguages =
                normalizeValues(
                        ttsProperties.getSupportedLanguages()
                );

        Set<String> supportedLanguages =
                new LinkedHashSet<>();

        addCommonLanguages(
                supportedLanguages,
                sttLanguages,
                llmLanguages,
                ttsLanguages
        );

        return supportedLanguages
                .stream()
                .map(
                        language ->
                                buildOption(
                                        language,
                                        getLanguageLabel(language)
                                )
                )
                .toList();
    }

    /**
     * Builds speaker options from TTS runtime configuration.
     *
     * @return speaker options
     */
    private List<ConfigurationOptionResponse>
    buildSpeakerOptions() {

        Map<String, List<String>> supportedSpeakers =
                ttsProperties.getSupportedSpeakers();

        if (supportedSpeakers == null
                || supportedSpeakers.isEmpty()) {

            log.warn(
                    "No TTS speakers are configured."
            );

            return List.of();
        }

        List<ConfigurationOptionResponse> speakerOptions =
                new ArrayList<>();

        supportedSpeakers.forEach(
                (gender, speakers) -> {

                    if (speakers == null) {
                        return;
                    }

                    speakers.stream()
                            .filter(
                                    speaker ->
                                            speaker != null
                                                    && !speaker.isBlank()
                            )
                            .map(String::trim)
                            .forEach(
                                    speaker -> {

                                        String voiceName =
                                                formatVoiceName(speaker);

                                        speakerOptions.add(
                                                ConfigurationOptionResponse
                                                        .builder()
                                                        .value(speaker)
                                                        .label(voiceName)
                                                        .voiceId(speaker)
                                                        .voiceName(voiceName)
                                                        .gender(gender)
                                                        .sampleAudioUrl(
                                                                buildSampleAudioUrl(
                                                                        speaker
                                                                )
                                                        )
                                                        .build()
                                        );
                                    }
                            );
                }
        );

        return speakerOptions;
    }


    private String buildSampleAudioUrl(
            String voiceId) {

        String baseUrl =
                ttsProperties.getAudioBaseUrl();

        if (baseUrl == null
                || baseUrl.isBlank()) {

            return null;
        }

        return baseUrl.replaceAll("/$", "")
                + "/"
                + voiceId
                + ".mp3";
    }

    private String formatVoiceName(
            String voiceId) {

        if (voiceId == null
                || voiceId.isBlank()) {

            return voiceId;
        }

        return Character.toUpperCase(
                voiceId.charAt(0)
        ) + voiceId.substring(1);
    }

    /**
     * Builds greeting options from external application configuration.
     *
     * @return greeting options
     */
    private List<ConfigurationOptionResponse>
    buildGreetingOptions() {

        List<String> configuredGreetings =
                optionsProperties.getGreetings();

        if (configuredGreetings == null
                || configuredGreetings.isEmpty()) {

            log.warn(
                    "No Agent greeting options are configured."
            );

            return List.of();
        }

        return normalizeValues(
                configuredGreetings
        )
                .stream()
                .map(
                        greeting ->
                                buildOption(
                                        greeting,
                                        greeting
                                )
                )
                .toList();
    }

    /**
     * Adds languages supported by the configured runtime services.
     *
     * @param result target language set
     * @param sttLanguages STT supported languages
     * @param llmLanguages LLM supported languages
     * @param ttsLanguages TTS supported languages
     */
    private void addCommonLanguages(
            Set<String> result,
            List<String> sttLanguages,
            List<String> llmLanguages,
            List<String> ttsLanguages) {

        List<List<String>> configuredLanguageLists =
                new ArrayList<>();

        if (!sttLanguages.isEmpty()) {
            configuredLanguageLists.add(
                    sttLanguages
            );
        }

        if (!llmLanguages.isEmpty()) {
            configuredLanguageLists.add(
                    llmLanguages
            );
        }

        if (!ttsLanguages.isEmpty()) {
            configuredLanguageLists.add(
                    ttsLanguages
            );
        }

        if (configuredLanguageLists.isEmpty()) {

            log.warn(
                    "No runtime language options are configured."
            );

            return;
        }

        Set<String> commonLanguages =
                new LinkedHashSet<>(
                        configuredLanguageLists.get(0)
                );

        for (int index = 1;
             index < configuredLanguageLists.size();
             index++) {

            commonLanguages.retainAll(
                    configuredLanguageLists.get(index)
            );
        }

        result.addAll(
                commonLanguages
        );
    }

    /**
     * Normalizes configured string values.
     *
     * @param values configured values
     * @return normalized unique values
     */
    private List<String> normalizeValues(
            List<String> values) {

        if (values == null
                || values.isEmpty()) {

            return List.of();
        }

        return values
                .stream()
                .filter(
                        value ->
                                value != null
                                        && !value.isBlank()
                )
                .map(
                        String::trim
                )
                .distinct()
                .toList();
    }

    /**
     * Creates one configuration option response.
     *
     * @param value option value
     * @param label option display label
     * @return configuration option
     */
    private ConfigurationOptionResponse buildOption(
            String value,
            String label) {

        return ConfigurationOptionResponse
                .builder()
                .value(value)
                .label(label)
                .build();
    }

    /**
     * Returns the human-readable display label for a language code.
     *
     * <p>
     * The language code is kept as the option value because it is required
     * by the runtime services, while the label is displayed to the user.
     * </p>
     *
     * @param language language code
     * @return human-readable language label
     */
    private String getLanguageLabel(String language) {

        if (language == null || language.isBlank()) {
            return language;
        }

        return switch (language.trim().toLowerCase()) {
            case "en-in" -> "English";
            case "hi-in" -> "Hindi";
            case "mr-in" -> "Marathi";
            case "ta-in" -> "Tamil";
            case "te-in" -> "Telugu";
            case "bn-in" -> "Bengali";
            case "kn-in" -> "Kannada";
            case "ml-in" -> "Malayalam";
            case "gu-in" -> "Gujarati";
            case "pa-in" -> "Punjabi";
            default -> language;
        };
    }


    /**
     * Returns voices only for TTS providers assigned to the
     * currently authenticated Admin.
     */
    public List<ConfigurationOptionResponse> getAssignedTtsVoices(
            String providerCode,
            String language) {

        if (providerCode == null || providerCode.isBlank()) {
            throw new BadRequestException(
                    "TTS provider code is required."
            );
        }

        String normalizedProvider =
                providerCode.trim().toUpperCase(Locale.ROOT);

        // This service validates the current user as Admin and
        // returns only active, non-deleted TTS assignments.
        List<AdminProviderAssignmentResponse> assignments =
                adminProviderAssignmentService.getMyAssignedTtsProviders();

        boolean assigned = assignments.stream()
                .anyMatch(item ->
                        normalizedProvider.equalsIgnoreCase(
                                item.getProviderCode()
                        )
                );

        if (!assigned) {
            log.warn(
                    "Voice catalogue access denied. providerCode={}",
                    normalizedProvider
            );

            throw new ForbiddenException(
                    "This TTS provider is not assigned to your account."
            );
        }

        log.info(
                "Fetching assigned TTS voice catalogue. providerCode={}",
                normalizedProvider
        );

        return switch (normalizedProvider) {
            case "SARVAM" -> buildSarvamVoiceOptions();

            case "ELEVENLABS" ->
                    fetchElevenLabsVoices(language);

            default -> throw new BadRequestException(
                    "Voice catalogue is not supported for provider "
                            + normalizedProvider
            );
        };
    }


    /**
     * Builds Sarvam voices from the existing configured speakers.
     * Existing Sarvam voice behavior is preserved.
     */
    private List<ConfigurationOptionResponse> buildSarvamVoiceOptions() {

        Map<String, List<String>> supportedSpeakers =
                ttsProperties.getSupportedSpeakers();

        if (supportedSpeakers == null || supportedSpeakers.isEmpty()) {
            return List.of();
        }

        List<ConfigurationOptionResponse> result =
                new ArrayList<>();

        supportedSpeakers.forEach((gender, speakers) -> {

            if (speakers == null) {
                return;
            }

            speakers.stream()
                    .filter(speaker ->
                            speaker != null && !speaker.isBlank()
                    )
                    .map(String::trim)
                    .distinct()
                    .forEach(speaker -> {

                        String voiceName = formatVoiceName(speaker);

                        result.add(
                                ConfigurationOptionResponse.builder()
                                        .value(speaker)
                                        .label(voiceName)
                                        .voiceId(speaker)
                                        .voiceName(voiceName)
                                        .gender(gender)
                                        .providerCode("SARVAM")
                                        .sampleAudioUrl(
                                                buildSampleAudioUrl(speaker)
                                        )
                                        .build()
                        );
                    });
        });

        return result;
    }


    /**
     * Fetches the ElevenLabs voice catalogue using the server-side
     * API key. The API key is never returned to the frontend.
     */

    /**
     * Fetches the ElevenLabs voice catalogue using the server-side
     * API key. The API key is never returned to the frontend.
     */

    /**
     * Fetches the ElevenLabs voice catalogue using the server-side
     * API key. The API key is never returned to the frontend.
     */
    private List<ConfigurationOptionResponse> fetchElevenLabsVoices(
            String language) {

        if (language == null || language.isBlank()) {
            throw new BadRequestException(
                    "Language is required for ElevenLabs voices."
            );
        }

        String normalizedLanguage =
                language.trim().toLowerCase(Locale.ROOT);

        Map<String, List<String>> configuredVoices =
                ttsProperties.getElevenLabsVoices();

        if (configuredVoices == null || configuredVoices.isEmpty()) {
            log.warn("No ElevenLabs language-wise voices configured.");
            return List.of();
        }

        List<String> allowedVoiceIds = configuredVoices.entrySet()
                .stream()
                .filter(entry ->
                        entry.getKey().equalsIgnoreCase(normalizedLanguage)
                )
                .map(Map.Entry::getValue)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .toList();

        log.info(
                "ElevenLabs configured voices. language={}, configuredVoiceCount={}, voiceIds={}",
                normalizedLanguage,
                allowedVoiceIds.size(),
                allowedVoiceIds
        );

        if (allowedVoiceIds.isEmpty()) {
            log.warn(
                    "No ElevenLabs voices configured for language={}",
                    normalizedLanguage
            );

            return List.of();
        }

        AiProviderProperties.ProviderConfig config =
                aiProviderProperties.getElevenlabs();

        if (config == null
                || config.getApiKey() == null
                || config.getApiKey().isBlank()
                || config.getBaseUrl() == null
                || config.getBaseUrl().isBlank()) {

            throw new IllegalStateException(
                    "ElevenLabs API configuration is incomplete."
            );
        }

        String baseUrl = config.getBaseUrl().replaceAll("/+$", "");

        String voicesPath = baseUrl.endsWith("/v1")
                ? "/voices"
                : "/v1/voices";

        String sharedVoicesPath = baseUrl.endsWith("/v1")
                ? "/shared-voices"
                : "/v1/shared-voices";

        int timeoutSeconds =
                config.getTimeout() != null && config.getTimeout() > 0
                        ? config.getTimeout()
                        : 30;

        try {

            WebClient client = WebClient.builder()
                    .baseUrl(baseUrl)
                    .defaultHeader(
                            "xi-api-key",
                            config.getApiKey()
                    )
                    .defaultHeader(
                            org.springframework.http.HttpHeaders.ACCEPT,
                            org.springframework.http.MediaType.APPLICATION_JSON_VALUE
                    )
                    .codecs(configurer ->
                            configurer.defaultCodecs()
                                    .maxInMemorySize(5 * 1024 * 1024)
                    )
                    .build();


            List<ConfigurationOptionResponse> voices = new ArrayList<>();

// Fetch every configured voice individually.
            for (String configuredVoiceId : allowedVoiceIds) {

                try {

                    log.info(
                            "Fetching ElevenLabs voice details. voiceId={}",
                            configuredVoiceId
                    );

                    Map<String, Object> voice =
                            fetchElevenLabsVoiceWithFallback(
                                    client,
                                    voicesPath,
                                    sharedVoicesPath,
                                    configuredVoiceId,
                                    timeoutSeconds
                            );

                    if (voice == null) {
                        log.warn(
                                "Empty ElevenLabs voice response. voiceId={}",
                                configuredVoiceId
                        );
                        continue;
                    }

                    String voiceId = getStringValue(
                            voice.get("voice_id")
                    );

                    String name = getStringValue(
                            voice.get("name")
                    );

                    if (voiceId == null || name == null) {
                        log.warn(
                                "Invalid ElevenLabs voice details. voiceId={}",
                                configuredVoiceId
                        );
                        continue;
                    }

                    // Ensure the returned ID matches the requested ID.
                    if (!configuredVoiceId.equals(voiceId)) {
                        log.warn(
                                "ElevenLabs voice ID mismatch. requested={}, returned={}",
                                configuredVoiceId,
                                voiceId
                        );
                        continue;
                    }

                    String gender = getStringValue(
                            voice.get("gender")
                    );

                    if (gender == null) {

                        Object labelsObject = voice.get("labels");

                        if (labelsObject instanceof Map<?, ?> labels) {
                            gender = getStringValue(labels.get("gender"));
                        }
                    }

                    String previewUrl = getStringValue(
                            voice.get("preview_url")
                    );

                    voices.add(
                            ConfigurationOptionResponse.builder()
                                    .value(voiceId)
                                    .label(name)
                                    .voiceId(voiceId)
                                    .voiceName(name)
                                    .gender(gender)
                                    .providerCode("ELEVENLABS")
                                    .sampleAudioUrl(previewUrl)
                                    .build()
                    );

                    log.info(
                            "ElevenLabs voice loaded successfully. name={}, voiceId={}",
                            name,
                            voiceId
                    );

                } catch (WebClientResponseException exception) {

                    log.error(
                            "Unable to fetch configured ElevenLabs voice. voiceId={}, status={}, response={}",
                            configuredVoiceId,
                            exception.getStatusCode(),
                            exception.getResponseBodyAsString()
                    );

                }
            }

            log.info(
                    "ElevenLabs voice fetching completed. language={}, configuredCount={}, returnedCount={}",
                    normalizedLanguage,
                    allowedVoiceIds.size(),
                    voices.size()
            );

            return voices;

        } catch (WebClientResponseException exception) {

            log.error(
                    "ElevenLabs API request failed. statusCode={}, responseBody={}",
                    exception.getStatusCode(),
                    exception.getResponseBodyAsString(),
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch ElevenLabs voices.",
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to fetch ElevenLabs voice catalogue. reason={}",
                    exception.getMessage(),
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch ElevenLabs voices.",
                    exception
            );
        }
    }

    /**
     * Safely converts a JSON value to a non-empty String.
     */


    /**
     * Safely converts a JSON value to a non-empty String.
     */
    private String getStringValue(Object value) {

        if (value == null) {
            return null;
        }

        String result = String.valueOf(value).trim();

        return result.isEmpty() ? null : result;
    }


    private Map<String, Object> fetchElevenLabsVoiceWithFallback(
            WebClient client,
            String voicesPath,
            String sharedVoicesPath,
            String voiceId,
            int timeoutSeconds) {

        // ------------------------------------------
        // 1. FIRST CHECK MY VOICES
        // ------------------------------------------

        try {

            Map<String, Object> voice = client.get()
                    .uri(uriBuilder ->
                            uriBuilder
                                    .path(voicesPath)
                                    .pathSegment(voiceId)
                                    .build()
                    )
                    .retrieve()
                    .bodyToMono(
                            new ParameterizedTypeReference<
                                    Map<String, Object>>() {}
                    )
                    .block(Duration.ofSeconds(timeoutSeconds));

            if (voice != null) {
                log.info(
                        "ElevenLabs voice found in My Voices. voiceId={}",
                        voiceId
                );

                return voice;
            }

        } catch (WebClientResponseException exception) {

            String responseBody =
                    exception.getResponseBodyAsString();

            boolean voiceNotFound =
                    exception.getStatusCode().value() == 404
                            || responseBody.contains("voice_not_found");

            if (!voiceNotFound) {
                throw exception;
            }

            log.info(
                    "Voice not found in My Voices. Checking Voice Library. voiceId={}",
                    voiceId
            );
        }

        // ------------------------------------------
        // 2. CHECK SHARED VOICE LIBRARY
        // ------------------------------------------

        Map<String, Object> sharedResponse = client.get()
                .uri(uriBuilder ->
                        uriBuilder
                                .path(sharedVoicesPath)
                                .queryParam("search", voiceId)
                                .queryParam("page_size", 100)
                                .build()
                )
                .retrieve()
                .bodyToMono(
                        new ParameterizedTypeReference<
                                Map<String, Object>>() {}
                )
                .block(Duration.ofSeconds(timeoutSeconds));

        if (sharedResponse == null) {
            return null;
        }

        Object voicesObject = sharedResponse.get("voices");

        if (!(voicesObject instanceof List<?> sharedVoices)) {
            return null;
        }

        // Match the exact ID, not just the search result name.
        for (Object item : sharedVoices) {

            if (!(item instanceof Map<?, ?> sharedVoice)) {
                continue;
            }

            String sharedVoiceId =
                    getStringValue(sharedVoice.get("voice_id"));

            if (voiceId.equals(sharedVoiceId)) {

                log.info(
                        "ElevenLabs voice found in Voice Library. name={}, voiceId={}",
                        sharedVoice.get("name"),
                        voiceId
                );

                Map<String, Object> result = new HashMap<>();

                sharedVoice.forEach((key, value) -> {
                    if (key != null) {
                        result.put(String.valueOf(key), value);
                    }
                });

                return result;
            }
        }

        log.warn(
                "Voice not found in My Voices or Voice Library. voiceId={}",
                voiceId
        );

        return null;
    }




//    private String textValue(JsonNode node, String field) {
//
//        if (node == null
//                || !node.hasNonNull(field)
//                || node.get(field).asText().isBlank()) {
//
//            return null;
//        }
//
//        return node.get(field).asText();
//    }

}