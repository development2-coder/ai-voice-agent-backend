package com.infinitio.aivoiceplatform.stt.service.impl;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderRuntimeResolver;
import com.infinitio.aivoiceplatform.aiprovider.dto.runtime.ResolvedAiProvider;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityMetricsService;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import java.util.Set;
import com.infinitio.aivoiceplatform.exception.BadRequestException;
import com.infinitio.aivoiceplatform.runtimepersistence.RuntimePersistenceService;
import com.infinitio.aivoiceplatform.stt.config.SttProperties;
import com.infinitio.aivoiceplatform.stt.constant.SttMessages;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionRequest;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionResponse;
import com.infinitio.aivoiceplatform.stt.provider.SttProvider;
import com.infinitio.aivoiceplatform.stt.provider.SttStreamingListener;
import com.infinitio.aivoiceplatform.stt.provider.SttStreamingSession;
import com.infinitio.aivoiceplatform.stt.service.SttRuntimeService;
import java.util.ArrayDeque;
import java.util.Deque;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityCallRecorder;
/**
 * Implements runtime speech-to-text business operations.
 *
 * <p>
 * This service is responsible for validating runtime STT requests,
 * validating configured STT capabilities, delegating transcription
 * to the configured provider and persisting runtime transcription
 * results.
 * </p>
 *
 * <p>
 * For realtime transcription, one streaming STT session is maintained
 * for each active application call.
 * </p>
 *
 * <p>
 * Provider-specific URLs, API keys, models and runtime values are
 * obtained from {@link SttProperties} and are never hardcoded in
 * this service.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SttRuntimeServiceImpl
        implements SttRuntimeService {

    /**
     * Stores the original configuration required to recreate
     * a failed realtime STT session.
     */
    private static class StreamingSessionConfig {

        private final String language;

        private final Integer sampleRate;

        private final String audioEncoding;

        private final SttStreamingListener listener;

        private StreamingSessionConfig(
                String language,
                Integer sampleRate,
                String audioEncoding,
                SttStreamingListener listener) {

            this.language = language;
            this.sampleRate = sampleRate;
            this.audioEncoding = audioEncoding;
            this.listener = listener;
        }

        public String getLanguage() {
            return language;
        }

        public Integer getSampleRate() {
            return sampleRate;
        }

        public String getAudioEncoding() {
            return audioEncoding;
        }

        public SttStreamingListener getListener() {
            return listener;
        }
    }

    /**
     * Original configuration for each active call.
     * Required when recreating a failed STT session.
     */
    private final Map<String, StreamingSessionConfig>
            streamingConfigs = new ConcurrentHashMap<>();

    /**
     * Tracks reconnect attempts for each call.
     */
    private final Map<String, AtomicInteger>
            reconnectAttempts = new ConcurrentHashMap<>();

    /**
     * Prevents multiple simultaneous reconnect operations
     * for the same call.
     */
    private final Map<String, AtomicBoolean>
            reconnectingCalls = new ConcurrentHashMap<>();

    /**
     * Tracks scheduled reconnect operations.
     */
    private final Map<String, ScheduledFuture<?>>
            reconnectTasks = new ConcurrentHashMap<>();

    private final VoiceQualityCallRecorder voiceQualityCallRecorder;

    /**
     * Dedicated scheduler for STT reconnection.
     */
    private final ScheduledExecutorService
            sttReconnectScheduler =
            Executors.newScheduledThreadPool(2);

    /**
     * Maximum automatic reconnect attempts.
     */
    private static final int MAX_STT_RECONNECT_ATTEMPTS = 3;

    /**
     * Reconnect delays: 1 second, 2 seconds, 4 seconds.
     */
    private static final long[] STT_RECONNECT_DELAYS_MS = {
            1000L,
            2000L,
            4000L
    };

    /**
     * Configured runtime STT provider.
     */
    private final AiProviderRuntimeResolver aiProviderRuntimeResolver;

    private final VoiceQualityMetricsService
            voiceQualityMetricsService;

    private final Map<String, SttProvider> streamingProviders =
            new ConcurrentHashMap<>();

    /**
     * Runtime STT configuration.
     */
    private final SttProperties sttProperties;

    /**
     * Runtime persistence service.
     */
    private final RuntimePersistenceService
            runtimePersistenceService;

    /**
     * Active realtime STT sessions.
     *
     * <p>
     * The key is the application call identifier.
     * </p>
     */
    private final Map<String, SttStreamingSession>
            streamingSessions =
            new ConcurrentHashMap<>();

    /**
     * Audio packets received while a realtime STT session is
     * being established.
     *
     * <p>
     * Exotel can start sending MEDIA packets immediately after
     * the WebSocket START event. Sarvam STT establishment is
     * asynchronous, therefore a small temporary queue prevents
     * the first audio packets from being lost.
     * </p>
     */
    private final Map<String, Deque<byte[]>>
            pendingAudio =
            new ConcurrentHashMap<>();


    /**
     * Call IDs whose realtime STT provider connection has failed.
     *
     * Audio must not be buffered indefinitely after a provider failure.
     */
    private final Set<String> failedStreamingCalls =
            ConcurrentHashMap.newKeySet();

    private final Map<String, Long> speechStartNanos =
            new ConcurrentHashMap<>();

    private final Map<String, Long> speechEndNanos =
            new ConcurrentHashMap<>();

    private final Set<String> firstPartialRecorded =
            ConcurrentHashMap.newKeySet();

    /**
     * Maximum number of audio packets retained while STT
     * initialization is in progress.
     *
     * <p>
     * Exotel normally sends very small media packets, therefore
     * this provides a short startup buffer without allowing
     * unbounded memory growth.
     * </p>
     */
    private static final int MAX_PENDING_AUDIO_PACKETS = 50;

    /**
     * Performs synchronous speech-to-text transcription.
     *
     * @param request STT transcription request
     * @return transcription response
     */
    @Override
    public SttTranscriptionResponse transcribe(
            SttTranscriptionRequest request) {

        validateRequest(request);
        validateLanguage(request.getLanguage());
        validateAudioSize(request.getAudio());

        ResolvedAiProvider<SttProvider> resolved =
                aiProviderRuntimeResolver.resolveStt(
                        request.getCallId()
                );

        SttProvider selectedProvider =
                resolved.getProvider();

        request.setProvider(
                resolved.getProviderCode()
        );

        request.setModel(
                resolved.getModelCode()
        );

        log.info(
                "Starting STT transcription. callId={}, provider={}, model={}, language={}, audioSizeBytes={}",
                request.getCallId(),
                resolved.getProviderCode(),
                resolved.getModelCode(),
                request.getLanguage(),
                request.getAudio().length
        );

        long startTime = System.currentTimeMillis();

        try {

            SttTranscriptionResponse response =
                    selectedProvider.transcribe(request);

            long latencyMs =
                    System.currentTimeMillis() - startTime;



            voiceQualityMetricsService.recordLatency(
                    "stt_batch",
                    resolved.getProviderCode(),
                    latencyMs
            );

            voiceQualityCallRecorder.recordSttLatency(
                    request.getCallId(),
                    resolved.getProviderCode(),
                    latencyMs
            );

            if (response == null) {

                throw new IllegalStateException(
                        SttMessages.TRANSCRIPTION_FAILED
                );
            }

            enrichResponse(
                    request,
                    response,
                    latencyMs
            );

            runtimePersistenceService.saveStt(
                    request,
                    response
            );

            log.info(
                    "STT transcription completed. callId={}, provider={}, model={}, latencyMs={}",
                    response.getCallId(),
                    response.getProvider(),
                    request.getModel(),
                    response.getLatencyMs()
            );

            return response;

        } catch (BadRequestException exception) {

            throw exception;

        } catch (Exception exception) {

            log.error(
                    "STT transcription failed. callId={}, provider={}",
                    request.getCallId(),
                    resolved.getProviderCode(),
                    exception
            );

            voiceQualityMetricsService.recordProviderError(
                    "stt_batch",
                    resolved.getProviderCode()
            );

            voiceQualityCallRecorder.recordError(
                    request.getCallId()
            );

            throw new IllegalStateException(
                    SttMessages.TRANSCRIPTION_FAILED,
                    exception
            );
        }
    }

    /**
     * Starts a realtime STT streaming session.
     *
     * @param callId application call identifier
     * @param language conversation language
     * @param sampleRate audio sample rate
     * @param audioEncoding audio encoding
     * @param listener streaming result listener
     */
    /**
     * Starts a realtime STT streaming session.
     *
     * <p>
     * The provider session is created before it is registered in the
     * active session map. Exotel can send MEDIA packets concurrently
     * with this operation, therefore packets received before the
     * provider session becomes available are temporarily buffered and
     * flushed after successful initialization.
     * </p>
     *
     * @param callId application call identifier
     * @param language conversation language
     * @param sampleRate audio sample rate
     * @param audioEncoding audio encoding
     * @param listener streaming result listener
     */
    @Override
    public void startStreaming(
            String callId,
            String language,
            Integer sampleRate,
            String audioEncoding,
            SttStreamingListener listener) {

        validateStreamingRequest(
                callId,
                language,
                sampleRate,
                audioEncoding,
                listener
        );

        validateLanguage(language);

        stopStreaming(callId);

        ResolvedAiProvider<SttProvider> resolved =
                aiProviderRuntimeResolver.resolveStreamingStt(
                        callId
                );

        SttProvider selectedProvider =
                resolved.getProvider();

        streamingProviders.put(
                callId,
                selectedProvider
        );

// Save the actual provider selected for this streaming call.
        voiceQualityCallRecorder.recordSttProvider(
                callId,
                selectedProvider.getProviderCode()
        );

        pendingAudio.remove(callId);
        failedStreamingCalls.remove(callId);

        reconnectAttempts.remove(callId);
        reconnectingCalls.remove(callId);

        StreamingSessionConfig sessionConfig =
                new StreamingSessionConfig(
                        language,
                        sampleRate,
                        audioEncoding,
                        listener
                );

        streamingConfigs.put(
                callId,
                sessionConfig
        );

        log.info(
                "Starting realtime STT session. callId={}, provider={}, " +
                        "language={}, sampleRate={}, encoding={}",
                callId,
                selectedProvider.getProviderCode(),
                language,
                sampleRate,
                audioEncoding
        );

        try {

            /*
             * The provider implementation creates the session object
             * and starts its WebSocket connection.
             */
            SttStreamingListener guardedListener =
                    new SttStreamingListener() {

                        @Override
                        public void onPartialTranscript(
                                String failedCallId,
                                String transcript) {

                            if (failedStreamingCalls.contains(failedCallId)) {
                                return;
                            }

                            if (transcript != null && !transcript.isBlank()) {

                                Long speechStart =
                                        speechStartNanos.get(failedCallId);


                                if (speechStart != null
                                        && firstPartialRecorded.add(failedCallId)) {

                                    long latencyMs =
                                            TimeUnit.NANOSECONDS.toMillis(
                                                    System.nanoTime() - speechStart
                                            );

                                    // Existing Prometheus metric.
                                    voiceQualityMetricsService.recordLatency(
                                            "stt_first_partial",
                                            selectedProvider.getProviderCode(),
                                            latencyMs
                                    );

                                    // Save streaming STT latency for this speech segment.
                                    voiceQualityCallRecorder.recordSttLatency(
                                            failedCallId,
                                            selectedProvider.getProviderCode(),
                                            latencyMs
                                    );

                                    // Save first transcript latency for the entire call.
                                    voiceQualityCallRecorder.recordFirstTranscriptLatency(
                                            failedCallId,
                                            latencyMs
                                    );

                                    log.info(
                                            "Voice quality STT latency recorded. callId={}, provider={}, latencyMs={}",
                                            failedCallId,
                                            selectedProvider.getProviderCode(),
                                            latencyMs
                                    );
                                }

                            }

                            listener.onPartialTranscript(
                                    failedCallId,
                                    transcript
                            );
                        }

                        @Override
                        public void onFinalTranscript(
                                SttTranscriptionResponse response) {

                            if (response != null
                                    && !failedStreamingCalls.contains(
                                    response.getCallId())) {

                                Long speechEnd =
                                        speechEndNanos.remove(response.getCallId());

                                if (speechEnd != null) {

                                    long finalizationLatencyMs =
                                            TimeUnit.NANOSECONDS.toMillis(
                                                    System.nanoTime() - speechEnd
                                            );

                                    voiceQualityMetricsService.recordLatency(
                                            "stt_finalization",
                                            selectedProvider.getProviderCode(),
                                            finalizationLatencyMs
                                    );
                                }

                                speechStartNanos.remove(response.getCallId());

                                firstPartialRecorded.remove(response.getCallId());

                                listener.onFinalTranscript(response);
                            }
                        }

                        @Override
                        public void onSpeechStart(String failedCallId) {

                            if (!failedStreamingCalls.contains(failedCallId)) {

                                speechStartNanos.put(
                                        failedCallId,
                                        System.nanoTime()
                                );

                                speechEndNanos.remove(failedCallId);

                                firstPartialRecorded.remove(failedCallId);

                                listener.onSpeechStart(failedCallId);
                            }
                        }

                        @Override
                        public void onSpeechEnd(String failedCallId) {

                            if (!failedStreamingCalls.contains(failedCallId)) {

                                speechEndNanos.put(
                                        failedCallId,
                                        System.nanoTime()
                                );

                                listener.onSpeechEnd(failedCallId);
                            }
                        }

                        @Override
                        public void onError(
                                String failedCallId,
                                Throwable exception) {

                            voiceQualityMetricsService.recordProviderError(
                                    "stt_stream",
                                    selectedProvider.getProviderCode()
                            );

                            voiceQualityCallRecorder.recordError(
                                    failedCallId
                            );

                            failedStreamingCalls.add(failedCallId);

                            pendingAudio.remove(failedCallId);

                            streamingSessions.remove(failedCallId);

                            streamingProviders.remove(failedCallId);

                            log.error(
                                    "Realtime STT failed; session removed and " +
                                            "pending audio discarded. callId={}",
                                    failedCallId,
                                    exception
                            );

                            listener.onError(
                                    failedCallId,
                                    exception
                            );
                        }
                    };

            SttStreamingSession session =
                    selectedProvider.openStreamingSession(
                            callId,
                            resolved.getModelCode(),
                            language,
                            sampleRate,
                            audioEncoding,
                            guardedListener
                    );

            if (session == null) {

                throw new IllegalStateException(
                        SttMessages.STREAMING_SESSION_NOT_OPEN
                );
            }

            /*
             * IMPORTANT:
             *
             * Always register the session here, regardless of whether
             * the provider WebSocket is currently open.
             *
             * streamAudio() can therefore buffer MEDIA packets while
             * the provider connection is being established.
             */
            streamingSessions.put(
                    callId,
                    session
            );

            /*
             * Register the provider-ready callback before checking the
             * current connection state.
             *
             * The Sarvam WebSocket is established asynchronously. Therefore
             * the provider may become ready after this method returns.
             */
            session.setReadyListener(
                    () -> flushPendingAudio(
                            callId,
                            session
                    )
            );

            log.info(
                    "Realtime STT application session registered. " +
                            "callId={}, provider={}, providerSocketOpen={}",
                    callId,
                    selectedProvider.getProviderCode(),
                    session.isOpen()
            );

            /*
             * Handle the race where the provider WebSocket became ready
             * before the ready listener was registered.
             */
            if (session.isOpen()) {

                flushPendingAudio(
                        callId,
                        session
                );
            }

        } catch (BadRequestException exception) {

            pendingAudio.remove(callId);

            throw exception;

        } catch (Exception exception) {

            // Mark the call as failed so incoming Exotel packets are dropped.
            failedStreamingCalls.add(callId);

            pendingAudio.remove(callId);
            streamingSessions.remove(callId);

            streamingProviders.remove(callId);
            streamingConfigs.remove(callId);

            log.error(
                    "Unable to start realtime STT session. " +
                            "Call marked as failed; incoming audio will be dropped. " +
                            "callId={}, provider={}",
                    callId,
                    selectedProvider.getProviderCode(),
                    exception
            );

            throw new IllegalStateException(
                    SttMessages.STREAMING_START_FAILED,
                    exception
            );
        }
    }

    @Override
    public void markStreamingFailed(String callId) {

        if (callId == null || callId.isBlank()) {
            return;
        }

        failedStreamingCalls.add(callId);
        pendingAudio.remove(callId);
        streamingSessions.remove(callId);
        streamingProviders.remove(callId);
        streamingConfigs.remove(callId);

        log.warn(
                "Realtime STT marked as failed. Pending audio cleared. callId={}",
                callId
        );
    }

    /**
     * Sends an audio chunk to the active realtime STT session.
     *
     * @param callId application call identifier
     * @param audio audio chunk
     */
    /**
     * Sends an audio chunk to the active realtime STT session.
     *
     * <p>
     * Exotel may send MEDIA immediately after the WebSocket START
     * event while the provider-side Sarvam STT WebSocket is still
     * being established. When no active STT session is available,
     * the audio packet is temporarily buffered instead of causing
     * the Voice Gateway to fail.
     * </p>
     *
     * @param callId application call identifier
     * @param audio audio chunk
     */
