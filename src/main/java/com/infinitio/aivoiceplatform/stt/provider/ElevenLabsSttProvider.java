
package com.infinitio.aivoiceplatform.stt.provider;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.aiprovider.config.AiProviderProperties;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionRequest;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionResponse;

import lombok.extern.slf4j.Slf4j;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * ElevenLabs Speech-to-Text provider.
 *
 * Supports batch transcription and realtime WebSocket transcription.
 */
@Slf4j
@Component
public class ElevenLabsSttProvider implements SttProvider {

    private static final String PROVIDER_CODE = "ELEVENLABS";
//    private static final String DEFAULT_BASE_URL =
//            "https://api.elevenlabs.io";

    private final AiProviderProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final HttpClient httpClient;

    public ElevenLabsSttProvider(
            AiProviderProperties properties,
            ObjectMapper objectMapper,
            RestClient.Builder restClientBuilder) {

        this.properties = Objects.requireNonNull(properties);
        this.objectMapper = Objects.requireNonNull(objectMapper);

        String baseUrl = properties.getElevenlabs().getBaseUrl();

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException(
                    "ELEVENLABS_BASE_URL is not configured."
            );
        }

        this.restClient = restClientBuilder
                .baseUrl(baseUrl.replaceAll("/+$", ""))
                .build();

        Integer connectionTimeout =
                properties.getElevenlabs().getConnectionTimeout();

