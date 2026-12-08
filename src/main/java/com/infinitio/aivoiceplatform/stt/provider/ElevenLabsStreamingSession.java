
package com.infinitio.aivoiceplatform.stt.provider;

import java.net.http.WebSocket;
import java.util.Base64;
import java.util.Objects;
import java.util.concurrent.CompletionStage;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * Manages one ElevenLabs realtime STT WebSocket session per call.
 */
@Slf4j
public class ElevenLabsStreamingSession
        implements SttStreamingSession, WebSocket.Listener {

    private final String callId;
    private final String language;
    private final SttStreamingListener listener;
    private final ObjectMapper objectMapper;

    private final StringBuilder messageBuffer = new StringBuilder();

    private volatile WebSocket webSocket;
    private volatile boolean connected;
    private volatile boolean sessionReady;
    private volatile boolean closing;
    private volatile boolean failureNotified;
    private volatile Runnable readyListener;

    private java.util.concurrent.CompletableFuture<WebSocket> sendChain =
            java.util.concurrent.CompletableFuture.completedFuture(null);

    public ElevenLabsStreamingSession(
            String callId,
            String language,
            SttStreamingListener listener,
            ObjectMapper objectMapper) {

        this.callId = Objects.requireNonNull(callId);
        this.language = language;
        this.listener = Objects.requireNonNull(listener);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public String getCallId() {
        return callId;
    }

    @Override
    public void onOpen(WebSocket webSocket) {

        this.webSocket = webSocket;
        this.connected = true;

        log.info(
                "ElevenLabs STT WebSocket connected. callId={}",
                callId
        );

        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(
            WebSocket webSocket,
            CharSequence data,
            boolean last) {

        synchronized (messageBuffer) {

            messageBuffer.append(data);

            if (last) {
                String message = messageBuffer.toString();
                messageBuffer.setLength(0);

                handleProviderMessage(message);
            }
        }

        webSocket.request(1);
        return null;
    }

    private void handleProviderMessage(String message) {

        try {

            JsonNode root = objectMapper.readTree(message);
            String messageType = root.path("message_type").asText("");

            log.info(
                    "ElevenLabs STT event received. callId={}, eventType={}",
                    callId,
                    messageType
            );

            switch (messageType) {

                case "session_started" -> {
                    sessionReady = true;

                    log.info(
                            "ElevenLabs STT session ready. callId={}, sessionId={}",
                            callId,
                            root.path("session_id").asText()
                    );

                    Runnable callback = readyListener;

                    if (callback != null) {
                        callback.run();
                    }
                }

                case "partial_transcript" -> {
                    String text = root.path("text").asText("");

                    if (!text.isBlank()) {
                        listener.onPartialTranscript(callId, text);
                    }

                    log.info(
                            "ElevenLabs partial transcript received. "
                                    + "callId={}, transcriptLength={}",
                            callId,
                            text.length()
                    );
                }

                case "committed_transcript" -> {
                    String text = root.path("text").asText("");

                    if (!text.isBlank()) {
                        String detectedLanguage =
                                root.path("language_code").asText(language);

                        log.info(
                                "ElevenLabs committed transcript received. "
                                        + "callId={}, language={}, transcriptLength={}",
                                callId,
                                root.path("language_code").asText(language),
                                text.length()
                        );

                        listener.onFinalTranscript(
                                SttTranscriptionResponse.builder()
                                        .callId(callId)
                                        .transcript(text)
                                        .language(detectedLanguage)
                                        .finalTranscript(true)
                                        .provider("ELEVENLABS")
                                        .build()
                        );
                    }
                }

                case "error", "scribe_error", "rate_limited" -> {
                    String error = root.path("error").asText(message);

                    notifyError(
                            new IllegalStateException(
                                    "ElevenLabs STT error: " + error
                            )
                    );
                }

                case "warning" -> log.warn(
                        "ElevenLabs STT warning. callId={}, message={}",
                        callId,
                        root.path("warning").asText()
                );

                default -> log.debug(
                        "ElevenLabs STT event received. callId={}, type={}",
                        callId,
                        messageType
                );
            }

        } catch (Exception exception) {

            log.error(
                    "Unable to process ElevenLabs STT event. callId={}",
                    callId,
                    exception
            );

            notifyError(exception);
        }
    }

    @Override
    public synchronized void sendAudio(byte[] audio) {

        if (audio == null || audio.length == 0) {
            return;
        }

        if (!isOpen() || webSocket == null) {
            throw new IllegalStateException(
                    "ElevenLabs STT session is not ready."
            );
        }

        try {

            ObjectNode payload = objectMapper.createObjectNode();

            payload.put("message_type", "input_audio_chunk");
            payload.put(
                    "audio_base_64",
                    Base64.getEncoder().encodeToString(audio)
            );

            String message = objectMapper.writeValueAsString(payload);

            sendChain = sendChain
                    .thenCompose(currentSocket -> {
                        WebSocket socket = currentSocket != null
                                ? currentSocket
                                : webSocket;

                        if (socket == null) {
                            return java.util.concurrent.CompletableFuture
                                    .failedFuture(
                                            new IllegalStateException(
                                                    "ElevenLabs WebSocket is unavailable."
                                            )
                                    );
                        }

                        return socket.sendText(message, true)
                                .thenApply(ignored -> socket);
                    })
                    .whenComplete((socket, error) -> {
                        if (error != null) {
                            notifyError(error);
                        }
                    });

        } catch (Exception exception) {

            notifyError(exception);

            throw new IllegalStateException(
                    "Unable to queue audio for ElevenLabs STT.",
                    exception
            );
        }
    }

    @Override
    public synchronized void finishTurn() {

        if (!isOpen()) {
            return;
        }

        try {

            ObjectNode payload = objectMapper.createObjectNode();

            payload.put("message_type", "input_audio_chunk");
            payload.put("audio_base_64", "");
            payload.put("commit", true);

            webSocket.sendText(
                    objectMapper.writeValueAsString(payload),
                    true
            ).join();

        } catch (Exception exception) {

            notifyError(exception);

            throw new IllegalStateException(
                    "Unable to commit ElevenLabs STT turn.",
                    exception
            );
        }
    }

    @Override
    public boolean isOpen() {
        return connected && sessionReady && !closing;
    }

    @Override
    public void onReady() {
        // Readiness is triggered by ElevenLabs session_started.
    }

    @Override
    public void setReadyListener(Runnable readyListener) {

        this.readyListener = readyListener;

        if (sessionReady && readyListener != null) {
            readyListener.run();
        }
    }

    @Override
    public CompletionStage<?> onClose(
            WebSocket webSocket,
            int statusCode,
            String reason) {

        connected = false;
        sessionReady = false;

        if (!closing) {
            notifyError(
                    new IllegalStateException(
                            "ElevenLabs STT WebSocket closed. status="
                                    + statusCode + ", reason=" + reason
                    )
            );
        }

        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {

        connected = false;
        sessionReady = false;

        notifyError(error);
    }

    private void notifyError(Throwable error) {

        if (failureNotified || closing) {
            return;
        }

        failureNotified = true;
        connected = false;
        sessionReady = false;

        log.error(
                "ElevenLabs STT streaming failure. callId={}",
                callId,
                error
        );

        listener.onError(callId, error);
    }

    @Override
    public synchronized void close() {

        closing = true;
        connected = false;
        sessionReady = false;

        if (webSocket != null) {
            try {
                webSocket.sendClose(
                        WebSocket.NORMAL_CLOSURE,
                        "Call ended"
                );
            } catch (Exception exception) {
                log.warn(
                        "Unable to close ElevenLabs STT session. callId={}",
                        callId,
                        exception
                );
            }
        }
    }

    public void markConnectionFailure(Throwable error) {
        connected = false;
        sessionReady = false;
        notifyError(error);
    }
}