//    @Override
//    public void streamAudio(
//            String callId,
//            byte[] audio) {
//
//        validateCallId(callId);
//
//        if (audio == null
//                || audio.length == 0) {
//
//            return;
//        }
//
//        validateAudioSize(audio);
//
////        if (failedStreamingCalls.contains(callId)) {
////
////            log.warn(
////                    "Dropping Exotel audio because realtime STT has failed. " +
////                            "callId={}, audioSizeBytes={}",
////                    callId,
////                    audio.length
////            );
////
////            return;
////        }
////
////        SttStreamingSession session =
////                streamingSessions.get(callId);
//
//        /*
//         * This should no longer be the normal startup failure path.
//         * It can still occur if MEDIA arrives before startStreaming()
//         * creates the application session.
//         */
////
//
//        if (failedStreamingCalls.contains(callId)) {
//
//            log.warn(
//                    "Dropping Exotel audio because realtime STT has failed. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length
//            );
//
//            return;
//        }
//
//        SttStreamingSession session =
//                streamingSessions.get(callId);
//
//        if (session == null) {
//
//            log.debug(
//                    "STT session is not registered yet; buffering startup audio. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length
//            );
//
//            bufferPendingAudio(callId, audio);
//            return;
//        }
//
//        if (!session.isOpen()) {
//
//            log.debug(
//                    "STT provider is not ready yet. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length
//            );
//
//            bufferPendingAudio(callId, audio);
//            return;
//        }
//
//        try {
//
//            session.sendAudio(audio);
//
//            log.debug(
//                    "Audio forwarded to STT successfully. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length
//            );
//
//        } catch (Exception exception) {
//
//            log.error(
//                    "Unable to forward audio to STT provider. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length,
//                    exception
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.STREAMING_AUDIO_FAILED,
//                    exception
//            );
//        }
//
//
//        /*
//         * Provider WebSocket is still connecting.
//         */
//
////        boolean sessionOpen =
////                session.isOpen();
////
////        log.debug(
////                "STT session state before audio forwarding. " +
////                        "callId={}, sessionOpen={}, audioSizeBytes={}",
////                callId,
////                sessionOpen,
////                audio.length
////        );
////
////        if (!session.isOpen()) {
////
////            log.debug(
////                    "STT provider WebSocket is not ready. " +
////                            "Buffering Exotel audio. callId={}, " +
////                            "audioSizeBytes={}",
////                    callId,
////                    audio.length
////            );
////
////            bufferPendingAudio(
////                    callId,
////                    audio
////            );
////
////            return;
////        }
//
////        boolean sessionOpen = session.isOpen();
////
////        log.info(
////                "STT audio forwarding state. callId={}, " +
////                        "sessionOpen={}, audioSizeBytes={}",
////                callId,
////                sessionOpen,
////                audio.length
////        );
////
////        if (!sessionOpen) {
////            log.warn(
////                    "STT session is not open; audio cannot be forwarded. " +
////                            "callId={}, audioSizeBytes={}",
////                    callId,
////                    audio.length
////            );
////
////            bufferPendingAudio(callId, audio);
////            return;
////        }
//
//        try {
//
//            session.sendAudio(audio);
//
//        } catch (Exception exception) {
//
//            log.error(
//                    "Unable to forward audio to STT provider. " +
//                            "callId={}, audioSizeBytes={}",
//                    callId,
//                    audio.length,
//                    exception
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.STREAMING_AUDIO_FAILED,
//                    exception
//            );
//        }
//    }


    @Override
    public void streamAudio(
            String callId,
            byte[] audio) {

        validateCallId(callId);

        if (audio == null || audio.length == 0) {
            return;
        }

        validateAudioSize(audio);

        if (failedStreamingCalls.contains(callId)) {
            log.warn(
                    "Dropping Exotel audio because realtime STT has failed. " +
                            "callId={}, audioSizeBytes={}",
                    callId,
                    audio.length
            );
            return;
        }

        SttStreamingSession session =
                streamingSessions.get(callId);

        if (session == null || !session.isOpen()) {

            log.debug(
                    "STT session is unavailable or not ready. " +
                            "Buffering audio. callId={}, sessionExists={}, " +
                            "audioSizeBytes={}",
                    callId,
                    session != null,
                    audio.length
            );

            bufferPendingAudio(callId, audio);
            return;
        }

        try {
            // Send each Exotel media packet exactly once.
            session.sendAudio(audio);

            log.debug(
                    "Audio forwarded to STT successfully. " +
                            "callId={}, audioSizeBytes={}",
                    callId,
                    audio.length
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to forward audio to STT provider. " +
                            "callId={}, audioSizeBytes={}",
                    callId,
                    audio.length,
                    exception
            );

            throw new IllegalStateException(
                    SttMessages.STREAMING_AUDIO_FAILED,
                    exception
            );
        }
    }


    /**
     * Buffers one audio packet received before the realtime STT
     * session becomes ready.
     *
     * @param callId application call identifier
     * @param audio audio packet
     */
    private void bufferPendingAudio(
            String callId,
            byte[] audio) {

        Deque<byte[]> queue =
                pendingAudio.computeIfAbsent(
                        callId,
                        key -> new ArrayDeque<>()
                );

        synchronized (queue) {

            if (queue.size() >= MAX_PENDING_AUDIO_PACKETS) {

                queue.pollFirst();

                log.warn(
                        "STT pending audio buffer reached maximum size. " +
                                "Oldest packet removed. callId={}, " +
                                "maxPackets={}",
                        callId,
                        MAX_PENDING_AUDIO_PACKETS
                );
            }

            queue.addLast(
                    audio.clone()
            );

            log.debug(
                    "STT audio buffered. callId={}, queueSize={}, " +
                            "audioSizeBytes={}",
                    callId,
                    queue.size(),
                    audio.length
            );
        }
    }

    /**
     * Flushes audio packets accumulated while the provider
     * WebSocket was connecting.
     *
     * @param callId application call identifier
     * @param session active STT session
     */
    private void flushPendingAudio(
            String callId,
            SttStreamingSession session) {

        if (session == null
                || !session.isOpen()) {

            return;
        }

        Deque<byte[]> queue =
                pendingAudio.remove(callId);

        if (queue == null
                || queue.isEmpty()) {

            return;
        }

        int packetCount = 0;

        synchronized (queue) {

            while (!queue.isEmpty()) {

                byte[] audio =
                        queue.pollFirst();

                if (audio == null
                        || audio.length == 0) {

                    continue;
                }

                try {

                    session.sendAudio(audio);

                    packetCount++;

                } catch (Exception exception) {

                    /*
                     * Put the current packet back so the packet is
                     * not silently lost if provider transmission fails.
                     */
                    queue.addFirst(audio);

                    pendingAudio.put(
                            callId,
                            queue
                    );

                    log.error(
                            "Unable to flush buffered STT audio. " +
                                    "callId={}, flushedPackets={}",
                            callId,
                            packetCount,
                            exception
                    );

                    return;
                }

                log.debug(
                        "Pending STT audio forwarded successfully. " +
                                "callId={}, packetCount={}, audioSizeBytes={}",
                        callId,
                        packetCount,
                        audio.length
                );
            }
        }

        log.info(
                "Buffered STT audio flushed. callId={}, packets={}",
                callId,
                packetCount
        );
    }

    /**
     * Signals the end of the current conversational turn.
     *
     * @param callId application call identifier
     */
    @Override
    public void finishStreamingTurn(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        SttStreamingSession session =
                streamingSessions.get(callId);

        if (session == null
                || !session.isOpen()) {

            return;
        }

        try {

            session.finishTurn();

        } catch (Exception exception) {

            log.warn(
                    "Unable to finish realtime STT turn. callId={}",
                    callId,
                    exception
            );
        }
    }

    /**
     * Stops the realtime STT session.
     *
     * @param callId application call identifier
     */
    @Override
    public void stopStreaming(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        pendingAudio.remove(callId);

        speechStartNanos.remove(callId);
        speechEndNanos.remove(callId);
        firstPartialRecorded.remove(callId);

        streamingConfigs.remove(callId);

        streamingProviders.remove(callId);

        SttStreamingSession session =
                streamingSessions.remove(callId);

        if (session == null) {

            return;
        }

        try {

            session.close();

        } catch (Exception exception) {

            log.warn(
                    "Unable to close realtime STT session. callId={}",
                    callId,
                    exception
            );
        }

        log.info(
                "Realtime STT session stopped. callId={}",
                callId
        );
    }

    /**
     * Validates a synchronous STT request.
     *
     * <p>
     * Provider and model are intentionally not required here.
     * Provider-specific runtime configuration is resolved from
     * {@link SttProperties}.
     * </p>
     *
     * @param request STT request
     */
    private void validateRequest(
            SttTranscriptionRequest request) {

        if (request == null) {

            throw new BadRequestException(
                    SttMessages.TRANSCRIPTION_REQUEST_REQUIRED
            );
        }

        validateCallId(
                request.getCallId()
        );

        if (request.getAudio() == null
                || request.getAudio().length == 0) {

            throw new BadRequestException(
                    SttMessages.AUDIO_REQUIRED
            );
        }

        if (request.getLanguage() == null
                || request.getLanguage().isBlank()) {

            throw new BadRequestException(
                    SttMessages.LANGUAGE_REQUIRED
            );
        }
    }

    /**
     * Validates STT provider configuration.
     */

    /**
     * Validates realtime STT streaming parameters.
     *
     * @param callId application call identifier
     * @param language conversation language
     * @param sampleRate audio sample rate
     * @param audioEncoding audio encoding
     * @param listener streaming listener
     */
    private void validateStreamingRequest(
            String callId,
            String language,
            Integer sampleRate,
            String audioEncoding,
            SttStreamingListener listener) {

        validateCallId(callId);

        if (language == null
                || language.isBlank()) {

            throw new BadRequestException(
                    SttMessages.LANGUAGE_REQUIRED
            );
        }

        if (sampleRate == null) {

            throw new BadRequestException(
                    SttMessages.STREAMING_SAMPLE_RATE_REQUIRED
            );
        }

        if (sampleRate <= 0) {

            throw new BadRequestException(
                    SttMessages.STREAMING_SAMPLE_RATE_INVALID
            );
        }

        if (audioEncoding == null
                || audioEncoding.isBlank()) {

            throw new BadRequestException(
                    SttMessages.STREAMING_AUDIO_ENCODING_REQUIRED
            );
        }

        if (listener == null) {

            throw new BadRequestException(
                    SttMessages.STREAMING_LISTENER_REQUIRED
            );
        }
    }

    /**
     * Validates an application call identifier.
     *
     * @param callId application call identifier
     */
    private void validateCallId(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            throw new BadRequestException(
                    SttMessages.CALL_ID_REQUIRED
            );
        }
    }

    /**
     * Validates whether a language is configured as supported.
     *
     * @param language requested language
     */
    private void validateLanguage(
            String language) {

        List<String> supportedLanguages =
                sttProperties.getSupportedLanguages();

        if (supportedLanguages == null
                || supportedLanguages.isEmpty()) {

            log.warn(
                    "No STT supported languages are configured."
            );

            return;
        }

        String requestedLanguage =
                language != null
                        ? language.trim()
                        : "";

        if ("auto".equalsIgnoreCase(requestedLanguage)) {

            log.debug(
                    "STT automatic language detection enabled."
            );

            return;
        }

        boolean supported =
                supportedLanguages.stream()
                        .filter(
                                configuredLanguage ->
                                        configuredLanguage != null
                        )
                        .map(
                                String::trim
                        )
                        .anyMatch(
                                configuredLanguage ->
                                        configuredLanguage.equalsIgnoreCase(
                                                requestedLanguage
                                        )
                        );

        if (!supported) {

            log.warn(
                    "Unsupported STT language requested. " +
                            "language={}",
                    language
            );

            throw new BadRequestException(
                    SttMessages.LANGUAGE_NOT_SUPPORTED
            );
        }
    }

    /**
     * Validates the configured maximum audio size.
     *
     * @param audio audio bytes
     */
    private void validateAudioSize(
            byte[] audio) {

        Long maxAudioSizeBytes =
                sttProperties.getMaxAudioSizeBytes();

        if (maxAudioSizeBytes == null) {

            log.warn(
                    "Maximum STT audio size is not configured."
            );

            return;
        }

        if (maxAudioSizeBytes <= 0) {

            log.error(
                    "Invalid maximum STT audio size configuration. " +
                            "maxAudioSizeBytes={}",
                    maxAudioSizeBytes
            );

            return;
        }

        if (audio.length > maxAudioSizeBytes) {

            log.warn(
                    "STT audio size exceeds configured limit. " +
                            "sizeBytes={}, maxSizeBytes={}",
                    audio.length,
                    maxAudioSizeBytes
            );

            throw new BadRequestException(
                    SttMessages.AUDIO_SIZE_EXCEEDED
            );
        }
    }

    /**
     * Validates the configured runtime STT provider.
     *
     * <p>
     * The provider implementation must match the provider selected
     * through external runtime configuration.
     * </p>
     */
