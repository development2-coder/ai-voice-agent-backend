package com.infinitio.aivoiceplatform.voicegateway.service.impl;

import com.infinitio.aivoiceplatform.callsession.dto.response.CallSessionResponseDto;
import com.infinitio.aivoiceplatform.orchestrator.dto.request.ProcessTranscriptRequestDto;
import com.infinitio.aivoiceplatform.orchestrator.dto.request.StartConversationRequestDto;
import com.infinitio.aivoiceplatform.orchestrator.dto.response.ConversationOrchestratorResponseDto;
import com.infinitio.aivoiceplatform.orchestrator.service.ConversationOrchestratorService;
import com.infinitio.aivoiceplatform.runtimepersistence.RuntimePersistenceService;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionResponse;
import com.infinitio.aivoiceplatform.stt.provider.SttStreamingListener;
import com.infinitio.aivoiceplatform.stt.service.LanguageDetectionService;
import com.infinitio.aivoiceplatform.stt.service.SttRuntimeService;
import com.infinitio.aivoiceplatform.tts.streaming.TtsAudioStreamRegistry;
import com.infinitio.aivoiceplatform.voicegateway.constant.VoiceGatewayConstants;
import com.infinitio.aivoiceplatform.voicegateway.constant.VoiceGatewayMessages;
import com.infinitio.aivoiceplatform.voicegateway.dto.request.VoiceGatewayDtmfRequestDto;
import com.infinitio.aivoiceplatform.voicegateway.dto.request.VoiceGatewayMediaRequestDto;
import com.infinitio.aivoiceplatform.voicegateway.dto.request.VoiceGatewayStartRequestDto;
import com.infinitio.aivoiceplatform.voicegateway.dto.request.VoiceGatewayStopRequestDto;
import com.infinitio.aivoiceplatform.voicegateway.dto.response.VoiceGatewayResponseDto;
import com.infinitio.aivoiceplatform.voicegateway.service.VoiceGatewayCallContextService;
import com.infinitio.aivoiceplatform.voicegateway.service.VoiceGatewayService;
import com.infinitio.aivoiceplatform.voicegateway.websocket.VoiceGatewayWebSocketSessionRegistry;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityMetricsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.infinitio.aivoiceplatform.callsession.constant.CallSessionStatus;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import com.infinitio.aivoiceplatform.agent.entity.Agent;
import com.infinitio.aivoiceplatform.agent.repository.AgentRepository;
import com.infinitio.aivoiceplatform.flow.constant.FlowStatus;
import com.infinitio.aivoiceplatform.flow.entity.Flow;
import com.infinitio.aivoiceplatform.flow.repository.FlowRepository;
import java.util.concurrent.TimeUnit;
import java.util.Objects;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityCallRecorder;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.ACTIVE;
import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;
/**
 * Default implementation of the Voice Gateway service.
 *
 * <p>
 * The Voice Gateway provides the transport bridge between the
 * provider-specific telephony WebSocket layer and the
 * Conversation Orchestrator.
 * </p>
 *
 * <p>
 * Runtime conversation behaviour is not hardcoded here.
 * The selected Flow and its configured nodes are resolved by
 * the Conversation Orchestrator and Flow Runtime.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class VoiceGatewayServiceImpl
        implements VoiceGatewayService {

    private final VoiceGatewayCallContextService callContextService;

    private final ConversationOrchestratorService
            conversationOrchestratorService;

    private final VoiceQualityMetricsService
            voiceQualityMetricsService;

    private final SttRuntimeService sttRuntimeService;

    private final VoiceGatewayWebSocketSessionRegistry
            webSocketSessionRegistry;

    private final TtsAudioStreamRegistry ttsAudioStreamRegistry;

    private final RuntimePersistenceService
            runtimePersistenceService;

    private final Map<String, String> lastProcessedTranscript =
            new ConcurrentHashMap<>();

    private final Map<String, Long> lastTranscriptTime =
            new ConcurrentHashMap<>();

    private final LanguageDetectionService languageDetectionService;

    /**
     * Repository for validating the Agent assigned to a call.
     */
    private final AgentRepository agentRepository;

    /**
     * Repository for validating the Flow assigned to a call.
     */
    private final FlowRepository flowRepository;

    /**
     * Stores whether caller speech has been detected by VAD
     * and is waiting for STT confirmation.
     *
     * <p>
     * VAD speech-start alone must not interrupt TTS because
     * background noise or other sounds can trigger VAD.
     * </p>
     */
    private final Map<String, Boolean>
            pendingBargeIns =
            new ConcurrentHashMap<>();

    /**
     * Tracks whether the initial conversation has been started
     * for the active call.
     */
    private final Map<String, Boolean>
            conversationStarted =
            new ConcurrentHashMap<>();

    /**
     * Last final STT transcript processed for each call.
     */
    private final Map<String, String>
            lastProcessedTranscripts =
            new ConcurrentHashMap<>();

    /**
     * Timestamp of the last final STT transcript processed.
     */
    private final Map<String, Long>
            lastProcessedTranscriptTimes =
            new ConcurrentHashMap<>();

    private final VoiceQualityCallRecorder voiceQualityCallRecorder;

    // =========================================================
    // START STREAM
    // =========================================================

    /**
     * Starts the Voice Gateway stream.
     *
     * <p>
     * The WebSocket session is already registered by the Exotel
     * WebSocket handler before this method is invoked. Therefore
     * the initial conversation can be started immediately after
     * the STT/TTS runtime has been initialized.
     *
     * @param request Voice Gateway start request
     * @return Voice Gateway response
     */
    @Override
    public VoiceGatewayResponseDto startStream(
            VoiceGatewayStartRequestDto request) {

        validateStartRequest(request);

        log.info(
                "{} Starting voice stream. " +
                        "callId={}, providerCallId={}, streamId={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getProviderCallId(),
                request.getStreamId()
        );

        CallSessionResponseDto callSession =
                callContextService.resolveCallSession(
                        request.getCallId()
                );

        if (callSession == null) {

            log.error(
                    "{} Call Session could not be resolved. " +
                            "callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    request.getCallId()
            );

            throw new IllegalStateException(
                    VoiceGatewayMessages.RUNTIME_STATE_UNAVAILABLE
            );
        }

        validateRuntimeContext(
                callSession
        );

        boolean newQualityRecord =
                voiceQualityCallRecorder.startCall(
                        request.getCallId()
                );

        if (newQualityRecord) {
            voiceQualityMetricsService.recordCallStarted();
        }

        String tenantId =
                callSession.getTenantId();

        String agentId =
                callSession.getAgentId();

        Integer agentVersion =
                callSession.getAgentVersion();

        String flowPublicId =
                callSession.getFlowPublicId();

        String language =
                callSession.getLanguage();

        languageDetectionService.initialize(
                request.getCallId(),
                language
        );

        log.info(
                "{} Runtime context resolved. " +
                        "callId={}, tenantId={}, agentId={}, " +
                        "agentVersion={}, flowPublicId={}, language={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                tenantId,
                agentId,
                agentVersion,
                flowPublicId,
                language
        );

        /*
         * Register TTS before starting the conversation.
         *
         * The initial conversation may immediately execute the
         * Message/TTS nodes. Therefore the listener must already
         * exist before ConversationOrchestratorService.start()
         * is called.
         */
        registerTtsListener(
                request.getCallId(),
                request.getStreamId()
        );

        /*
         * Store the provider stream ID before the initial
         * conversation starts so flush/clear operations can
         * resolve it later.
         */
        webSocketSessionRegistry.registerStreamId(
                request.getCallId(),
                request.getStreamId()
        );

        /*
         * Reset TTS interruption state before starting the call.
         */
        ttsAudioStreamRegistry.resetInterruption(
                request.getCallId()
        );

        /*
         * Reset pending barge-in state.
         */
        pendingBargeIns.remove(
                request.getCallId()
        );

        /*
         * Reset conversation-start state.
         */
        conversationStarted.remove(
                request.getCallId()
        );

        /*
         * Start streaming STT before starting the initial
         * conversation so that the call is ready to receive
         * caller audio while the greeting is being generated.
         */
        startSttStreaming(
                request,
                language
        );

        /*
         * Start the initial conversation asynchronously.
         *
         * The WebSocket has already been registered by the
         * Exotel handler before startStream() is invoked.
         *
         * Starting asynchronously prevents the Exotel START
         * handler from being blocked while the initial TTS
         * response is generated.
         *
         * The caller therefore does not need to say "hello"
         * before the AI greeting is generated.
         */
        startInitialConversationAsync(
                request.getCallId()
        );

        log.info(
                "{} Voice stream initialized. " +
                        "Initial conversation startup triggered immediately. " +
                        "callId={}, streamId={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getStreamId()
        );

        return VoiceGatewayResponseDto.builder()
                .callId(
                        request.getCallId()
                )
                .streamId(
                        request.getStreamId()
                )
                .action(
                        VoiceGatewayConstants.ACTION_LISTEN
                )
                .listen(true)
                .build();
    }

    // =========================================================
    // INITIAL CONVERSATION
    // =========================================================

    /**
     * Starts the initial conversation asynchronously.
     *
     * <p>
     * The method uses an atomic map operation to make sure
     * concurrent START/MEDIA processing cannot start the same
     * conversation more than once.
     *
     * @param callId application Call ID
     */
    private void startInitialConversationAsync(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        /*
         * Prevent duplicate conversation startup.
         */
        if (conversationStarted.putIfAbsent(
                callId,
                Boolean.TRUE
        ) != null) {

            log.debug(
                    "{} Initial conversation already started or " +
                            "being started. callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId
            );

            return;
        }


        CompletableFuture.runAsync(
                () -> startInitialConversation(
                        callId
                )
        );

    }

    /**
     * Starts the initial conversation.
     *
     * @param callId application Call ID
     */
