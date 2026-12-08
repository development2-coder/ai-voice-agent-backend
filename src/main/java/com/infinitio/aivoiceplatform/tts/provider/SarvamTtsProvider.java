package com.infinitio.aivoiceplatform.tts.provider;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.TimeUnit;

import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityMetricsService;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.infinitio.aivoiceplatform.tts.config.TtsProperties;
import com.infinitio.aivoiceplatform.tts.constant.TtsMessages;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisRequest;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisResponse;
import com.infinitio.aivoiceplatform.tts.streaming.TtsAudioStreamListener;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityCallRecorder;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;

/**
 * Implements Sarvam text-to-speech provider integration.
 *
 * <p>
 * Provider endpoint, authentication, model, speaker, sample rate,
 * output codec and other runtime values are loaded from external
 * configuration through {@link TtsProperties}.
 * </p>
 *
 * <p>
 * The provider supports both synchronous and streaming TTS execution.
 * During streaming execution, audio chunks received from Sarvam are
 * immediately forwarded to the supplied listener while the complete
 * audio is also collected for the existing storage and persistence flow.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SarvamTtsProvider implements TtsProvider {

    /**
     * Sarvam provider code.
     */
    private static final String PROVIDER_CODE = "sarvam";

    /**
     * WebClient used for Sarvam requests.
     */
    private final WebClient sarvamWebClient;

    /**
     * Runtime TTS configuration.
     */
    private final TtsProperties ttsProperties;

    private final VoiceQualityMetricsService
            voiceQualityMetricsService;

    private final VoiceQualityCallRecorder voiceQualityCallRecorder;

    /**
     * {@inheritDoc}
     */
    @Override
    public String getProviderCode() {

        return PROVIDER_CODE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TtsSynthesisResponse synthesize(
            TtsSynthesisRequest request) {

        return synthesizeInternal(
                request,
                null
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Audio chunks are forwarded immediately to the supplied
     * listener while the complete response is collected for
     * the existing TTS storage and persistence flow.
     * </p>
     */
    @Override
    public TtsSynthesisResponse synthesizeStreaming(
            TtsSynthesisRequest request,
            TtsAudioStreamListener listener) {

        return synthesizeInternal(
                request,
                listener
        );
    }

    /**
     * Executes synchronous or streaming Sarvam TTS synthesis.
     *
     * @param request TTS synthesis request
     * @param listener optional audio stream listener
     * @return TTS synthesis response
     */
    private TtsSynthesisResponse synthesizeInternal(
            TtsSynthesisRequest request,
            TtsAudioStreamListener listener) {

        long startTime =
                System.currentTimeMillis();

        validateRequest(request);

        String language =
                request.getLanguage().trim();

        String speaker =
                request.getSpeaker() != null
                        && !request.getSpeaker().isBlank()
                        ? request.getSpeaker().trim()
                        : resolveDefaultSpeaker();

        Double pace =
                request.getPace() != null
                        ? request.getPace()
                        : ttsProperties.getDefaultPace();

        Integer speechSampleRate =
                request.getSpeechSampleRate() != null
                        ? request.getSpeechSampleRate()
                        : ttsProperties.getDefaultSpeechSampleRate();

        String outputAudioCodec =
                resolveOutputAudioCodec();

        log.info(
                "TTS_OUTBOUND_FORMAT: callId={}, codec={}, sampleRate={}",
                request.getCallId(),
                outputAudioCodec,
                speechSampleRate
        );

        log.info(
                "Starting Sarvam TTS synthesis. " +
                        "callId={}, language={}, speaker={}, " +
                        "textLength={}, finalResponse={}, streaming={}",
                request.getCallId(),
                language,
                speaker,
                request.getText() != null
                        ? request.getText().length()
                        : 0,
                request.isFinalResponse(),
                listener != null
        );

        try {

            SarvamTtsRequest sarvamRequest =
                    SarvamTtsRequest.builder()
                            .text(
                                    request.getText()
                            )
                            .languageCode(
                                    language
                            )
                            .speaker(
                                    speaker
                            )
                            .model(
                                    resolveModel()
                            )
                            .pace(
                                    pace
                            )
                            .speechSampleRate(
                                    speechSampleRate
                            )
                            .outputAudioCodec(
                                    outputAudioCodec
                            )
                            .build();

            log.info(
                    "Sending TTS request to Sarvam. " +
                            "callId={}, provider={}, model={}, " +
                            "language={}, speaker={}, pace={}, " +
                            "sampleRate={}, codec={}, streaming={}",
                    request.getCallId(),
                    PROVIDER_CODE,
                    sarvamRequest.getModel(),
                    language,
                    speaker,
                    pace,
                    speechSampleRate,
                    outputAudioCodec,
                    listener != null
            );

            long requestStartNanos = System.nanoTime();
            AtomicLong httpResponseNanos = new AtomicLong(0L);
            AtomicLong firstAudioNanos = new AtomicLong(0L);

            AtomicLong lastAudioChunkNanos = new AtomicLong(0L);
            AtomicLong audioChunkCount = new AtomicLong(0L);
            AtomicLong streamedAudioBytes = new AtomicLong(0L);

            AtomicReference<String> providerRequestId =
                    new AtomicReference<>();

            AtomicLong maxChunkIntervalMs = new AtomicLong(0L);

            Flux<DataBuffer> audioFlux =
                    sarvamWebClient
                            .post()
                            .uri(
                                    resolveStreamPath()
                            )
                            .header(
                                    HttpHeaders.CONTENT_TYPE,
                                    MediaType.APPLICATION_JSON_VALUE
                            )
                            .header(
                                    resolveApiKeyHeader(),
                                    resolveApiKey()
                            )
                            .bodyValue(
                                    sarvamRequest
                            )
                            .exchangeToFlux(response -> {

                                String requestId =
                                        response.headers()
                                                .asHttpHeaders()
                                                .getFirst("x-request-id");

                                providerRequestId.set(requestId);

                                long responseReceivedNanos = System.nanoTime();

                                httpResponseNanos.compareAndSet(
                                        0L,
                                        responseReceivedNanos
                                );

                                log.info(
                                        "Sarvam TTS response headers received. "
                                                + "callId={}, requestId={}, status={}, "
                                                + "responseLatencyMs={}",
                                        request.getCallId(),
                                        requestId,
                                        response.statusCode(),
                                        TimeUnit.NANOSECONDS.toMillis(
                                                responseReceivedNanos - requestStartNanos
                                        )
                                );

                                log.info(
                                        "Sarvam TTS HTTP response. " +
                                                "callId={}, status={}, requestId={}",
                                        request.getCallId(),
                                        response.statusCode(),
                                        requestId
                                );

                                if (response.statusCode().isError()) {

                                    return response.createException()
                                            .flatMapMany(Flux::error);
                                }

                                return response.bodyToFlux(DataBuffer.class)
                                        .doOnNext(dataBuffer ->
                                                firstAudioNanos.compareAndSet(
                                                        0L,
                                                        System.nanoTime()
                                                )
                                        );
                            });

            /*
             * Sarvam sends audio as a stream of DataBuffer chunks.
             *
             * Each chunk is copied into a byte array and immediately
             * forwarded to the listener when streaming is enabled.
             *
             * The same chunks are also collected so that the complete
             * audio can continue through the existing storage flow.
             */
            List<byte[]> audioChunks =
                    audioFlux
                            .map(
                                    dataBuffer -> {

                                        try {

                                            byte[] bytes =
                                                    new byte[
                                                            dataBuffer
                                                                    .readableByteCount()
                                                            ];

                                            dataBuffer.read(
                                                    bytes
                                            );

                                            return bytes;

                                        } finally {

                                            DataBufferUtils.release(
                                                    dataBuffer
                                            );
                                        }
                                    }
                            )
                            .doOnNext(
                                    audioChunk -> {

                                        if (listener != null
                                                && audioChunk != null
                                                && audioChunk.length > 0) {

                                            long currentChunkNanos = System.nanoTime();

                                            long previousChunkNanos =
                                                    lastAudioChunkNanos.getAndSet(currentChunkNanos);

                                            long chunkIntervalMs =
                                                    previousChunkNanos == 0L
                                                            ? -1L
                                                            : TimeUnit.NANOSECONDS.toMillis(
                                                            currentChunkNanos - previousChunkNanos
                                                    );

                                            long chunkIndex = audioChunkCount.incrementAndGet();

                                            long totalStreamedBytes =
                                                    streamedAudioBytes.addAndGet(audioChunk.length);


                                            if (chunkIntervalMs >= 0L) {

                                                maxChunkIntervalMs.updateAndGet(
                                                        previousMaximum ->
                                                                Math.max(
                                                                        previousMaximum,
                                                                        chunkIntervalMs
                                                                )
                                                );
                                            }

                                            log.debug(
                                                    "Sarvam TTS chunk timing. " +
                                                            "callId={}, requestId={}, chunkIndex={}, " +
                                                            "chunkBytes={}, chunkIntervalMs={}, " +
                                                            "maxChunkIntervalMs={}, totalStreamedBytes={}",
                                                    request.getCallId(),
                                                    providerRequestId.get(),
                                                    chunkIndex,
                                                    audioChunk.length,
                                                    chunkIntervalMs,
                                                    maxChunkIntervalMs.get(),
                                                    totalStreamedBytes
                                            );

                                            if (chunkIndex == 1) {
                                                log.info(
                                                        "FIRST SARVAM TTS AUDIO CHUNK. "
                                                                + "callId={}, firstChunkLatencyMs={}, "
                                                                + "chunkBytes={}, contentType={}",
                                                        request.getCallId(),
                                                        TimeUnit.NANOSECONDS.toMillis(
                                                                currentChunkNanos - requestStartNanos
                                                        ),
                                                        audioChunk.length,
                                                        resolveContentType(outputAudioCodec)
                                                );
                                            }


                                            listener.onAudioChunk(
                                                    audioChunk,
                                                    resolveContentType(
                                                            outputAudioCodec
                                                    )
                                            );

                                            log.debug(
                                                    "Forwarded Sarvam TTS audio chunk. " +
                                                            "callId={}, chunkSizeBytes={}",
                                                    request.getCallId(),
                                                    audioChunk.length
                                            );
                                        }
                                    }
                            )
                            .collectList()
                            .block();


            long firstAudioLatencyMs =
                    firstAudioNanos.get() == 0L
                            ? -1L
                            : TimeUnit.NANOSECONDS.toMillis(
                            firstAudioNanos.get() - requestStartNanos
                    );

            log.info(
                    "Sarvam TTS stream summary. " +
                            "callId={}, requestId={}, chunkCount={}, " +
                            "streamedAudioBytes={}, firstAudioLatencyMs={}, " +
                            "maxChunkIntervalMs={}, elapsedMs={}",
                    request.getCallId(),
                    providerRequestId.get(),
                    audioChunkCount.get(),
                    streamedAudioBytes.get(),
                    firstAudioLatencyMs,
                    maxChunkIntervalMs.get(),
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - requestStartNanos
                    )
            );


            byte[] audioBytes =
                    combineAudioChunks(
                            audioChunks
                    );

            if (ttsProperties.isDiagnosticAudioCaptureEnabled()
                    && audioBytes != null
                    && audioBytes.length > 0) {

                try {
                    java.nio.file.Path directory =
                            java.nio.file.Paths.get(
                                    ttsProperties.getDiagnosticAudioStoragePath()
                            );

                    java.nio.file.Files.createDirectories(directory);

                    String safeCallId = request.getCallId() == null
                            ? "unknown"
                            : request.getCallId().replaceAll(
                            "[^a-zA-Z0-9_-]",
                            "_"
                    );

                    String timestamp = java.time.format.DateTimeFormatter
                            .ofPattern("yyyyMMdd_HHmmss_SSS")
                            .withZone(java.time.ZoneOffset.UTC)
                            .format(java.time.Instant.now());

                    java.nio.file.Path audioFile = directory.resolve(
                            "sarvam_" + safeCallId + "_" + timestamp + ".pcm"
                    );

                    java.nio.file.Files.write(audioFile, audioBytes);

                    log.info(
                            "Saved raw Sarvam TTS diagnostic audio. " +
                                    "callId={}, file={}, audioBytes={}",
                            request.getCallId(),
                            audioFile.toAbsolutePath(),
                            audioBytes.length
                    );

                } catch (java.io.IOException exception) {

                    log.warn(
                            "Could not save raw Sarvam TTS diagnostic audio. callId={}",
                            request.getCallId(),
                            exception
                    );
                }
            }

            long latencyMs =
                    System.currentTimeMillis()
                            - startTime;

            if (audioBytes == null
                    || audioBytes.length == 0) {

                log.error(
                        "Sarvam TTS returned empty audio. " +
                                "callId={}, latencyMs={}",
                        request.getCallId(),
                        latencyMs
                );

                throw new IllegalStateException(
                        TtsMessages
                                .SARVAM_SYNTHESIS_FAILED
                );
            }

            validateAudioSize(
                    audioBytes,
                    request.getCallId()
            );

            String audioBase64 =
                    Base64.getEncoder()
                            .encodeToString(
                                    audioBytes
                            );

            log.info(
                    "Sarvam TTS synthesis completed successfully. " +
                            "callId={}, provider={}, model={}, " +
                            "language={}, speaker={}, audioSizeBytes={}, " +
                            "latencyMs={}, streaming={}",
                    request.getCallId(),
                    PROVIDER_CODE,
                    sarvamRequest.getModel(),
                    language,
                    speaker,
                    audioBytes.length,
                    latencyMs,
                    listener != null
            );

            long completedNanos = System.nanoTime();
            long totalLatencyMs = TimeUnit.NANOSECONDS.toMillis(
                    completedNanos - requestStartNanos
            );

            voiceQualityMetricsService.recordLatency(
                    "tts",
                    PROVIDER_CODE,
                    totalLatencyMs
            );

            voiceQualityCallRecorder.recordTtsLatency(
                    request.getCallId(),
                    PROVIDER_CODE,
                    totalLatencyMs
            );

            // Reuse the firstAudioLatencyMs variable already declared earlier.
            firstAudioLatencyMs = firstAudioNanos.get() == 0L
                    ? -1L
                    : TimeUnit.NANOSECONDS.toMillis(
                    firstAudioNanos.get() - requestStartNanos
            );

            if (firstAudioLatencyMs >= 0) {

                voiceQualityMetricsService.recordFirstAudioLatency(
                        PROVIDER_CODE,
                        firstAudioLatencyMs
                );

                voiceQualityCallRecorder.recordFirstAudioLatency(
                        request.getCallId(),
                        firstAudioLatencyMs
                );
            }

            log.info(
                    "Sarvam TTS latency. callId={}, requestId={}, " +
                            "firstAudioLatencyMs={}, totalLatencyMs={}, audioBytes={}",
                    request.getCallId(),
                    providerRequestId.get(),
                    firstAudioLatencyMs,
                    totalLatencyMs,
                    audioBytes.length
            );

            return TtsSynthesisResponse.builder()
                    .callId(
                            request.getCallId()
                    )
                    .audioBase64(
                            audioBase64
                    )
                    .audioBytes(
                            audioBytes
                    )
                    .contentType(
                            resolveContentType(
                                    outputAudioCodec
                            )
                    )
                    .language(
                            language
                    )
                    .speaker(
                            speaker
                    )
                    .provider(
                            PROVIDER_CODE
                    )
                    .model(
                            sarvamRequest.getModel()
                    )
                    .finalResponse(
                            request.isFinalResponse()
                    )
                    .latencyMs(
                            latencyMs
                    )
                    .inputCharacters(
                            request.getText() != null
                                    ? request.getText().length()
                                    : 0
                    )
                    .providerRequestId(
                            providerRequestId.get()
                    )
                    .build();

        } catch (Exception exception) {

            long latencyMs =
                    System.currentTimeMillis()
                            - startTime;

            voiceQualityMetricsService.recordProviderError(
                    "tts",
                    PROVIDER_CODE
            );

            voiceQualityCallRecorder.recordError(
                    request.getCallId()
            );

            log.error(
                    "Sarvam TTS synthesis failed. " +
                            "callId={}, provider={}, language={}, " +
                            "speaker={}, latencyMs={}, streaming={}",
                    request.getCallId(),
                    PROVIDER_CODE,
                    language,
                    speaker,
                    latencyMs,
                    listener != null,
                    exception
            );

            throw new IllegalStateException(
                    TtsMessages
                            .SARVAM_SYNTHESIS_FAILED,
                    exception
            );
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isAvailable() {

        boolean available =
                isConfigured(
                        ttsProperties.getEndpoint()
                )
                        && isConfigured(
                        ttsProperties.getStreamPath()
                )
                        && isConfigured(
                        ttsProperties.getApiKey()
                )
                        && isConfigured(
                        ttsProperties.getApiKeyHeader()
                )
                        && isConfigured(
                        ttsProperties.getModel()
                )
                        && isConfigured(
                        ttsProperties.getOutputAudioCodec()
                );

        if (!available) {

            log.warn(
                    "Sarvam TTS provider is not fully configured."
            );
        }

        return available;
    }

    /**
     * Validates the incoming synthesis request.
     *
     * @param request synthesis request
     */
    private void validateRequest(
            TtsSynthesisRequest request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    TtsMessages.SYNTHESIS_REQUEST_REQUIRED
            );
        }

        if (request.getText() == null
                || request.getText().isBlank()) {

            throw new IllegalArgumentException(
                    TtsMessages.TEXT_REQUIRED
            );
        }

        if (request.getLanguage() == null
                || request.getLanguage().isBlank()) {

            throw new IllegalArgumentException(
                    TtsMessages.LANGUAGE_REQUIRED
            );
        }

        Double pace =
                request.getPace() != null
                        ? request.getPace()
                        : ttsProperties.getDefaultPace();

        Double minPace =
                ttsProperties.getMinPace();

        Double maxPace =
                ttsProperties.getMaxPace();

        if (pace != null
                && minPace != null
                && pace < minPace) {

            throw new IllegalArgumentException(
                    "TTS pace must be between "
                            + minPace
                            + " and "
                            + maxPace
            );
        }

        if (pace != null
                && maxPace != null
                && pace > maxPace) {

            throw new IllegalArgumentException(
                    "TTS pace must be between "
                            + minPace
                            + " and "
                            + maxPace
            );
        }
    }

    /**
     * Resolves the configured Sarvam stream path.
     *
     * @return provider stream path
     */
    private String resolveStreamPath() {

        String streamPath =
                ttsProperties.getStreamPath();

        if (!isConfigured(streamPath)) {

            throw new IllegalStateException(
                    "TTS streaming path is not configured."
            );
        }

        return streamPath.trim();
    }

    /**
     * Resolves the configured output audio codec.
     *
     * @return configured output audio codec
     */
    private String resolveOutputAudioCodec() {

        String outputAudioCodec =
                ttsProperties.getOutputAudioCodec();

        if (!isConfigured(outputAudioCodec)) {

            throw new IllegalStateException(
                    "TTS output audio codec is not configured."
            );
        }

        return outputAudioCodec.trim();
    }

    /**
     * Resolves the configured Sarvam model.
     *
     * @return configured model
     */
    private String resolveModel() {

        String model =
                ttsProperties.getModel();

        if (!isConfigured(model)) {

            throw new IllegalStateException(
                    TtsMessages.MODEL_NOT_CONFIGURED
            );
        }

        return model.trim();
    }

    /**
     * Resolves the configured API key.
     *
     * @return API key
     */
    private String resolveApiKey() {

        String apiKey =
                ttsProperties.getApiKey();

        if (!isConfigured(apiKey)) {

            throw new IllegalStateException(
                    TtsMessages.PROVIDER_NOT_CONFIGURED
            );
        }

        return apiKey.trim();
    }

    /**
     * Resolves the configured API key header.
     *
     * @return API key header
     */
    private String resolveApiKeyHeader() {

        String apiKeyHeader =
                ttsProperties.getApiKeyHeader();

        if (!isConfigured(apiKeyHeader)) {

            throw new IllegalStateException(
                    TtsMessages.PROVIDER_NOT_CONFIGURED
            );
        }

        return apiKeyHeader.trim();
    }

    /**
     * Resolves the configured default speaker.
     *
     * @return default speaker
     */
    private String resolveDefaultSpeaker() {

        String speaker =
                ttsProperties.getDefaultSpeaker();

        if (!isConfigured(speaker)) {

            throw new IllegalStateException(
                    "TTS default speaker is not configured."
            );
        }

        return speaker.trim();
    }

    /**
     * Checks whether a configuration value is present.
     *
     * @param value configuration value
     * @return {@code true} when configured
     */
    private boolean isConfigured(
            String value) {

        return value != null
                && !value.isBlank();
    }

    /**
     * Combines streamed audio chunks into a single byte array.
     *
     * @param chunks streamed audio chunks
     * @return combined audio
     */
    private byte[] combineAudioChunks(
            List<byte[]> chunks) {

        if (chunks == null
                || chunks.isEmpty()) {

            return new byte[0];
        }

        int totalLength = 0;

        for (byte[] chunk : chunks) {

            if (chunk != null) {

                totalLength += chunk.length;
            }
        }

        byte[] combinedAudio =
                new byte[totalLength];

        int currentPosition = 0;

        for (byte[] chunk : chunks) {

            if (chunk == null) {

                continue;
            }

            System.arraycopy(
                    chunk,
                    0,
                    combinedAudio,
                    currentPosition,
                    chunk.length
            );

            currentPosition +=
                    chunk.length;
        }

        return combinedAudio;
    }

    /**
     * Validates generated audio size.
     *
     * @param audioBytes generated audio
     * @param callId application call identifier
     */
    private void validateAudioSize(
            byte[] audioBytes,
            String callId) {

        Long maxAudioSizeBytes =
                ttsProperties.getMaxAudioSizeBytes();

        if (maxAudioSizeBytes == null) {

            return;
        }

        if (audioBytes.length
                > maxAudioSizeBytes) {

            log.error(
                    "Generated TTS audio exceeds configured limit. " +
                            "callId={}, audioSizeBytes={}, " +
                            "maxAudioSizeBytes={}",
                    callId,
                    audioBytes.length,
                    maxAudioSizeBytes
            );

            throw new IllegalStateException(
                    TtsMessages.SYNTHESIS_FAILED
            );
        }
    }

    /**
     * Resolves the response content type from the configured codec.
     *
     * @param outputAudioCodec configured output codec
     * @return audio content type
     */
    private String resolveContentType(
            String outputAudioCodec) {

        if ("mp3".equalsIgnoreCase(
                outputAudioCodec)) {

            return "audio/mpeg";
        }

        if ("wav".equalsIgnoreCase(
                outputAudioCodec)) {

            return "audio/wav";
        }

        if ("linear16".equalsIgnoreCase(
                outputAudioCodec)) {

            return "audio/l16";
        }

        return MediaType
                .APPLICATION_OCTET_STREAM_VALUE;
    }

    /**
     * Request payload sent to Sarvam.
     */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    private static class SarvamTtsRequest {

        /**
         * Text to synthesize.
         */
        private String text;

        /**
         * Target language.
         */
        @JsonProperty("language_code")
        private String languageCode;

        /**
         * Requested speaker.
         */
        private String speaker;

        /**
         * Sarvam TTS model.
         */
        private String model;

        /**
         * Speech pace.
         */
        private Double pace;

        /**
         * Speech sample rate.
         */
        @JsonProperty("speech_sample_rate")
        private Integer speechSampleRate;

        /**
         * Output audio codec.
         */
        @JsonProperty("output_audio_codec")
        private String outputAudioCodec;
    }
}