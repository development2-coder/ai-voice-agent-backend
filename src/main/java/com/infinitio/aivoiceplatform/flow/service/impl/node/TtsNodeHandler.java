package com.infinitio.aivoiceplatform.flow.service.impl.node;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionStatus;
import com.infinitio.aivoiceplatform.flow.constant.FlowMessages;
import com.infinitio.aivoiceplatform.flow.constant.FlowNodeType;
import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionResult;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;
import com.infinitio.aivoiceplatform.flow.service.FlowContextService;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisRequest;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisResponse;
import com.infinitio.aivoiceplatform.tts.service.TtsRuntimeService;
import com.infinitio.aivoiceplatform.tts.streaming.TtsAudioStreamListener;
import com.infinitio.aivoiceplatform.tts.streaming.TtsAudioStreamRegistry;
import com.infinitio.aivoiceplatform.flow.constant.FlowExecutionContextKeys;
import com.infinitio.aivoiceplatform.voicegateway.websocket.VoiceGatewayWebSocketSessionRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Flow node handler for Text-to-Speech processing.
 *
 * <p>
 * The handler delegates speech synthesis to the existing
 * {@link TtsRuntimeService}. Provider-specific implementation
 * remains outside the Flow module.
 * </p>
 *
 * <p>
 * The TTS configuration is defined by the client while building
 * the Flow. Runtime values such as language, speaker, pace and
 * sample rate are therefore read from the node configuration
 * or the existing Flow context.
 * </p>
 *
 * <p>
 * The node supports different text sources so that it can be
 * used in both user-first and AI-first client-defined flows.
 * </p>
 *
 * <p>
 * Text resolution order:
 * </p>
 *
 * <ol>
 *     <li>Text explicitly configured on the TTS node</li>
 *     <li>ttsText from Flow context</li>
 *     <li>llmResponse from Flow context</li>
 *     <li>response from Flow context</li>
 * </ol>
 *
 * <p>
 * Supported node configuration values:
 * </p>
 *
 * <pre>
 * text
 * language
 * speaker
 * pace
 * speechSampleRate
 * finalResponse
 * </pre>
 *
 * <p>
 * Generated response values are stored in Flow context:
 * </p>
 *
 * <pre>
 * ttsResponse
 * lastTtsResponse
 * ttsAudioBase64
 * ttsAudioUrl
 * ttsAudioFileName
 * ttsAudioContentType
 * language
 * </pre>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TtsNodeHandler
        implements FlowNodeHandler {

    /**
     * Call identifier context key.
     */
    private static final String CALL_ID =
            FlowExecutionContextKeys.CALL_ID;

    private static final String LANGUAGE =
            FlowExecutionContextKeys.LANGUAGE;

    private static final String RESPONSE_LANGUAGE =
            FlowExecutionContextKeys.RESPONSE_LANGUAGE;

    private static final String TEXT =
            "text";

    private static final String LLM_RESPONSE =
            FlowExecutionContextKeys.LLM_RESPONSE;

    private static final String RESPONSE =
            "response";

    private static final String TTS_TEXT =
            FlowExecutionContextKeys.TTS_TEXT;

    /**
     * TTS speaker configuration key.
     */
    private static final String SPEAKER =
            "speaker";

    /**
     * TTS pace configuration key.
     */
    private static final String PACE =
            "pace";

    /**
     * TTS speech sample-rate configuration key.
     */
    private static final String SPEECH_SAMPLE_RATE =
            "speechSampleRate";

    /**
     * Final-response configuration key.
     */
    private static final String FINAL_RESPONSE =
            "finalResponse";

    /**
     * TTS response context key.
     */
    private static final String TTS_RESPONSE =
            "ttsResponse";

    /**
     * Last TTS response context key.
     */
    private static final String LAST_TTS_RESPONSE =
            "lastTtsResponse";

    /**
     * TTS audio Base64 context key.
     */
    private static final String TTS_AUDIO_BASE64 =
            "ttsAudioBase64";

    /**
     * TTS audio URL context key.
     */
    private static final String TTS_AUDIO_URL =
            "ttsAudioUrl";

    /**
     * TTS audio file-name context key.
     */
    private static final String TTS_AUDIO_FILE_NAME =
            "ttsAudioFileName";

    /**
     * TTS audio content-type context key.
     */
    private static final String TTS_AUDIO_CONTENT_TYPE =
            "ttsAudioContentType";

    /**
     * Flow node action.
     */
    private static final String ACTION =
            "TTS";

    /**
     * JSON role used for configuration parsing.
     */
    private static final String CONFIGURATION =
            "configuration";

    /**
     * JSON mapper.
     */
    private final ObjectMapper objectMapper;

    /**
     * Flow context service used for expression resolution.
     */
    private final FlowContextService flowContextService;

    /**
     * Existing provider-independent TTS runtime service.
     */
    private final TtsRuntimeService ttsRuntimeService;

    /**
     * Registry containing active TTS audio stream listeners.
     */
    private final TtsAudioStreamRegistry ttsAudioStreamRegistry;


    private final VoiceGatewayWebSocketSessionRegistry
            webSocketSessionRegistry;

    private static final String AI_RESPONSE =
            "aiResponse";

    private static final String LAST_AI_RESPONSE =
            "lastAiResponse";

    /**
     * {@inheritDoc}
     */
    @Override
    public FlowNodeType getNodeType() {

        return FlowNodeType.TTS;
    }

    /**
     * Executes the TTS Flow node.
     *
     * <p>
     * The node does not assume that an LLM node must execute before
     * it. It can synthesize explicitly configured text, runtime
     * TTS text, an LLM response, or another Flow response.
     * </p>
     *
     * <p>
     * When the current call has an active TTS stream listener,
     * generated audio is forwarded incrementally to the listener.
     * Otherwise the existing synchronous TTS execution path is used.
     * </p>
     *
     * @param execution current Flow execution
     * @param node current Flow node
     * @param context current Flow context
     * @return Flow node execution result
     */
    @Override
    public FlowNodeExecutionResult handle(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> context) {

        validateExecution(
                execution
        );

        validateNode(
                node
        );

        validateContext(
                context
        );

        log.info(
                "Executing TTS Flow node. " +
                        "executionPublicId={}, nodeKey={}",
                execution.getPublicId(),
                node.getNodeKey()
        );

        Map<String, Object> configuration =
                readConfiguration(
                        node.getConfiguration()
                );

        String callId =
                getRequiredContextString(
                        context,
                        CALL_ID
                );

        String language =
                resolveLanguage(
                        configuration,
                        context
                );

        String text =
                resolveText(
                        configuration,
                        context
                );

        String speaker =
                resolveSpeaker(
                        configuration,
                        context
                );

        Double pace =
                resolveDouble(
                        configuration,
                        PACE
                );

        if (pace != null
                && (pace < 0.5 || pace > 2.0)) {

            throw new IllegalArgumentException(
                    "TTS pace must be between 0.5 and 2.0."
            );
        }

        Integer speechSampleRate =
                resolveInteger(
                        configuration,
                        SPEECH_SAMPLE_RATE
                );

        Double stability =
                resolveDouble(configuration, "stability");

        Double similarityBoost =
                resolveDouble(configuration, "similarityBoost");

        Double style =
                resolveDouble(configuration, "style");

        Double speed =
                resolveDouble(configuration, "speed");

        Boolean speakerBoost =
                configuration.get("speakerBoost") != null
                        ? Boolean.valueOf(
                        configuration.get("speakerBoost").toString()
                )
                        : null;

        boolean finalResponse =
                getBooleanConfigurationValue(
                        configuration,
                        FINAL_RESPONSE,
                        true
                );

        TtsSynthesisRequest request =
                TtsSynthesisRequest.builder()
                        .callId(callId)
                        .language(language)
                        .speaker(speaker)
                        .text(text)

                        // Sarvam settings
                        .pace(pace)
                        .speechSampleRate(speechSampleRate)

                        // ElevenLabs settings
                        .stability(stability)
                        .similarityBoost(similarityBoost)
                        .style(style)
                        .speed(speed)
                        .speakerBoost(speakerBoost)

                        .finalResponse(finalResponse)
                        .build();

        log.debug(
                "Calling TTS runtime service. " +
                        "executionPublicId={}, nodeKey={}, " +
                        "callId={}, language={}, speaker={}, " +
                        "pace={}, speechSampleRate={}, " +
                        "finalResponse={}, textLength={}",
                execution.getPublicId(),
                node.getNodeKey(),
                callId,
                language,
                speaker,
                pace,
                speechSampleRate,
                finalResponse,
                text.length()
        );

        /*
         * Check whether the current live call has a registered
         * TTS audio listener.
         *
         * If present, audio is streamed directly to the listener
         * while the provider is producing it.
         */
        TtsAudioStreamListener streamListener =
                ttsAudioStreamRegistry.getListener(
                        callId
                );

        TtsSynthesisResponse response;

        if (streamListener != null) {

            log.info(
                    "Starting streaming TTS execution for Flow node. " +
                            "executionPublicId={}, nodeKey={}, callId={}",
                    execution.getPublicId(),
                    node.getNodeKey(),
                    callId
            );

            /*
             * A new TTS response starts with a clean interruption
             * state. This is important after a previous caller
             * barge-in.
             */
            final long streamGeneration =
                    ttsAudioStreamRegistry.beginStream(callId);

            /*
             * Mark TTS playback as active before streaming starts.
             */
//            ttsAudioStreamRegistry.startPlayback(
//                    callId
//            );


            TtsAudioStreamListener guardedListener =
                    (audioBytes, contentType) -> {

                        if (audioBytes == null
                                || audioBytes.length == 0) {

                            log.debug(
                                    "Ignoring empty TTS audio chunk. callId={}",
                                    callId
                            );

                            return;
                        }

                        boolean delivered =
                                ttsAudioStreamRegistry.runIfCurrentStream(
                                        callId,
                                        streamGeneration,
                                        () -> {

                                            /*
                                             * Mark playback active only when audio
                                             * is ready to be forwarded.
                                             */
                                            ttsAudioStreamRegistry.startPlayback(
                                                    callId
                                            );

                                            streamListener.onAudioChunk(
                                                    audioBytes,
                                                    contentType
                                            );
                                        }
                                );

                        if (!delivered) {

                            log.debug(
                                    "Ignoring obsolete or interrupted TTS audio chunk. " +
                                            "callId={}, generation={}, chunkSizeBytes={}",
                                    callId,
                                    streamGeneration,
                                    audioBytes.length
                            );
                        }
                    };

            try {

                response =
                        ttsRuntimeService.synthesizeStreaming(
                                request,
                                guardedListener
                        );

                /*
                 * Do not stop playback immediately after TTS synthesis.
                 *
                 * Sarvam has only finished generating the audio at this point.
                 * The generated audio may still be queued for transmission
                 * to Exotel.
                 *
                 * Playback is stopped by the callback after the outbound
                 * audio queue has been transmitted.
                 */


                final String responseContentType = response.getContentType();

                boolean flushScheduled =
                        ttsAudioStreamRegistry.runIfCurrentStream(
                                callId,
                                streamGeneration,
                                () -> webSocketSessionRegistry.flushAudio(
                                        callId,
                                        responseContentType,
                                        () -> {

                                            if (ttsAudioStreamRegistry.isCurrentStream(
                                                    callId,
                                                    streamGeneration
                                            )) {

                                                ttsAudioStreamRegistry.stopPlayback(
                                                        callId
                                                );
                                            }
                                        }
                                )
                        );

                if (!flushScheduled) {

                    log.info(
                            "Skipping flush for obsolete TTS stream. " +
                                    "callId={}, executionPublicId={}, nodeKey={}, generation={}",
                            callId,
                            execution.getPublicId(),
                            node.getNodeKey(),
                            streamGeneration
                    );
                }

            } catch (Exception exception) {

                /*
                 * If TTS generation itself fails, no valid remaining TTS
                 * response should keep playback marked as active.
                 */
                if (ttsAudioStreamRegistry.isCurrentStream(
                        callId,
                        streamGeneration
                )) {
                    ttsAudioStreamRegistry.stopPlayback(callId);
                }

                throw exception;
            }

        } else {

            log.debug(
                    "No active TTS stream listener found. " +
                            "Using synchronous TTS execution. callId={}",
                    callId
            );

            response =
                    ttsRuntimeService.synthesize(
                            request
                    );
        }

        validateResponse(
                response
        );

        storeResponse(
                context,
                response
        );

        log.info(
                "TTS Flow node completed. " +
                        "executionPublicId={}, nodeKey={}, " +
                        "provider={}, model={}, speaker={}, " +
                        "contentType={}, latencyMs={}, " +
                        "audioUrlPresent={}, audioBase64Present={}, streaming={}",
                execution.getPublicId(),
                node.getNodeKey(),
                response.getProvider(),
                response.getModel(),
                response.getSpeaker(),
                response.getContentType(),
                response.getLatencyMs(),
                response.getAudioUrl() != null,
                response.getAudioBase64() != null,
                streamListener != null
        );

        /*
         * outputText is intentionally not populated with the audio
         * URL. The audio data is already available in Flow context
         * and is consumed by ConversationResponseService.
         *
         * Keeping outputText null prevents an audio URL from being
         * interpreted as text that should be spoken by the
         * ConversationResponseService.
         */
        return FlowNodeExecutionResult.builder()
                .status(
                        FlowExecutionStatus.RUNNING
                )
                .action(
                        ACTION
                )
                .outputText(
                        null
                )
                .waiting(false)
                .completed(false)
                .transferred(false)
                .context(
                        context
                )
                .build();
    }

    // =========================================================
    // LANGUAGE
    // =========================================================

    /**
     * Resolves the TTS language.
     *
     * <p>
     * The node configuration takes precedence. If it is not
     * configured, the language already established in the Flow
     * context is used.
     * </p>
     *
     * @param configuration TTS node configuration
     * @param context Flow context
     * @return language or null
     */
    /**
     * Resolves the TTS language for the current response.
     *
     * <p>
     * The response language is resolved independently from the
     * Agent language and customer language.
     * </p>
     *
     * <p>
     * Priority:
     * </p>
     *
     * <pre>
     * responseLanguage
     *      ↓
     * language
     *      ↓
     * TTS node configured language
     * </pre>
     *
     * @param configuration TTS node configuration
     * @param context Flow context
     * @return language or null
     */

    private String resolveLanguage(
            Map<String, Object> configuration,
            Map<String, Object> context) {

        /*
         * 1. Prefer the dynamically accepted conversation language.
         */
        String responseLanguage =
                getOptionalContextString(
                        context,
                        RESPONSE_LANGUAGE
                );

        if (responseLanguage != null
                && !responseLanguage.isBlank()) {

            return responseLanguage.trim();
        }

        /*
         * 1. Use the resolved language from Agent runtime
         * configuration. This is selected during Agent or
         * Agent Configuration creation.
         */
        Object runtimeConfigurationValue =
                context.get("runtimeConfiguration");

        if (runtimeConfigurationValue instanceof Map<?, ?> runtimeConfiguration) {

            Object configuredLanguage =
                    runtimeConfiguration.get("language");

            if (configuredLanguage != null
                    && !String.valueOf(configuredLanguage).isBlank()) {

                return String.valueOf(configuredLanguage).trim();
            }
        }

        /*
         * 2. Fall back to the fixed Agent language in context.
         */
        String agentLanguage =
                getOptionalContextString(
                        context,
                        "agentLanguage"
                );

        if (agentLanguage != null && !agentLanguage.isBlank()) {
            return agentLanguage.trim();
        }

        /*
         * 3. Fall back to the general conversation language.
         */
        String contextLanguage =
                getOptionalContextString(
                        context,
                        LANGUAGE
                );

        if (contextLanguage != null && !contextLanguage.isBlank()) {
            return contextLanguage.trim();
        }

        /*
         * 4. Use the TTS node language only as a last resort.
         */
        String configuredNodeLanguage =
                getConfigurationString(
                        configuration,
                        LANGUAGE
                );

        if (configuredNodeLanguage != null
                && !configuredNodeLanguage.isBlank()) {

            String resolvedLanguage =
                    flowContextService.replaceVariables(
                            configuredNodeLanguage,
                            context
                    );

            if (resolvedLanguage != null
                    && !resolvedLanguage.isBlank()) {
                return resolvedLanguage.trim();
            }
        }

        throw new IllegalStateException(
                "TTS language is missing. Configure a language "
                        + "on the Agent or Agent Configuration."
        );
    }


    // =========================================================
    // TEXT
    // =========================================================

    /**
     * Resolves the text that should be synthesized.
     *
     * <p>
     * Text may come from an explicitly configured TTS value,
     * a Flow variable, an AI response, or another runtime
     * response value.
     * </p>
     *
     * <p>
     * Resolution order:
     * </p>
     *
     * <ol>
     *     <li>Explicit TTS node text with Flow variable resolution</li>
     *     <li>Canonical AI response</li>
     *     <li>Last AI response</li>
     *     <li>LLM response</li>
     *     <li>Runtime TTS text</li>
     *     <li>Generic runtime response</li>
     * </ol>
     *
     * @param configuration TTS node configuration
     * @param context Flow execution context
     * @return text to synthesize
     */
    private String resolveText(
            Map<String, Object> configuration,
            Map<String, Object> context) {

        /*
         * 1. Explicitly configured TTS text.
         *
         * Example:
         *
         * {{emiGreetingResponse}}
         */
        String configuredText =
                getConfigurationString(
                        configuration,
                        TEXT
                );

        if (configuredText != null
                && !configuredText.isBlank()) {

            String resolvedText =
                    flowContextService.replaceVariables(
                            configuredText,
                            context
                    );


            if (resolvedText != null
                    && !resolvedText.isBlank()) {

                return resolvedText.trim();
            }

            /*
             * Fallback:
             * If explicitly configured text cannot be resolved,
             * use the greeting already prepared by GREETING node.
             */
            String fallbackTtsText =
                    getOptionalContextString(
                            context,
                            TTS_TEXT
                    );

            if (fallbackTtsText != null
                    && !fallbackTtsText.isBlank()) {

                log.warn(
                        "Configured TTS text could not be resolved. " +
                                "Using GREETING node output instead. " +
                                "configuredText={}, fallbackTextLength={}",
                        configuredText,
                        fallbackTtsText.length()
                );

                return fallbackTtsText.trim();
            }

            log.error(
                    "Configured TTS text and fallback TTS text are unavailable. " +
                            "executionContextKeys={}, configuredText={}",
                    context.keySet(),
                    configuredText
            );

            throw new IllegalStateException(
                    "Configured TTS text could not be resolved and no fallback "
                            + "ttsText is available: " + configuredText
            );

        }

        /*
         * 2. Canonical AI response.
         */
        String aiResponse =
                getOptionalContextString(
                        context,
                        AI_RESPONSE
                );

        if (aiResponse != null
                && !aiResponse.isBlank()) {

            return aiResponse.trim();
        }

        /*
         * 3. Last AI response.
         */
        String lastAiResponse =
                getOptionalContextString(
                        context,
                        LAST_AI_RESPONSE
                );

        if (lastAiResponse != null
                && !lastAiResponse.isBlank()) {

            return lastAiResponse.trim();
        }

        /*
         * 4. LLM response.
         */
        String llmResponse =
                getOptionalContextString(
                        context,
                        LLM_RESPONSE
                );

        if (llmResponse != null
                && !llmResponse.isBlank()) {

            return llmResponse.trim();
        }

        /*
         * 5. Runtime TTS text.
         */
        String ttsText =
                getOptionalContextString(
                        context,
                        TTS_TEXT
                );

        if (ttsText != null
                && !ttsText.isBlank()) {

            return ttsText.trim();
        }

        /*
         * 6. Generic response.
         */
        String response =
                getOptionalContextString(
                        context,
                        RESPONSE
                );

        if (response != null
                && !response.isBlank()) {

            return response.trim();
        }

        log.error(
                "No text available for TTS Flow node. " +
                        "executionContextKeys={}",
                context.keySet()
        );

        throw new IllegalArgumentException(
                FlowMessages.INVALID_CONFIGURATION
        );
    }

    // =========================================================
    // SPEAKER
    // =========================================================

    /**
     * Resolves the configured TTS speaker.
     *
     * @param configuration TTS node configuration
     * @param context Flow context
     * @return speaker or null
     */

    private String resolveSpeaker(
            Map<String, Object> configuration,
            Map<String, Object> context) {

        /*
         * 1. Use the voice selected in Agent Configuration.
         */
        Object runtimeConfigurationValue =
                context.get("runtimeConfiguration");

        if (runtimeConfigurationValue instanceof Map<?, ?> runtimeConfiguration) {

            Object configuredVoice =
                    runtimeConfiguration.get("voice");

            if (configuredVoice != null
                    && !String.valueOf(configuredVoice).isBlank()) {

                return String.valueOf(configuredVoice).trim();
            }
        }

        /*
         * 2. Fall back to the existing TTS node speaker.
         */
        String configuredSpeaker =
                getConfigurationString(
                        configuration,
                        SPEAKER
                );

        if (configuredSpeaker != null
                && !configuredSpeaker.isBlank()) {

            String resolvedSpeaker =
                    flowContextService.replaceVariables(
                            configuredSpeaker,
                            context
                    );

            if (resolvedSpeaker != null
                    && !resolvedSpeaker.isBlank()) {

                return resolvedSpeaker.trim();
            }
        }

        /*
         * 3. Fall back to the existing Flow context speaker.
         */
        String contextSpeaker =
                getOptionalContextString(
                        context,
                        SPEAKER
                );

        if (contextSpeaker != null
                && !contextSpeaker.isBlank()) {

            return contextSpeaker.trim();
        }

        throw new IllegalStateException(
                "TTS speaker is missing. Configure a voice "
                        + "in Agent Configuration."
        );
    }


    // =========================================================
    // RESPONSE
    // =========================================================

    /**
     * Stores the TTS response in Flow context.
     *
     * @param context Flow context
     * @param response TTS response
     */
    private void storeResponse(
            Map<String, Object> context,
            TtsSynthesisResponse response) {

        context.put(
                TTS_RESPONSE,
                response
        );

        context.put(
                LAST_TTS_RESPONSE,
                response
        );

        context.put(
                TTS_AUDIO_BASE64,
                response.getAudioBase64()
        );

        context.put(
                TTS_AUDIO_URL,
                response.getAudioUrl()
        );

        context.put(
                TTS_AUDIO_FILE_NAME,
                response.getFileName()
        );

        context.put(
                TTS_AUDIO_CONTENT_TYPE,
                response.getContentType()
        );

        /*
         * Preserve the effective language returned by the TTS
         * runtime for downstream nodes.
         */
        if (response.getLanguage() != null
                && !response.getLanguage().isBlank()) {

            context.put(
                    RESPONSE_LANGUAGE,
                    response.getLanguage()
            );
        }
    }

    // =========================================================
    // CONFIGURATION
    // =========================================================

    /**
     * Reads the TTS node JSON configuration.
     *
     * @param configuration JSON configuration
     * @return configuration map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readConfiguration(
            String configuration) {

        if (configuration == null
                || configuration.isBlank()) {

            return new HashMap<>();
        }

        try {

            return objectMapper.readValue(
                    configuration,
                    Map.class
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to parse TTS node configuration.",
                    exception
            );

            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }
    }

    /**
     * Gets a configuration string.
     *
     * @param configuration node configuration
     * @param key configuration key
     * @return value or null
     */
    private String getConfigurationString(
            Map<String, Object> configuration,
            String key) {

        Object value =
                configuration.get(
                        key
                );

        if (value == null) {
            return null;
        }

        String result =
                String.valueOf(
                        value
                ).trim();

        return result.isBlank()
                ? null
                : result;
    }

    /**
     * Resolves a Double configuration value.
     *
     * @param configuration node configuration
     * @param key configuration key
     * @return Double value or null
     */
    private Double resolveDouble(
            Map<String, Object> configuration,
            String key) {

        Object value =
                configuration.get(
                        key
                );

        if (value == null) {
            return null;
        }

        if (value instanceof Number number) {

            return number.doubleValue();
        }

        String stringValue =
                String.valueOf(
                        value
                ).trim();

        if (stringValue.isBlank()) {
            return null;
        }

        try {

            return Double.parseDouble(
                    stringValue
            );

        } catch (NumberFormatException exception) {

            log.warn(
                    "Invalid TTS numeric configuration. " +
                            "key={}, value={}",
                    key,
                    value
            );

            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }
    }

    /**
     * Resolves an Integer configuration value.
     *
     * @param configuration node configuration
     * @param key configuration key
     * @return Integer value or null
     */
    private Integer resolveInteger(
            Map<String, Object> configuration,
            String key) {

        Object value =
                configuration.get(
                        key
                );

        if (value == null) {
            return null;
        }

        if (value instanceof Number number) {

            return number.intValue();
        }

        String stringValue =
                String.valueOf(
                        value
                ).trim();

        if (stringValue.isBlank()) {
            return null;
        }

        try {

            return Integer.parseInt(
                    stringValue
            );

        } catch (NumberFormatException exception) {

            log.warn(
                    "Invalid TTS integer configuration. " +
                            "key={}, value={}",
                    key,
                    value
            );

            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION,
                    exception
            );
        }
    }

    /**
     * Reads a Boolean configuration value.
     *
     * @param configuration node configuration
     * @param key configuration key
     * @param defaultValue default value
     * @return Boolean value
     */
    private boolean getBooleanConfigurationValue(
            Map<String, Object> configuration,
            String key,
            boolean defaultValue) {

        Object value =
                configuration.get(
                        key
                );

        if (value == null) {
            return defaultValue;
        }

        if (value instanceof Boolean booleanValue) {

            return booleanValue;
        }

        String stringValue =
                String.valueOf(
                        value
                ).trim();

        if (stringValue.isBlank()) {

            return defaultValue;
        }

        return Boolean.parseBoolean(
                stringValue
        );
    }

    // =========================================================
    // CONTEXT
    // =========================================================

    /**
     * Gets a required context string.
     *
     * @param context Flow context
     * @param key context key
     * @return context value
     */
    private String getRequiredContextString(
            Map<String, Object> context,
            String key) {

        String value =
                getOptionalContextString(
                        context,
                        key
                );

        if (value == null) {

            throw new IllegalArgumentException(
                    FlowMessages.INVALID_CONFIGURATION
            );
        }

        return value;
    }

    /**
     * Gets an optional context string.
     *
     * @param context Flow context
     * @param key context key
     * @return context value or null
     */
    private String getOptionalContextString(
            Map<String, Object> context,
            String key) {

        Object value =
                context.get(
                        key
                );

        if (value == null) {
            return null;
        }

        String result =
                String.valueOf(
                        value
                ).trim();

        return result.isBlank()
                ? null
                : result;
    }

    // =========================================================
    // VALIDATION
    // =========================================================

    /**
     * Validates Flow execution.
     *
     * @param execution Flow execution
     */
    private void validateExecution(
            FlowExecution execution) {

        if (execution != null) {
            return;
        }

        throw new IllegalArgumentException(
                FlowMessages.INVALID_CONFIGURATION
        );
    }

    /**
     * Validates Flow node.
     *
     * @param node Flow node
     */
    private void validateNode(
            FlowNode node) {

        if (node != null) {
            return;
        }

        throw new IllegalArgumentException(
                FlowMessages.INVALID_CONFIGURATION
        );
    }

    /**
     * Validates Flow context.
     *
     * @param context Flow context
     */
    private void validateContext(
            Map<String, Object> context) {

        if (context != null) {
            return;
        }

        throw new IllegalArgumentException(
                FlowMessages.INVALID_CONFIGURATION
        );
    }

    /**
     * Validates TTS runtime response.
     *
     * @param response TTS response
     */
    private void validateResponse(
            TtsSynthesisResponse response) {

        if (response != null) {
            return;
        }

        log.error(
                "TTS runtime returned null response."
        );

        throw new IllegalStateException(
                FlowMessages.EXECUTION_FAILED
        );
    }
}