        if (connectionTimeout == null || connectionTimeout <= 0) {
            throw new IllegalStateException(
                    "ELEVENLABS_CONNECTION_TIMEOUT is not configured."
            );
        }

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(connectionTimeout))
                .build();
    }

    @Override
    public String getProviderCode() {
        return PROVIDER_CODE;
    }

    @Override
    public boolean isAvailable() {

        String apiKey = properties.getElevenlabs().getApiKey();

        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * Batch transcription using ElevenLabs Scribe.
     */
    @Override
    public SttTranscriptionResponse transcribe(
            SttTranscriptionRequest request) {

        validateRequest(request);

        String apiKey = properties.getElevenlabs().getApiKey();

        String model = resolveBatchModel(request.getModel());

        long startTime = System.currentTimeMillis();

        ByteArrayResource audioResource = new ByteArrayResource(
                request.getAudio()) {

            @Override
            public String getFilename() {
                return request.getFileName() != null
                        ? request.getFileName()
                        : "audio.wav";
            }
        };

        MultiValueMap<String, Object> body =
                new LinkedMultiValueMap<>();

        body.add("file", audioResource);
        body.add("model_id", model);

        if (request.getLanguage() != null
                && !request.getLanguage().isBlank()
                && !"auto".equalsIgnoreCase(request.getLanguage())) {

            body.add("language_code", request.getLanguage());
        }

        try {

            JsonNode response = restClient.post()
                    .uri("/v1/speech-to-text")
                    .header("xi-api-key", apiKey)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null
                    || response.path("text").asText().isBlank()) {
                throw new IllegalStateException(
                        "ElevenLabs returned an empty transcript."
                );
            }

            long latency = System.currentTimeMillis() - startTime;

            String detectedLanguage =
                    response.path("language_code").asText(
                            request.getLanguage()
                    );

            return SttTranscriptionResponse.builder()
                    .callId(request.getCallId())
                    .transcript(response.path("text").asText())
                    .language(detectedLanguage)
                    .finalTranscript(true)
                    .languageProbability(
                            response.path("language_probability")
                                    .isNumber()
                                    ? response.path("language_probability")
                                    .asDouble()
                                    : null
                    )
                    .provider(PROVIDER_CODE)
                    .latencyMs(latency)
                    .build();

        } catch (RestClientResponseException exception) {

            log.error(
                    "ElevenLabs batch STT HTTP error. callId={}, status={}",
                    request.getCallId(),
                    exception.getStatusCode(),
                    exception
            );

            throw new IllegalStateException(
                    "ElevenLabs batch transcription failed.",
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "ElevenLabs batch STT failed. callId={}",
                    request.getCallId(),
                    exception
            );

            throw new IllegalStateException(
                    "ElevenLabs transcription failed.",
                    exception
            );
        }
    }

    /**
     * Opens one realtime WebSocket session for the active call.
     */
    @Override
    public SttStreamingSession openStreamingSession(
            String callId,
            String language,
            Integer sampleRate,
            String audioEncoding,
            SttStreamingListener listener) {

        return openStreamingSession(
                callId,
                null,
                language,
                sampleRate,
                audioEncoding,
                listener
        );
    }

    @Override
    public SttStreamingSession openStreamingSession(
            String callId,
            String selectedModel,
            String language,
            Integer sampleRate,
            String audioEncoding,
            SttStreamingListener listener) {

        if (!isAvailable()) {
            throw new IllegalStateException(
                    "ElevenLabs API key is not configured."
            );
        }

        String model = resolveRealtimeModel(selectedModel);

        String audioFormat = resolveAudioFormat(audioEncoding, sampleRate);

        String commitStrategy =
                properties.getElevenlabs().getSttCommitStrategy();

        if (commitStrategy == null || commitStrategy.isBlank()) {
            commitStrategy = "vad";
        }

        String configuredWebSocketUrl =
                properties.getElevenlabs().getWebsocketUrl();

        if (configuredWebSocketUrl == null
                || configuredWebSocketUrl.isBlank()) {
            throw new IllegalStateException(
                    "ELEVENLABS_WEBSOCKET_URL is not configured."
            );
        }

        StringBuilder url = new StringBuilder(configuredWebSocketUrl);

        url.append("?model_id=").append(encode(model));
        url.append("&audio_format=").append(encode(audioFormat));
        url.append("&commit_strategy=").append(encode(commitStrategy));

        if (language != null && !language.isBlank()
                && !"auto".equalsIgnoreCase(language)) {
            url.append("&language_code=").append(encode(language));
        } else {
            String configuredLanguage =
                    properties.getElevenlabs().getSttLanguageCode();

            if (configuredLanguage != null
                    && !configuredLanguage.isBlank()) {
                url.append("&language_code=")
                        .append(encode(configuredLanguage));
            }
        }

        Boolean multilang =
                properties.getElevenlabs().getSttMultilangMode();

        if (Boolean.TRUE.equals(multilang)) {
            if (!"scribe_v3_live".equals(model)) {
                throw new IllegalArgumentException(
                        "ElevenLabs multilingual mode requires scribe_v3_live."
                );
            }

            url.append("&multilang_mode=true");
        }

        ElevenLabsStreamingSession session =
                new ElevenLabsStreamingSession(
                        callId,
                        language,
                        listener,
                        objectMapper
                );

        log.info(
                "Opening ElevenLabs realtime STT. callId={}, model={}, audioFormat={}, commitStrategy={}, languageConfigured={}",
                callId,
                model,
                audioFormat,
                commitStrategy,
                language != null && !language.isBlank()
        );

        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .header(
                        "xi-api-key",
                        properties.getElevenlabs().getApiKey()
                )
                .buildAsync(
                        URI.create(url.toString()),
                        session
                )
                .whenComplete((webSocket, error) -> {

                    if (error != null) {
                        session.markConnectionFailure(error);
                    }
                });

        return session;
    }

    private String resolveBatchModel(String selectedModel) {

        String model = selectedModel;

        if (model == null || model.isBlank()) {
            model = properties.getElevenlabs().getSttModel();
        }

        if (model == null || model.isBlank()) {
            throw new IllegalStateException(
                    "ElevenLabs batch STT model is not configured."
            );
        }

        model = model.trim();

        // Realtime and batch APIs use different model IDs.
        if ("scribe_v3_live".equalsIgnoreCase(model)) {
            return "scribe_v3";
        }

        return model;
    }

    private String resolveRealtimeModel(String selectedModel) {

        if (selectedModel != null && !selectedModel.isBlank()) {
            return selectedModel.trim();
        }

        String model =
                properties.getElevenlabs().getSttRealtimeModel();

        if (model == null || model.isBlank()) {
            throw new IllegalStateException(
                    "ELEVENLABS_STT_REALTIME_MODEL is not configured."
            );
        }

        return model.trim();
    }


    private String resolveAudioFormat(
            String encoding,
            Integer sampleRate) {

        if (encoding == null || encoding.isBlank()) {
            throw new IllegalArgumentException(
                    "Exotel audio encoding is missing. "
                            + "Cannot determine ElevenLabs STT audio format."
            );
        }

        String normalized = encoding
                .trim()
                .toLowerCase(Locale.ROOT)
                .replace("-", "")
                .replace("_", "")
                .replace("/", "");

        int rate = sampleRate != null ? sampleRate : 8000;

        // G.711 mu-law
        if (normalized.contains("mulaw")
                || normalized.contains("ulaw")) {

            if (rate != 8000) {
                throw new IllegalArgumentException(
                        "Unsupported mu-law sample rate: " + rate
                );
            }

            return "ulaw_8000";
        }

        // Signed linear PCM (Exotel slin)
        if (normalized.equals("slin")
                || normalized.equals("slin8")
                || normalized.equals("linear16")
                || normalized.equals("pcm")
                || normalized.contains("pcm")) {

            if (rate != 8000 && rate != 16000) {
                throw new IllegalArgumentException(
                        "Unsupported PCM sample rate: " + rate
                );
            }

            return "pcm_" + rate;
        }

        throw new IllegalArgumentException(
                "Unsupported Exotel audio encoding: " + encoding
                        + ". Configure an explicit audio conversion "
                        + "before sending audio to ElevenLabs."
        );
    }


    private String encode(String value) {
        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }

    private void validateRequest(SttTranscriptionRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "STT request is required."
            );
        }

        if (request.getAudio() == null
                || request.getAudio().length == 0) {
            throw new IllegalArgumentException(
                    "Audio data is required."
            );
        }

        if (request.getCallId() == null
                || request.getCallId().isBlank()) {
            throw new IllegalArgumentException(
                    "Call ID is required."
            );
        }
    }
}