//    private void startInitialConversation(
//            String callId) {
//
//        try {
//
//            CallSessionResponseDto callSession =
//                    callContextService.resolveCallSession(
//                            callId
//                    );
//
//            if (callSession == null) {
//
//                conversationStarted.remove(
//                        callId
//                );
//
//                throw new IllegalStateException(
//                        VoiceGatewayMessages.RUNTIME_STATE_UNAVAILABLE
//                );
//            }
//
//            validateRuntimeContext(
//                    callSession
//            );
//
//            StartConversationRequestDto request =
//                    StartConversationRequestDto.builder()
//                            .callId(
//                                    callId
//                            )
//                            .tenantId(
//                                    callSession.getTenantId()
//                            )
//                            .agentId(
//                                    callSession.getAgentId()
//                            )
//                            .agentVersion(
//                                    callSession.getAgentVersion()
//                            )
//                            .flowPublicId(
//                                    callSession.getFlowPublicId()
//                            )
//                            .language(
//                                    callSession.getLanguage()
//                            )
//                            .build();
//
//            log.info(
//                    "{} Starting initial conversation immediately. " +
//                            "callId={}, flowPublicId={}, language={}",
//                    VoiceGatewayConstants.LOG_PREFIX,
//                    callId,
//                    callSession.getFlowPublicId(),
//                    callSession.getLanguage()
//            );
//
//            conversationOrchestratorService.start(
//                    request
//            );
//
//            log.info(
//                    "{} Initial conversation started successfully. " +
//                            "callId={}",
//                    VoiceGatewayConstants.LOG_PREFIX,
//                    callId
//            );
//
//        } catch (Exception exception) {
//
//            /*
//             * Allow a retry only if the conversation could not
//             * actually be started.
//             */
//            conversationStarted.remove(
//                    callId
//            );
//
//            log.error(
//                    "{} Failed to start initial conversation. " +
//                            "callId={}",
//                    VoiceGatewayConstants.LOG_PREFIX,
//                    callId,
//                    exception
//            );
//        }
//    }

    private void startInitialConversation(String callId) {

        long conversationStartNanos = System.nanoTime();

        try {

            long sessionLookupStartNanos = System.nanoTime();

            CallSessionResponseDto callSession =
                    callContextService.resolveCallSession(callId);

            log.info(
                    "INITIAL_GREETING_TIMING: call session resolved. "
                            + "callId={}, durationMs={}",
                    callId,
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - sessionLookupStartNanos
                    )
            );

            if (callSession == null) {
                conversationStarted.remove(callId);
                throw new IllegalStateException(
                        VoiceGatewayMessages.RUNTIME_STATE_UNAVAILABLE
                );
            }

            validateRuntimeContext(callSession);

            StartConversationRequestDto request =
                    StartConversationRequestDto.builder()
                            .callId(callId)
                            .tenantId(callSession.getTenantId())
                            .agentId(callSession.getAgentId())
                            .agentVersion(callSession.getAgentVersion())
                            .flowPublicId(callSession.getFlowPublicId())
                            .language(callSession.getLanguage())
                            .build();

            log.info(
                    "INITIAL_GREETING_TIMING: starting orchestrator. "
                            + "callId={}, elapsedMs={}",
                    callId,
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - conversationStartNanos
                    )
            );

            long orchestratorStartNanos = System.nanoTime();

            conversationOrchestratorService.start(request);

            log.info(
                    "INITIAL_GREETING_TIMING: orchestrator returned. "
                            + "callId={}, orchestratorDurationMs={}, totalDurationMs={}",
                    callId,
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - orchestratorStartNanos
                    ),
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - conversationStartNanos
                    )
            );

        } catch (Exception exception) {
            conversationStarted.remove(callId);

            log.error(
                    "{} Failed to start initial conversation. callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    exception
            );
        }
    }

    // =========================================================
    // TTS REGISTRATION
    // =========================================================

    /**
     * Registers the TTS audio listener for the active call.
     *
     * @param callId application Call ID
     * @param streamId provider stream ID
     */
    private void registerTtsListener(
            String callId,
            String streamId) {

        ttsAudioStreamRegistry.register(
                callId,
                (audioBytes, contentType) ->
                        webSocketSessionRegistry.sendAudio(
                                callId,
                                streamId,
                                audioBytes,
                                contentType
                        )
        );

        log.debug(
                "{} TTS audio listener registered. " +
                        "callId={}, streamId={}",
                VoiceGatewayConstants.LOG_PREFIX,
                callId,
                streamId
        );
    }

    // =========================================================
    // STT INITIALIZATION
    // =========================================================

    /**
     * Starts the streaming STT session for the call.
     *
     * @param request Voice Gateway start request
     * @param language configured conversation language
     */
    private void startSttStreaming(
            VoiceGatewayStartRequestDto request,
            String language) {

        try {

            Integer sampleRate =
                    request.getSampleRate() != null
                            ? request.getSampleRate()
                            : VoiceGatewayConstants.AUDIO_SAMPLE_RATE;

            String audioEncoding =
                    request.getAudioEncoding() != null
                            && !request.getAudioEncoding().isBlank()
                            ? request.getAudioEncoding()
                            : VoiceGatewayConstants.AUDIO_ENCODING;

            sttRuntimeService.startStreaming(
                    request.getCallId(),
                    "auto",
                    sampleRate,
                    audioEncoding,
                    buildSttStreamingListener(
                            request.getCallId(),
                            request.getStreamId()
                    )
            );

            log.info(
                    "{} Streaming STT session initialized. " +
                            "callId={}, streamId={}, language={}, " +
                            "sampleRate={}, encoding={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    request.getCallId(),
                    request.getStreamId(),
                    language,
                    sampleRate,
                    audioEncoding
            );

        } catch (Exception exception) {

            log.error(
                    "{} Failed to initialize streaming STT. " +
                            "callId={}, streamId={}, language={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    request.getCallId(),
                    request.getStreamId(),
                    language,
                    exception
            );

            ttsAudioStreamRegistry.remove(
                    request.getCallId()
            );

            throw exception;
        }
    }

    // =========================================================
    // MEDIA
    // =========================================================

    /**
     * Processes an incoming media packet.
     *
     * <p>
     * The initial conversation is no longer started here.
     * It is started during the Exotel START event. MEDIA packets
     * are therefore responsible only for forwarding caller audio
     * to the streaming STT runtime.
     *
     * @param request Voice Gateway media request
     * @return Voice Gateway response
     */
    @Override
    public VoiceGatewayResponseDto processMedia(
            VoiceGatewayMediaRequestDto request) {

        validateMediaRequest(request);

        log.debug(
                "{} Processing incoming media. " +
                        "callId={}, streamId={}, sequenceNumber={}, chunk={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getStreamId(),
                request.getSequenceNumber(),
                request.getChunk()
        );

        byte[] audioBytes =
                decodeAudio(
                        request.getAudioBase64()
                );

        if (audioBytes.length == 0) {

            log.warn(
                    "{} Empty decoded audio received. callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    request.getCallId()
            );

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_AUDIO_PAYLOAD
            );
        }

        log.debug(
                "{} Streaming audio chunk to STT. " +
                        "callId={}, streamId={}, chunk={}, " +
                        "audioBytes={}, encoding={}, sampleRate={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getStreamId(),
                request.getChunk(),
                audioBytes.length,
                request.getAudioEncoding(),
                request.getSampleRate()
        );

        try {

            sttRuntimeService.streamAudio(
                    request.getCallId(),
                    audioBytes
            );

        } catch (IllegalStateException exception) {

            log.error(
                    "{} Active STT session is unavailable while " +
                            "processing media. callId={}, streamId={}, chunk={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    request.getCallId(),
                    request.getStreamId(),
                    request.getChunk(),
                    exception
            );

            throw exception;
        }

        return null;
    }

    // =========================================================
    // DTMF
    // =========================================================

    /**
     * Processes DTMF input.
     *
     * @param request DTMF request
     * @return Voice Gateway response
     */
    @Override
    public VoiceGatewayResponseDto processDtmf(
            VoiceGatewayDtmfRequestDto request) {

        validateDtmfRequest(request);

        log.info(
                "{} Processing DTMF. " +
                        "callId={}, streamId={}, digit={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getStreamId(),
                request.getDigit()
        );

        return VoiceGatewayResponseDto.builder()
                .callId(
                        request.getCallId()
                )
                .streamId(
                        request.getStreamId()
                )
                .action(
                        VoiceGatewayConstants.ACTION_LISTEN
                )
                .listen(true)
                .build();
    }

    // =========================================================
    // STOP STREAM
    // =========================================================

    /**
     * Stops the Voice Gateway stream and releases all runtime
     * resources associated with the call.
     *
     * @param request stop request
     * @return Voice Gateway response
     */
    @Override
    public VoiceGatewayResponseDto stopStream(
            VoiceGatewayStopRequestDto request) {

        validateStopRequest(request);

        log.info(
                "{} Stopping voice stream. " +
                        "callId={}, providerCallId={}, " +
                        "streamId={}, reason={}",
                VoiceGatewayConstants.LOG_PREFIX,
                request.getCallId(),
                request.getProviderCallId(),
                request.getStreamId(),
                request.getReason()
        );

        stopRuntimeResources(
                request.getCallId()
        );

        return VoiceGatewayResponseDto.builder()
                .callId(
                        request.getCallId()
                )
                .streamId(
                        request.getStreamId()
                )
                .action(
                        VoiceGatewayConstants.ACTION_END
                )
                .endCall(true)
                .build();
    }

    /**
     * Stops STT and removes TTS/WebSocket runtime resources.
     *
     * @param callId application Call ID
     */

    private void stopRuntimeResources(
            String callId) {

        languageDetectionService.remove(callId);

        pendingBargeIns.remove(
                callId
        );

        conversationStarted.remove(
                callId
        );

        try {

            sttRuntimeService.stopStreaming(
                    callId
            );

        } catch (Exception exception) {

            log.warn(
                    "{} Failed to stop STT runtime cleanly. " +
                            "callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    exception
            );
        }

        try {

            ttsAudioStreamRegistry.remove(
                    callId
            );

        } catch (Exception exception) {

            log.warn(
                    "{} Failed to remove TTS runtime state. " +
                            "callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    exception
            );
        }

        try {

            webSocketSessionRegistry.remove(
                    callId
            );

        } catch (Exception exception) {

            log.warn(
                    "{} Failed to remove WebSocket runtime state. " +
                            "callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    exception
            );
        }
    }

    // =========================================================
    // BARGE-IN
    // =========================================================

    /**
     * Processes caller barge-in.
     *
     * @param callId application Call ID
     * @return Voice Gateway response
     */
    @Override
    public VoiceGatewayResponseDto processBargeIn(
            String callId) {

        return processBargeIn(
                callId,
                null
        );
    }

    /**
     * Processes caller barge-in for a specific telephony stream.
     *
     * @param callId application Call ID
     * @param streamId provider stream ID
     * @return Voice Gateway response
     */
    public VoiceGatewayResponseDto processBargeIn(
            String callId,
            String streamId) {


        if (callId == null
                || callId.isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.CALL_ID_REQUIRED
            );
        }

        log.info(
                "{} Confirmed caller barge-in. " +
                        "callId={}, streamId={}",
                VoiceGatewayConstants.LOG_PREFIX,
                callId,
                streamId
        );

        voiceQualityMetricsService.recordInterruption();

        voiceQualityCallRecorder.recordInterruption(
                callId
        );

        /*
         * Interrupt currently generated TTS.
         */
        ttsAudioStreamRegistry.interrupt(
                callId
        );

        /*
         * Clear audio already queued on the provider side.
         */
        if (streamId != null
                && !streamId.isBlank()) {

            webSocketSessionRegistry.clearAudio(
                    callId,
                    streamId
            );
        }

        return VoiceGatewayResponseDto.builder()
                .callId(callId)
                .streamId(streamId)
                .action(VoiceGatewayConstants.ACTION_LISTEN)
                .listen(true)
                .clearAudio(true)
                .build();
    }

    // =========================================================
    // RESPONSE
    // =========================================================

    /**
     * Converts the Conversation Orchestrator response into
     * a provider-neutral Voice Gateway response.
     *
     * @param callId application Call ID
     * @param streamId provider stream ID
     * @param response conversation orchestrator response
     * @return Voice Gateway response
     */
    private VoiceGatewayResponseDto buildResponse(
            String callId,
            String streamId,
            ConversationOrchestratorResponseDto response) {

        if (response == null) {

            log.warn(
                    "{} Conversation Orchestrator returned null. " +
                            "callId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId
            );

            return VoiceGatewayResponseDto.builder()
                    .callId(callId)
                    .streamId(streamId)
                    .action(VoiceGatewayConstants.ACTION_LISTEN)
                    .listen(true)
                    .build();
        }

        String action =
                response.getAction();

        String audioBase64 =
                response.getAudioBase64();

        String audioContentType =
                response.getAudioContentType();

        String responseText =
                response.getResponseText();

        boolean hasAudio =
                audioBase64 != null
                        && !audioBase64.isBlank();


        boolean completed =
                response.isCompleted();

        boolean transferred =
                response.isTransferred();

        if (completed) {

            boolean newlyFinished =
                    voiceQualityCallRecorder.finishCall(
                            callId,
                            "COMPLETED"
                    );

            if (newlyFinished) {

                voiceQualityMetricsService.recordCallCompleted();
            }

        } else if (transferred) {

            boolean newlyTransferred =
                    voiceQualityCallRecorder.finishCall(
                            callId,
                            "TRANSFERRED"
                    );

            if (newlyTransferred) {

                voiceQualityMetricsService.recordCallTransferred();
            }
        }


        boolean liveTtsStreaming =
                ttsAudioStreamRegistry.getListener(
                        callId
                ) != null;

        if (liveTtsStreaming) {

            audioBase64 = null;
            hasAudio = false;
        }

        log.info(
                "{} Building Voice Gateway response. " +
                        "callId={}, streamId={}, action={}, " +
                        "audioPresent={}, liveTtsStreaming={}, " +
                        "responseTextPresent={}, completed={}, transferred={}",
                VoiceGatewayConstants.LOG_PREFIX,
                callId,
                streamId,
                action,
                hasAudio,
                liveTtsStreaming,
                responseText != null
                        && !responseText.isBlank(),
                completed,
                transferred
        );

        VoiceGatewayResponseDto.VoiceGatewayResponseDtoBuilder
                builder =
                VoiceGatewayResponseDto.builder()
                        .callId(callId)
                        .streamId(streamId)
                        .action(action)
                        .responseText(responseText)
                        .audioBase64(audioBase64)
                        .contentType(audioContentType)
                        .audioEncoding(
                                VoiceGatewayConstants.AUDIO_ENCODING
                        )
                        .sampleRate(
                                VoiceGatewayConstants.AUDIO_SAMPLE_RATE
                        )
                        .channels(
                                VoiceGatewayConstants.AUDIO_CHANNELS
                        );

        if (completed) {

            builder
                    .endCall(true)
                    .listen(false);

        } else if (transferred) {

            builder
                    .transfer(true)
                    .listen(false);

        } else if (hasAudio) {

            builder
                    .listen(false);

        } else {

            builder
                    .listen(true);
        }

        return builder.build();
    }

    // =========================================================
    // AUDIO
    // =========================================================

    /**
     * Decodes a Base64 audio payload.
     *
     * @param audioBase64 Base64 audio payload
     * @return decoded audio bytes
     */
    private byte[] decodeAudio(
            String audioBase64) {

        try {

            return Base64.getDecoder()
                    .decode(audioBase64);

        } catch (IllegalArgumentException exception) {

            log.warn(
                    "{} Invalid Base64 audio payload.",
                    VoiceGatewayConstants.LOG_PREFIX
            );

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_AUDIO_PAYLOAD,
                    exception
            );
        }
    }

    // =========================================================
    // RUNTIME VALIDATION
    // =========================================================

    /**
     * Validates the runtime Call Session context.
     *
     * @param callSession Call Session response
     */

    /**
     * Validates the persisted runtime context before the Voice
     * Gateway starts STT or the initial AI conversation.
     *
     * @param callSession Call Session response
     */
    private void validateRuntimeContext(
            CallSessionResponseDto callSession) {

        if (callSession == null) {
            throw new IllegalStateException(
                    VoiceGatewayMessages.RUNTIME_STATE_UNAVAILABLE
            );
        }

        String callId = callSession.getCallId();
        String tenantPublicId = callSession.getTenantId();
        String agentPublicId = callSession.getAgentId();
        String flowPublicId = callSession.getFlowPublicId();

        if (tenantPublicId == null || tenantPublicId.isBlank()
                || agentPublicId == null || agentPublicId.isBlank()
                || flowPublicId == null || flowPublicId.isBlank()) {

            log.error(
                    "{} Required runtime identifiers are missing. "
                            + "callId={}, tenantPresent={}, "
                            + "agentPresent={}, flowPresent={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    tenantPublicId != null && !tenantPublicId.isBlank(),
                    agentPublicId != null && !agentPublicId.isBlank(),
                    flowPublicId != null && !flowPublicId.isBlank()
            );

            throw new IllegalStateException(
                    VoiceGatewayMessages.RUNTIME_STATE_UNAVAILABLE
            );
        }

        Agent agent = agentRepository
                .findByPublicIdAndIsDeleted(
                        agentPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> {
                    log.error(
                            "{} Agent not found or deleted. "
                                    + "callId={}, agentPublicId={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            callId,
                            agentPublicId
                    );

                    return new IllegalStateException(
                            "The Agent assigned to this call "
                                    + "does not exist or has been deleted."
                    );
                });

        if (!Objects.equals(agent.getIsActive(), ACTIVE)) {
            log.error(
                    "{} Agent is inactive. callId={}, agentPublicId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    agentPublicId
            );

            throw new IllegalStateException(
                    "The Agent assigned to this call is inactive."
            );
        }

        String actualTenantPublicId = agentRepository
                .findTenantPublicIdByPublicIdAndIsDeleted(
                        agentPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> new IllegalStateException(
                        "The Tenant assigned to the Agent could not be resolved."
                ));

        if (!Objects.equals(actualTenantPublicId, tenantPublicId)) {

            log.error(
                    "{} Agent tenant does not match Call Session. "
                            + "callId={}, agentPublicId={}, tenantPublicId={}, "
                            + "agentTenantPublicId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    agentPublicId,
                    tenantPublicId,
                    actualTenantPublicId
            );

            // Keep the original tenant-mismatch exception from your source.

            throw new IllegalStateException(
                    "The Agent and Call Session must belong "
                            + "to the same tenant."
            );
        }

        Flow flow = flowRepository
                .findByPublicIdAndIsDeleted(
                        flowPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> {
                    log.error(
                            "{} Flow not found or deleted. "
                                    + "callId={}, flowPublicId={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            callId,
                            flowPublicId
                    );

                    return new IllegalStateException(
                            "The Flow assigned to this call "
                                    + "does not exist or has been deleted."
                    );
                });

        if (!Objects.equals(flow.getIsActive(), ACTIVE)
                || flow.getStatus() != FlowStatus.ACTIVE) {

            log.error(
                    "{} Flow is not active. callId={}, "
                            + "flowPublicId={}, status={}, isActive={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    flowPublicId,
                    flow.getStatus(),
                    flow.getIsActive()
            );

            throw new IllegalStateException(
                    "The Flow assigned to this call is not active."
            );
        }

        String flowAgentPublicId = flowRepository
                .findAgentPublicIdByPublicIdAndIsDeleted(
                        flowPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() -> new IllegalStateException(
                        "The Agent owning the Flow could not be resolved."
                ));

        if (!Objects.equals(flowAgentPublicId, agentPublicId)) {

            log.error(
                    "{} Flow does not belong to the assigned Agent. "
                            + "callId={}, flowPublicId={}, agentPublicId={}, "
                            + "flowAgentPublicId={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    flowPublicId,
                    agentPublicId,
                    flowAgentPublicId
            );

            // Keep the original Flow/Agent mismatch exception from your source.

            throw new IllegalStateException(
                    "The Flow must belong to the Agent assigned "
                            + "to this call."
            );
        }

        log.info(
                "{} Runtime context validation successful. "
                        + "callId={}, tenantPublicId={}, "
                        + "agentPublicId={}, flowPublicId={}",
                VoiceGatewayConstants.LOG_PREFIX,
                callId,
                tenantPublicId,
                agentPublicId,
                flowPublicId
        );
    }


    // =========================================================
    // REQUEST VALIDATION
    // =========================================================

    /**
     * Validates the START event.
     *
     * @param request start request
     */
    private void validateStartRequest(
            VoiceGatewayStartRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_START_EVENT
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.CALL_ID_REQUIRED
            );
        }

        if (request.getStreamId() == null
                || request.getStreamId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.STREAM_ID_REQUIRED
            );
        }
    }

    /**
     * Validates the MEDIA event.
     *
     * @param request media request
     */
    private void validateMediaRequest(
            VoiceGatewayMediaRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_MEDIA_EVENT
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.CALL_ID_REQUIRED
            );
        }

        if (request.getStreamId() == null
                || request.getStreamId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.STREAM_ID_REQUIRED
            );
        }

        if (request.getAudioBase64() == null
                || request.getAudioBase64().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.AUDIO_PAYLOAD_REQUIRED
            );
        }
    }

    /**
     * Validates DTMF input.
     *
     * @param request DTMF request
     */
    private void validateDtmfRequest(
            VoiceGatewayDtmfRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_DTMF_EVENT
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.CALL_ID_REQUIRED
            );
        }

        if (request.getDigit() == null
                || request.getDigit().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.DTMF_DIGIT_REQUIRED
            );
        }
    }

    /**
     * Validates the STOP event.
     *
     * @param request stop request
     */
    private void validateStopRequest(
            VoiceGatewayStopRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.INVALID_STOP_EVENT
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.CALL_ID_REQUIRED
            );
        }

        if (request.getStreamId() == null
                || request.getStreamId().isBlank()) {

            throw new IllegalArgumentException(
                    VoiceGatewayMessages.STREAM_ID_REQUIRED
            );
        }
    }

    // =========================================================
    // STT LISTENER
    // =========================================================

    /**
     * Creates the listener for the active STT session.
     *
     * <p>
     * VAD speech-start events are treated only as possible
     * caller speech. TTS interruption happens after STT
     * provides actual transcript content.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @return STT streaming listener
     */
    private SttStreamingListener
    buildSttStreamingListener(
            String callId,
            String streamId) {

        return new SttStreamingListener() {

            /**
             * Handles partial STT transcription.
             *
             * @param partialCallId application call identifier
             * @param transcript partial transcript
             */
            @Override
            public void onPartialTranscript(
                    String partialCallId,
                    String transcript) {

                if (transcript == null
                        || transcript.isBlank()) {

                    return;
                }

                /*
                 * Do not process barge-in when the agent is not
                 * currently speaking.
                 */
                if (!ttsAudioStreamRegistry.isPlaybackActive(
                        partialCallId
                )) {

                    pendingBargeIns.remove(
                            partialCallId
                    );

                    log.debug(
                            "{} Ignoring partial transcript because TTS " +
                                    "playback is not active. callId={}, transcript={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            partialCallId,
                            transcript
                    );

                    return;
                }

                /*
                 * Ignore very short/noisy STT partials.
                 */
                if (!isMeaningfulBargeInTranscript(
                        transcript
                )) {

                    log.debug(
                            "{} Ignoring weak partial transcript for barge-in. " +
                                    "callId={}, transcript={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            partialCallId,
                            transcript
                    );

                    return;
                }

                log.debug(
                        "{} Partial STT transcript received. " +
                                "callId={}, transcript={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        partialCallId,
                        transcript
                );

                Boolean pending =
                        pendingBargeIns.get(
                                partialCallId
                        );

                if (!Boolean.TRUE.equals(pending)) {

                    return;
                }

                /*
                 * STT has now confirmed meaningful caller speech.
                 */
                pendingBargeIns.remove(
                        partialCallId
                );

                log.info(
                        "{} Caller speech confirmed by STT. " +
                                "Processing TTS barge-in. " +
                                "callId={}, transcript={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        partialCallId,
                        transcript
                );

                processBargeIn(
                        partialCallId,
                        streamId
                );
            }

            /**
             * Determines whether a partial transcript contains enough
             * meaningful speech to be considered a barge-in.
             *
             * @param transcript partial transcript
             * @return true when transcript is meaningful
             */

            private boolean isMeaningfulBargeInTranscript(
                    String transcript) {

                if (transcript == null || transcript.isBlank()) {
                    return false;
                }

                String normalizedTranscript = transcript.trim();
                String normalizedLowercase =
                        normalizedTranscript.toLowerCase(Locale.ROOT);

                /*
                 * Accept common short commands and acknowledgements.
                 * This allows genuine short responses without accepting
                 * arbitrary one-character STT results such as "I".
                 */
                if (normalizedLowercase.equals("ok")
                        || normalizedLowercase.equals("yes")
                        || normalizedLowercase.equals("yeah")
                        || normalizedLowercase.equals("yep")
                        || normalizedLowercase.equals("no")
                        || normalizedLowercase.equals("nope")
                        || normalizedLowercase.equals("stop")
                        || normalizedLowercase.equals("wait")
                        || normalizedTranscript.equals("हो")
                        || normalizedTranscript.equals("नाही")
                        || normalizedTranscript.equals("हाँ")
                        || normalizedTranscript.equals("नहीं")
                        || normalizedTranscript.equals("जी")) {

                    return true;
                }

                if (normalizedTranscript.length() < 3) {
                    return false;
                }

                String[] words = normalizedTranscript.split("\\s+");

                return words.length >= 2
                        || normalizedTranscript.length() >= 8;
            }


            /**
             * Handles final STT transcription.
             *
             * @param response final STT response
             */
            @Override
            public void onFinalTranscript(
                    SttTranscriptionResponse response) {

                if (response == null) {
                    return;
                }

                String finalCallId =
                        response.getCallId();

                String transcript =
                        response.getTranscript();

                String detectedLanguage =
                        response.getLanguage();

                String acceptedLanguage =
                        languageDetectionService.resolveAcceptedLanguage(
                                finalCallId,
                                detectedLanguage,
                                transcript,
                                response.getLanguageProbability()
                        );

                log.info(
                        "STT language decision. " +
                                "callId={}, detectedLanguage={}, " +
                                "acceptedLanguage={}, confidence={}, transcript={}",
                        finalCallId,
                        detectedLanguage,
                        acceptedLanguage,
                        response.getLanguageProbability(),
                        transcript
                );

//                pendingBargeIns.remove(
//                        finalCallId
//                );

                if (finalCallId == null
                        || finalCallId.isBlank()
                        || transcript == null
                        || transcript.isBlank()) {

                    return;
                }

                String normalizedTranscript =
                        normalizeTranscript(
                                transcript
                        );

                if (normalizedTranscript.isBlank()) {
                    return;
                }

                /*
                 * Prevent the same final STT transcript from being
                 * processed repeatedly within a short period.
                 */
                if (isDuplicateFinalTranscript(
                        finalCallId,
                        normalizedTranscript
                )) {

                    log.info(
                            "{} Ignoring duplicate final STT transcript. " +
                                    "callId={}, transcript={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            finalCallId,
                            normalizedTranscript
                    );

                    return;
                }

                /*
                 * STT may deliver a delayed final transcript after the
                 * conversation has already been terminated.
                 *
                 * Never process another transcript once the Call Session
                 * is already ended.
                 */
                CallSessionResponseDto callSession =
                        callContextService.resolveCallSession(
                                finalCallId
                        );

                if (callSession == null
                        || CallSessionStatus.ENDED.equals(
                        callSession.getStatus()
                )) {

                    pendingBargeIns.remove(
                            finalCallId
                    );

                    log.info(
                            "{} Ignoring final STT transcript because the " +
                                    "conversation is already ended. " +
                                    "callId={}, transcript={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            finalCallId,
                            transcript
                    );

                    return;
                }


                log.info(
                        "{} Final transcript accepted for processing. " +
                                "callId={}, detectedLanguage={}, acceptedLanguage={}, " +
                                "confidence={}, transcriptLength={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        finalCallId,
                        detectedLanguage,
                        acceptedLanguage,
                        response.getLanguageProbability(),
                        transcript.length()
                );


                /*
                 * Persist only after duplicate validation.
                 */
                try {

                    boolean playbackActive =
                            ttsAudioStreamRegistry.isPlaybackActive(
                                    finalCallId
                            );

                    boolean callerBargeInPending =
                            Boolean.TRUE.equals(
                                    pendingBargeIns.get(
                                            finalCallId
                                    )
                            );

                    /*
                     * If caller speech was detected by VAD while AI audio was
                     * playing, treat the final STT transcript as a genuine
                     * caller barge-in.
                     */

                    if (playbackActive && callerBargeInPending) {

                        if (!isMeaningfulBargeInTranscript(transcript)) {

                            pendingBargeIns.remove(finalCallId);

                            log.info(
                                    "{} Ignoring weak final STT transcript during AI playback. " +
                                            "callId={}, transcript={}",
                                    VoiceGatewayConstants.LOG_PREFIX,
                                    finalCallId,
                                    transcript
                            );

                        } else {

                            log.info(
                                    "{} Caller final STT confirmed during AI playback. " +
                                            "Processing caller barge-in. callId={}, transcript={}",
                                    VoiceGatewayConstants.LOG_PREFIX,
                                    finalCallId,
                                    transcript
                            );

                            pendingBargeIns.remove(finalCallId);

                            processBargeIn(
                                    finalCallId,
                                    streamId
                            );

                            playbackActive = false;
                        }
                    }


                    /*
                     * If AI is speaking and there was no caller speech
                     * confirmation, treat the transcript as possible echo.
                     */
                    if (playbackActive) {

                        log.info(
                                "{} Ignoring final STT transcript while AI audio " +
                                        "is still playing and caller speech was not confirmed. " +
                                        "callId={}, transcript={}",
                                VoiceGatewayConstants.LOG_PREFIX,
                                finalCallId,
                                transcript
                        );

                        return;
                    }

                    /*
                     * The final transcript has now been handled.
                     */
                    pendingBargeIns.remove(
                            finalCallId
                    );

                    runtimePersistenceService.saveTranscriptMessage(
                            finalCallId,
                            "USER",
                            transcript,
                            detectedLanguage,
                            "STT_STREAMING"
                    );


                    log.info(
                            "{} Final caller transcript persisted. callId={}, " +
                                    "transcriptLength={}, language={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            finalCallId,
                            transcript.length(),
                            detectedLanguage
                    );


                } catch (Exception exception) {

                    log.error(
                            "{} Failed to persist final STT transcript. " +
                                    "callId={}",
                            VoiceGatewayConstants.LOG_PREFIX,
                            finalCallId,
                            exception
                    );
                }


                log.info(
                        "{} Forwarding final transcript to Conversation Orchestrator. " +
                                "callId={}, streamId={}, language={}, transcriptLength={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        finalCallId,
                        streamId,
                        acceptedLanguage,
                        transcript.length()
                );


                /*
                 * IMPORTANT:
                 * processFinalTranscript() in your existing backend
                 * requires FOUR parameters.
                 */
                processFinalTranscript(
                        finalCallId,
                        streamId,
                        transcript,
                        acceptedLanguage
                );
            }

            /**
             * Handles caller speech start.
             *
             * @param speechCallId application call identifier
             */
            @Override
            public void onSpeechStart(
                    String speechCallId) {

                pendingBargeIns.put(
                        speechCallId,
                        true
                );

                log.debug(
                        "{} Possible caller speech detected by VAD. " +
                                "Waiting for STT confirmation. callId={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        speechCallId
                );
            }

            /**
             * Handles caller speech end.
             *
             * @param speechCallId application call identifier
             */
            @Override
            public void onSpeechEnd(
                    String speechCallId) {

                /*
                 * Do not immediately remove the pending state.
                 *
                 * Sarvam may deliver the final transcript slightly after
                 * the speech-end event. The final transcript handler needs
                 * this state to distinguish genuine caller speech from
                 * AI audio echo.
                 */
                log.debug(
                        "{} Caller speech segment ended. " +
                                "Waiting for final STT confirmation. callId={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        speechCallId
                );
            }

            /**
             * Handles streaming STT errors.
             *
             * @param failedCallId application call identifier
             * @param exception streaming exception
             */
            @Override
            public void onError(
                    String failedCallId,
                    Throwable exception) {

                pendingBargeIns.remove(
                        failedCallId
                );

                log.error(
                        "{} Streaming STT failed. callId={}",
                        VoiceGatewayConstants.LOG_PREFIX,
                        failedCallId,
                        exception
                );
            }
        };
    }

    // =========================================================
    // FINAL TRANSCRIPT
    // =========================================================

    /**
     * Continues the conversation after a final STT transcript.
     *
     * @param callId application Call ID
     * @param streamId provider stream identifier
     * @param transcript final transcript
     * @param language detected language
     */
    private void processFinalTranscript(
            String callId,
            String streamId,
            String transcript,
            String language) {

        try {

            ProcessTranscriptRequestDto request =
                    ProcessTranscriptRequestDto
                            .builder()
                            .callId(callId)
                            .transcript(transcript)
                            .language(language)
                            .finalTranscript(true)
                            .build();

            ConversationOrchestratorResponseDto
                    orchestratorResponse =
                    conversationOrchestratorService
                            .processTranscript(
                                    request
                            );


            log.info(
                    "{} Conversation Orchestrator response received. " +
                            "callId={}, action={}, waitingForUser={}, " +
                            "responseTextPresent={}, responseTextLength={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    orchestratorResponse == null
                            ? null : orchestratorResponse.getAction(),
                    orchestratorResponse != null
                            && orchestratorResponse.isWaitingForUser(),
                    orchestratorResponse != null
                            && orchestratorResponse.getResponseText() != null
                            && !orchestratorResponse.getResponseText().isBlank(),
                    orchestratorResponse == null
                            || orchestratorResponse.getResponseText() == null
                            ? 0
                            : orchestratorResponse.getResponseText().length()
            );


            VoiceGatewayResponseDto
                    gatewayResponse =
                    buildResponse(
                            callId,
                            streamId,
                            orchestratorResponse
                    );

            webSocketSessionRegistry.send(
                    callId,
                    gatewayResponse
            );

        } catch (Exception exception) {

            log.error(
                    "{} Failed to process final STT transcript. " +
                            "callId={}, transcript={}",
                    VoiceGatewayConstants.LOG_PREFIX,
                    callId,
                    transcript,
                    exception
            );
        }
    }

    private boolean isDuplicateTranscript(String callId, String transcript) {

        String normalized = normalizeTranscript(transcript);

        String previous = lastProcessedTranscript.get(callId);
        Long previousTime = lastTranscriptTime.get(callId);

        long now = System.currentTimeMillis();

        if (previous != null
                && previous.equals(normalized)
                && previousTime != null
                && (now - previousTime) < 5000) {

            return true;
        }

        lastProcessedTranscript.put(callId, normalized);
        lastTranscriptTime.put(callId, now);

        return false;
    }

    /**
     * Normalizes transcript text for duplicate comparison.
     *
     * @param transcript transcript text
     * @return normalized transcript
     */
    private String normalizeTranscript(
            String transcript) {

        if (transcript == null) {
            return "";
        }

        return transcript
                .trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll(
                        "[^\\p{L}\\p{N}\\s]",
                        ""
                )
                .replaceAll(
                        "\\s+",
                        " "
                )
                .trim();
    }

    /**
     * Checks whether the same final STT transcript was already
     * processed recently for the same call.
     *
     * @param callId call identifier
     * @param normalizedTranscript normalized transcript
     * @return true when transcript is a recent duplicate
     */
    private boolean isDuplicateFinalTranscript(
            String callId,
            String normalizedTranscript) {

        if (callId == null
                || callId.isBlank()
                || normalizedTranscript == null
                || normalizedTranscript.isBlank()) {

            return false;
        }

        long currentTime =
                System.currentTimeMillis();

        String previousTranscript =
                lastProcessedTranscripts.get(
                        callId
                );

        Long previousTime =
                lastProcessedTranscriptTimes.get(
                        callId
                );

        if (previousTranscript != null
                && previousTranscript.equals(
                normalizedTranscript
        )
                && previousTime != null
                && currentTime - previousTime < 5000L) {

            return true;
        }

        lastProcessedTranscripts.put(
                callId,
                normalizedTranscript
        );

        lastProcessedTranscriptTimes.put(
                callId,
                currentTime
        );

        return false;
    }
}