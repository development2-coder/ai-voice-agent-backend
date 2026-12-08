
package com.infinitio.aivoiceplatform.tts.provider;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisRequest;
import com.infinitio.aivoiceplatform.tts.dto.runtime.TtsSynthesisResponse;
import com.infinitio.aivoiceplatform.tts.streaming.TtsAudioStreamListener;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityMetricsService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityCallRecorder;
@Slf4j
@Component
public class ElevenLabsTtsProvider implements TtsProvider {

    private static final String PROVIDER_CODE = "ELEVENLABS";

    private final WebClient webClient;

    private final AiProviderProperties properties;

    private final VoiceQualityMetricsService
            voiceQualityMetricsService;

    private final VoiceQualityCallRecorder voiceQualityCallRecorder;

    public ElevenLabsTtsProvider(
            AiProviderProperties properties,
            VoiceQualityMetricsService voiceQualityMetricsService,
            VoiceQualityCallRecorder voiceQualityCallRecorder) {

        this.properties = properties;

        this.voiceQualityMetricsService =
                voiceQualityMetricsService;

        this.voiceQualityCallRecorder =
                voiceQualityCallRecorder;

        String baseUrl = properties.getElevenlabs().getBaseUrl();

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException(
                    "ELEVENLABS_BASE_URL is not configured."
            );
        }