//    private void validateProvider() {
//
//        if (sttProvider == null) {
//
//            log.error(
//                    "STT runtime provider is not configured."
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.PROVIDER_NOT_CONFIGURED
//            );
//        }
//
//        String configuredProvider =
//                sttProperties.getProvider();
//
//        if (configuredProvider == null
//                || configuredProvider.isBlank()) {
//
//            log.error(
//                    "STT provider configuration is missing."
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.PROVIDER_NOT_CONFIGURED
//            );
//        }
//
//        String runtimeProvider =
//                selectedProvider.getProviderCode();
//
//        if (runtimeProvider == null
//                || runtimeProvider.isBlank()) {
//
//            log.error(
//                    "STT provider returned an empty provider code."
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.PROVIDER_NOT_CONFIGURED
//            );
//        }
//
//        if (!configuredProvider.trim()
//                .equalsIgnoreCase(
//                        runtimeProvider.trim()
//                )) {
//
//            log.error(
//                    "Configured STT provider does not match " +
//                            "runtime provider. configuredProvider={}, " +
//                            "runtimeProvider={}",
//                    configuredProvider,
//                    runtimeProvider
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.PROVIDER_NOT_CONFIGURED
//            );
//        }
//
//        if (!sttProvider.isAvailable()) {
//
//            log.error(
//                    "Configured STT provider is unavailable. " +
//                            "provider={}",
//                    runtimeProvider
//            );
//
//            throw new IllegalStateException(
//                    SttMessages.PROVIDER_UNAVAILABLE
//            );
//        }
//    }

    /**
     * Enriches a provider response with runtime information.
     *
     * @param request original STT request
     * @param response provider response
     * @param latencyMs runtime latency
     */
    private void enrichResponse(
            SttTranscriptionRequest request,
            SttTranscriptionResponse response,
            long latencyMs) {

        response.setCallId(
                request.getCallId()
        );

        if (response.getLatencyMs() == null) {

            response.setLatencyMs(
                    latencyMs
            );
        }

        if (response.getLanguage() == null
                || response.getLanguage().isBlank()) {

            response.setLanguage(
                    request.getLanguage()
            );
        }

        response.setFinalTranscript(
                request.isFinalTranscript()
        );

        if (response.getProvider() == null
                || response.getProvider().isBlank()) {

            response.setProvider(
                    request.getProvider()
            );
        }
    }

    /**
     * Removes and closes a streaming session.
     *
     * @param callId application call identifier
     * @param session streaming session
     */
    private void removeAndCloseSession(
            String callId,
            SttStreamingSession session) {

        streamingSessions.remove(
                callId,
                session
        );

        try {

            session.close();

        } catch (Exception exception) {

            log.debug(
                    "Unable to close realtime STT session. " +
                            "callId={}",
                    callId,
                    exception
            );
        }
    }

    @PreDestroy
    public void shutdownSttReconnectScheduler() {

        log.info("Shutting down STT reconnect scheduler.");

        sttReconnectScheduler.shutdown();

        try {

            if (!sttReconnectScheduler.awaitTermination(
                    5,
                    TimeUnit.SECONDS)) {

                sttReconnectScheduler.shutdownNow();
            }

        } catch (InterruptedException exception) {

            sttReconnectScheduler.shutdownNow();

            Thread.currentThread().interrupt();
        }
    }
}