        this.webClient = WebClient.builder()
                .baseUrl(baseUrl.replaceAll("/+$", ""))
                .build();
    }

    @Override
    public String getProviderCode() {
        return PROVIDER_CODE;
    }

    @Override
    public boolean isAvailable() {

        var config = properties.getElevenlabs();

        return config.getApiKey() != null
                && !config.getApiKey().isBlank()
                && config.getBaseUrl() != null
                && !config.getBaseUrl().isBlank()
                && config.getOutputFormat() != null
                && !config.getOutputFormat().isBlank();
    }

    @Override
    public TtsSynthesisResponse synthesize(
            TtsSynthesisRequest request) {
        return synthesizeInternal(request, null);
    }

    @Override
    public TtsSynthesisResponse synthesizeStreaming(
            TtsSynthesisRequest request,
            TtsAudioStreamListener listener) {
        return synthesizeInternal(request, listener);
    }

    private TtsSynthesisResponse synthesizeInternal(
            TtsSynthesisRequest request,
            TtsAudioStreamListener listener) {

        validateRequest(request);

        String apiKey = properties.getElevenlabs().getApiKey();
        String voiceId = resolveVoiceId(request);
        String model = request.getModel();

        if (model == null || model.isBlank()) {
            model = properties.getElevenlabs().getTtsModel();
        }

        if (model == null || model.isBlank()) {
            throw new IllegalStateException(
                    "ElevenLabs TTS model is not configured. "
                            + "Configure ELEVENLABS_TTS_MODEL or select a model in agent configuration."
            );
        }

        String outputFormat =
                properties.getElevenlabs().getOutputFormat();

        if (outputFormat == null || outputFormat.isBlank()) {
            throw new IllegalStateException(
                    "ELEVENLABS_OUTPUT_FORMAT is not configured."
            );
        }

        Map<String, Object> payload = new LinkedHashMap<>();

        payload.put("text", request.getText());
        payload.put("model_id", model);

        Map<String, Object> voiceSettings = new LinkedHashMap<>();

        voiceSettings.put(
                "stability",
                request.getStability() != null
                        ? request.getStability()
                        : 0.50
        );

        voiceSettings.put(
                "similarity_boost",
                request.getSimilarityBoost() != null
                        ? request.getSimilarityBoost()
                        : 0.75
        );

        voiceSettings.put(
                "style",
                request.getStyle() != null
                        ? request.getStyle()
                        : 0.0
        );

        voiceSettings.put(
                "speed",
                request.getSpeed() != null
                        ? request.getSpeed()
                        : 0.95
        );

        voiceSettings.put(
                "use_speaker_boost",
                request.getSpeakerBoost() != null
                        ? request.getSpeakerBoost()
                        : true
        );

        payload.put("voice_settings", voiceSettings);

        long startTime = System.currentTimeMillis();

        long requestStartNanos = System.nanoTime();

        AtomicLong firstAudioNanos = new AtomicLong(0L);

        ByteArrayOutputStream completeAudio =
                new ByteArrayOutputStream();

        final String selectedOutputFormat = outputFormat;

        log.info(
                "Starting ElevenLabs TTS. callId={}, model={}, voiceId={}, outputFormat={}, streaming={}",
                request.getCallId(),
                model,
                voiceId,
                outputFormat,
                listener != null
        );

        try {
            webClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1/text-to-speech/{voiceId}/stream")
                            .queryParam("output_format", selectedOutputFormat)
                            .build(voiceId))
                    .header("xi-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_OCTET_STREAM)
                    .bodyValue(payload)
                    .retrieve()
                    .bodyToFlux(DataBuffer.class)
                    .toStream()
                    .forEach(buffer -> {
                        try {
                            byte[] chunk = new byte[buffer.readableByteCount()];
                            buffer.read(chunk);

                            if (chunk.length > 0) {

                                firstAudioNanos.compareAndSet(
                                        0L,
                                        System.nanoTime()
                                );
                            }

                            completeAudio.write(chunk, 0, chunk.length);

                            if (listener != null && chunk.length > 0) {
                                listener.onAudioChunk(
                                        chunk,
                                        resolveContentType(selectedOutputFormat)
                                );
                            }
                        } finally {
                            DataBufferUtils.release(buffer);
                        }
                    });

            byte[] audioBytes = completeAudio.toByteArray();

            if (audioBytes.length == 0) {
                throw new IllegalStateException(
                        "ElevenLabs returned empty audio."
                );
            }

            long latencyMs = System.currentTimeMillis() - startTime;

            voiceQualityMetricsService.recordLatency(
                    "tts",
                    PROVIDER_CODE,
                    latencyMs
            );

            voiceQualityCallRecorder.recordTtsLatency(
                    request.getCallId(),
                    PROVIDER_CODE,
                    latencyMs
            );

            long firstAudioLatencyMs =
                    firstAudioNanos.get() == 0L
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

            return TtsSynthesisResponse.builder()
                    .callId(request.getCallId())
                    .audioBytes(audioBytes)
                    .audioBase64(
                            Base64.getEncoder().encodeToString(audioBytes)
                    )
                    .contentType(resolveContentType(outputFormat))
                    .language(request.getLanguage())
                    .speaker(voiceId)
                    .provider(PROVIDER_CODE)
                    .model(model)
                    .finalResponse(request.isFinalResponse())
                    .latencyMs(latencyMs)
                    .inputCharacters(request.getText().length())
                    .build();

        } catch (Exception exception) {
            voiceQualityMetricsService.recordProviderError(
                    "tts",
                    PROVIDER_CODE
            );
            voiceQualityCallRecorder.recordError(
                    request.getCallId()
            );
            log.error(
                    "ElevenLabs TTS failed. callId={}, model={}, voiceId={}, errorType={}",
                    request.getCallId(),
                    model,
                    voiceId,
                    exception.getClass().getSimpleName(),
                    exception
            );

            throw new IllegalStateException(
                    "ElevenLabs TTS synthesis failed.",
                    exception
            );
        }
    }

    private String resolveVoiceId(TtsSynthesisRequest request) {
        if (request.getVoiceId() != null
                && !request.getVoiceId().isBlank()) {
            return request.getVoiceId().trim();
        }

        String configuredVoice =
                properties.getElevenlabs().getDefaultVoiceId();

        if (configuredVoice == null || configuredVoice.isBlank()) {
            throw new IllegalStateException(
                    "ElevenLabs voice ID is not configured."
            );
        }

        return configuredVoice.trim();
    }

    private String resolveContentType(String outputFormat) {

        if (outputFormat == null || outputFormat.isBlank()) {
            throw new IllegalArgumentException(
                    "ElevenLabs output format is required."
            );
        }

        String format = outputFormat.toLowerCase(Locale.ROOT);

        return switch (format) {

            case "ulaw_8000" ->
                    "audio/basic";

            case "alaw_8000" ->
                    "audio/pcma";

            case "pcm_8000" ->
                    "audio/pcm";

            default -> {

                if (format.startsWith("mp3_")) {
                    yield "audio/mpeg";
                }

                if (format.startsWith("wav_")) {
                    yield "audio/wav";
                }

                if (format.startsWith("opus_")) {
                    yield "audio/ogg";
                }

                throw new IllegalArgumentException(
                        "Unsupported ElevenLabs output format: "
                                + outputFormat
                );
            }
        };
    }

    private void validateRequest(TtsSynthesisRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "TTS request is required."
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {
            throw new IllegalArgumentException(
                    "Call ID is required."
            );
        }

        if (request.getText() == null
                || request.getText().isBlank()) {
            throw new IllegalArgumentException(
                    "TTS text is required."
            );
        }
    }

}
