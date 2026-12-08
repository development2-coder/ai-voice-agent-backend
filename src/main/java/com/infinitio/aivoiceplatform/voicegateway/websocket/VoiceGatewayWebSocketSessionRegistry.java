package com.infinitio.aivoiceplatform.voicegateway.websocket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.annotation.PreDestroy;

import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.telephony.constants.ExotelWebSocketConstants;
import com.infinitio.aivoiceplatform.voicegateway.dto.response.VoiceGatewayResponseDto;
import com.infinitio.aivoiceplatform.voicegateway.mapper.VoiceGatewayResponseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * Maintains active Voice Gateway WebSocket sessions.
 *
 * <p>
 * Streaming STT results are delivered asynchronously. This registry
 * allows the runtime to send conversational responses and streaming
 * TTS audio back through the correct provider WebSocket session.
 * </p>
 *
 * <p>
 * The registry is intentionally in-memory and does not use Redis.
 * </p>
 *
 * <p>
 * The registry is transport-neutral. Provider-specific message
 * formatting is delegated to {@link VoiceGatewayResponseMapper}.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VoiceGatewayWebSocketSessionRegistry {

    private final ObjectMapper objectMapper;

    private final VoiceGatewayResponseMapper responseMapper;

    private final Map<String, WebSocketSession>
            sessions =
            new ConcurrentHashMap<>();

    private final Map<String, ByteArrayOutputStream>
            outboundAudioBuffers =
            new ConcurrentHashMap<>();

    /**
     * Tracks whether outbound audio has passed the startup buffer
     * for each active call.
     */
    private final Map<String, AtomicBoolean>
            outboundAudioPlaybackStarted =
            new ConcurrentHashMap<>();

    private final Map<String, String>
            streamIds =
            new ConcurrentHashMap<>();

    /**
     * Exotel receives live audio in real-time.
     *
     * <p>
     * For 8 kHz, 16-bit, mono Linear16 audio:
     *
     * <ul>
     *     <li>8000 samples/sec</li>
     *     <li>2 bytes/sample</li>
     *     <li>16000 bytes/sec</li>
     *     <li>3200 bytes = 200 ms audio</li>
     * </ul>
     *
     * Therefore each 3200-byte packet should be sent approximately
     * every 200 ms instead of sending the complete TTS response
     * as quickly as possible.
     */
    //private static final long OUTBOUND_AUDIO_PACKET_DELAY_MS = 200L;

    /**
     * Registers a WebSocket session for a call.
     *
     * @param callId application call identifier
     * @param session WebSocket session
     */
    public void register(
            String callId,
            WebSocketSession session) {

        if (callId == null
                || callId.isBlank()
                || session == null) {

            log.warn(
                    "Ignoring invalid Voice Gateway session registration. " +
                            "callId={}, sessionPresent={}",
                    callId,
                    session != null
            );

            return;
        }

        WebSocketSession decoratedSession =
                new ConcurrentWebSocketSessionDecorator(
                        session,
                        15000,
                        4 * 1024 * 1024
                );

        sessions.put(
                callId,
                decoratedSession
        );

        log.debug(
                "Voice Gateway session registered. " +
                        "callId={}, sessionId={}",
                callId,
                session.getId()
        );
    }

    /**
     * Removes the WebSocket session associated with a call.
     *
     * @param callId application call identifier
     */
    public void remove(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        AtomicLong generation =
                audioGeneration.get(
                        callId
                );

        if (generation != null) {

            generation.incrementAndGet();
        }

        nextAudioSendNanos.remove(
                callId
        );

        audioGeneration.remove(
                callId
        );

        streamIds.remove(
                callId
        );

        outboundAudioPlaybackStarted.remove(callId);

        ByteArrayOutputStream buffer =
                outboundAudioBuffers.remove(
                        callId
                );

        if (buffer != null) {

            synchronized (buffer) {

                buffer.reset();
            }
        }

        WebSocketSession session =
                sessions.remove(
                        callId
                );

        if (session != null) {

            log.debug(
                    "Voice Gateway session removed. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId()
            );
        }

        ScheduledExecutorService audioScheduler =
                outboundAudioSchedulers.remove(callId);

        if (audioScheduler != null) {
            audioScheduler.shutdownNow();
        }
    }

    /**
     * Sends a provider-neutral Voice Gateway response through
     * the WebSocket associated with a call.
     *
     * @param callId application call identifier
     * @param response gateway response
     */
    public void send(
            String callId,
            VoiceGatewayResponseDto response) {

        if (response == null) {

            log.debug(
                    "Ignoring null Voice Gateway response. callId={}",
                    callId
            );

            return;
        }

        WebSocketSession session =
                getOpenSession(
                        callId
                );

        if (session == null) {

            return;
        }

        try {

            String payload =
                    responseMapper.toProviderMessage(
                            response
                    );

            if (payload == null
                    || payload.isBlank()) {

                log.debug(
                        "Voice Gateway response mapper returned empty payload. " +
                                "callId={}, sessionId={}",
                        callId,
                        session.getId()
                );

                return;
            }

            sendText(
                    session,
                    payload
            );

            log.debug(
                    "Asynchronous Voice Gateway response sent. " +
                            "callId={}, sessionId={}, action={}",
                    callId,
                    session.getId(),
                    response.getAction()
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to send asynchronous Voice Gateway response. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId(),
                    exception
            );
        }
    }

    /**
     * Sends a streaming TTS audio chunk through the active
     * provider WebSocket session.
     *
     * <p>
     * Sarvam may provide audio chunks whose size does not match
     * the packet size required by Exotel. Therefore audio is first
     * accumulated in a per-call buffer and only complete Exotel
     * compatible packets are transmitted.
     *
     * <p>
     * Outbound packets are deliberately paced so that the server
     * does not write audio to the Exotel WebSocket faster than
     * the live call can consume it. This prevents blocking
     * WebSocket writes and Exotel write timeouts.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @param audioBytes audio chunk
     * @param contentType audio content type
     */
    public void sendAudio(
            String callId,
            String streamId,
            byte[] audioBytes,
            String contentType) {

        if (callId == null
                || callId.isBlank()
                || streamId == null
                || streamId.isBlank()
                || audioBytes == null
                || audioBytes.length == 0) {

            return;
        }

        WebSocketSession session = getOpenSession(callId);

        if (session == null) {
            log.error(
                    "Cannot send TTS audio: no open Exotel WebSocket session. "
                            + "callId={}, streamId={}, audioBytes={}",
                    callId,
                    streamId,
                    audioBytes.length
            );
            return;
        }

        log.info(
                "TTS_OUTBOUND_CHUNK: callId={}, streamId={}, bytes={}, contentType={}",
                callId,
                streamId,
                audioBytes.length,
                contentType
        );

        try {

            ByteArrayOutputStream buffer =
                    outboundAudioBuffers.computeIfAbsent(
                            callId,
                            key -> new ByteArrayOutputStream()
                    );

            byte[][] chunks;

            synchronized (buffer) {

                buffer.write(
                        audioBytes
                );


                int chunkSize =
                        ExotelWebSocketConstants
                                .OUTBOUND_AUDIO_CHUNK_SIZE_BYTES;

                byte[] allAudio =
                        buffer.toByteArray();

                /*
                 * Wait for two complete packets before starting playback.
                 *
                 * For Linear16 mono PCM at 8 kHz:
                 * 3200 bytes = 200 ms
                 * 6400 bytes = 400 ms
                 *
                 * Once playback starts, subsequent complete packets are
                 * scheduled immediately according to the existing packet pacing.
                 */
                int startupBufferBytes = chunkSize * 2;

                AtomicBoolean playbackStarted =
                        outboundAudioPlaybackStarted.computeIfAbsent(
                                callId,
                                key -> new AtomicBoolean(false)
                        );

                if (!playbackStarted.get()
                        && allAudio.length < startupBufferBytes) {

                    log.debug(
                            "Waiting for outbound TTS startup buffer. " +
                                    "callId={}, bufferedBytes={}, requiredBytes={}",
                            callId,
                            allAudio.length,
                            startupBufferBytes
                    );

                    return;
                }

                if (!playbackStarted.get()) {

                    playbackStarted.set(true);

                    log.debug(
                            "Outbound TTS startup buffer ready. " +
                                    "callId={}, bufferedBytes={}, startupBufferBytes={}",
                            callId,
                            allAudio.length,
                            startupBufferBytes
                    );
                }

                int sendableBytes =
                        (allAudio.length / chunkSize)
                                * chunkSize;

                if (sendableBytes <= 0) {
                    return;
                }


                int chunkCount =
                        sendableBytes / chunkSize;

                chunks =
                        new byte[chunkCount][];

                for (int index = 0;
                     index < chunkCount;
                     index++) {

                    chunks[index] =
                            java.util.Arrays.copyOfRange(
                                    allAudio,
                                    index * chunkSize,
                                    (index + 1) * chunkSize
                            );
                }

                buffer.reset();

                if (sendableBytes < allAudio.length) {

                    buffer.write(
                            allAudio,
                            sendableBytes,
                            allAudio.length - sendableBytes
                    );
                }
            }

            for (byte[] chunk : chunks) {

                scheduleAudioChunk(
                        callId,
                        streamId,
                        chunk,
                        contentType
                );
            }

        } catch (Exception exception) {

            log.error(
                    "Unable to queue streaming TTS audio. " +
                            "callId={}, streamId={}, audioBytes={}",
                    callId,
                    streamId,
                    audioBytes.length,
                    exception
            );
        }
    }

    /**
     * Schedules the playback-completion callback after all currently
     * queued outbound audio packets.
     *
     * @param callId application call identifier
     * @param callback playback completion callback
     */
    private void schedulePlaybackCompletion(
            String callId,
            Runnable callback) {

        if (callId == null
                || callId.isBlank()
                || callback == null) {

            return;
        }

        AtomicLong generation =
                audioGeneration.computeIfAbsent(
                        callId,
                        key -> new AtomicLong(0L)
                );

        long currentGeneration =
                generation.get();

        AtomicLong nextSend =
                nextAudioSendNanos.computeIfAbsent(
                        callId,
                        key -> new AtomicLong(
                                System.nanoTime()
                        )
                );

        long now =
                System.nanoTime();

        long scheduledCompletion =
                nextSend.get();

        long delayNanos =
                Math.max(
                        0L,
                        scheduledCompletion - now
                );

        /*
         * Give the final packet a small safety interval before
         * marking playback as completed.
         */
        delayNanos +=
                TimeUnit.MILLISECONDS.toNanos(
                        OUTBOUND_AUDIO_PACKET_DELAY_MS
                );

        schedulerFor(callId).schedule(
                () -> {

                    /*
                     * clearAudio() increments the generation.
                     *
                     * Therefore an old playback callback must not
                     * stop a newer TTS playback session.
                     */
                    if (generation.get()
                            != currentGeneration) {

                        log.debug(
                                "Ignoring obsolete TTS playback completion. " +
                                        "callId={}",
                                callId
                        );

                        return;
                    }

                    /*
                     * More audio may have been queued after this completion callback
                     * was scheduled. Recalculate the completion time in that case.
                     */
                    if (nextSend.get() != scheduledCompletion) {

                        schedulePlaybackCompletion(
                                callId,
                                callback
                        );

                        return;
                    }

                    try {

                        callback.run();

                    } catch (Exception exception) {

                        log.error(
                                "TTS playback completion callback failed. " +
                                        "callId={}",
                                callId,
                                exception
                        );
                    }

                },
                delayNanos,
                TimeUnit.NANOSECONDS
        );
    }

    private void scheduleAudioChunk(
            String callId,
            String streamId,
            byte[] audioChunk,
            String contentType) {

        AtomicLong nextSend =
                nextAudioSendNanos.computeIfAbsent(
                        callId,
                        key -> new AtomicLong(
                                System.nanoTime()
                        )
                );

        AtomicLong generation =
                audioGeneration.computeIfAbsent(
                        callId,
                        key -> new AtomicLong(0L)
                );

        long currentGeneration =
                generation.get();

        long now =
                System.nanoTime();

        long scheduledTime =
                nextSend.getAndUpdate(
                        previous -> {

                            long base =
                                    Math.max(
                                            previous,
                                            now
                                    );

                            return base
                                    + TimeUnit.MILLISECONDS
                                    .toNanos(
                                            OUTBOUND_AUDIO_PACKET_DELAY_MS
                                    );
                        }
                );

        long delayNanos =
                Math.max(
                        0L,
                        scheduledTime - now
                );

        schedulerFor(callId).schedule(
                () -> {

                    if (generation.get()
                            != currentGeneration) {

                        return;
                    }

                    WebSocketSession session =
                            getOpenSession(
                                    callId
                            );

                    if (session == null) {
                        return;
                    }

                    try {

                        sendAudioChunk(
                                callId,
                                streamId,
                                session,
                                audioChunk,
                                contentType
                        );

                    } catch (Exception exception) {

                        log.error(
                                "Unable to send scheduled TTS audio. " +
                                        "callId={}, streamId={}",
                                callId,
                                streamId,
                                exception
                        );
                    }
                },
                delayNanos,
                TimeUnit.NANOSECONDS
        );
    }

    /**
     * Flushes the remaining TTS audio for a completed response.
     *
     * <p>
     * Any remaining Linear16 PCM audio is padded with silence so
     * that the final packet has the configured Exotel packet size.
     *
     * @param callId application call identifier
     * @param contentType audio content type
     */
    public void flushAudio(
            String callId,
            String contentType) {

        String streamId =
                streamIds.get(
                        callId
                );

        flushAudio(
                callId,
                streamId,
                contentType,
                null
        );
    }



    /**
     * Flushes the remaining TTS audio using the supplied stream ID.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @param contentType audio content type
     */
    /**
     * Flushes the remaining TTS audio using the supplied stream ID.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @param contentType audio content type
     */
    public void flushAudio(
            String callId,
            String streamId,
            String contentType) {

        flushAudio(
                callId,
                streamId,
                contentType,
                null
        );
    }

    /**
     * Flushes the remaining TTS audio for the current call and
     * invokes the supplied callback after queued audio transmission
     * has completed.
     *
     * @param callId application call identifier
     * @param contentType audio content type
     * @param onPlaybackComplete callback invoked after playback queue
     *                           transmission completes
     */
    public void flushAudio(
            String callId,
            String contentType,
            Runnable onPlaybackComplete) {

        String streamId =
                streamIds.get(
                        callId
                );

        flushAudio(
                callId,
                streamId,
                contentType,
                onPlaybackComplete
        );
    }

    /**
     * Flushes the remaining TTS audio and optionally invokes a callback
     * after all currently scheduled outbound audio has been sent.
     *
     * <p>
     * The callback is not executed when TTS generation finishes.
     * It is scheduled based on the outbound audio scheduler so that
     * TTS playback remains active while audio is still being sent to
     * Exotel.
     * </p>
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @param contentType audio content type
     * @param onPlaybackComplete callback executed after queued audio
     *                           transmission completes
     */
    public void flushAudio(
            String callId,
            String streamId,
            String contentType,
            Runnable onPlaybackComplete) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        ByteArrayOutputStream buffer =
                outboundAudioBuffers.remove(
                        callId
                );

        outboundAudioPlaybackStarted.remove(callId);

        if (buffer != null) {

            byte[] remainingAudio;

            synchronized (buffer) {

                remainingAudio =
                        buffer.toByteArray();

                buffer.reset();
            }


            if (remainingAudio.length > 0) {

                int chunkSize =
                        ExotelWebSocketConstants
                                .OUTBOUND_AUDIO_CHUNK_SIZE_BYTES;

                int packetCount =
                        (remainingAudio.length + chunkSize - 1)
                                / chunkSize;

                for (int packetIndex = 0;
                     packetIndex < packetCount;
                     packetIndex++) {

                    int offset = packetIndex * chunkSize;

                    int bytesToCopy =
                            Math.min(
                                    chunkSize,
                                    remainingAudio.length - offset
                            );

                    /*
                     * Each outbound packet has the configured packet size.
                     * The final packet is zero-padded when it is partial.
                     */
                    byte[] audioPacket = new byte[chunkSize];

                    System.arraycopy(
                            remainingAudio,
                            offset,
                            audioPacket,
                            0,
                            bytesToCopy
                    );

                    scheduleAudioChunk(
                            callId,
                            streamId,
                            audioPacket,
                            contentType
                    );

                    log.debug(
                            "Final TTS audio packet queued. " +
                                    "callId={}, streamId={}, packetIndex={}, " +
                                    "packetCount={}, actualAudioBytes={}, " +
                                    "packetSizeBytes={}, padded={}",
                            callId,
                            streamId,
                            packetIndex + 1,
                            packetCount,
                            bytesToCopy,
                            chunkSize,
                            bytesToCopy < chunkSize
                    );
                }

                log.info(
                        "Final TTS audio flush queued. " +
                                "callId={}, streamId={}, totalAudioBytes={}, packetCount={}",
                        callId,
                        streamId,
                        remainingAudio.length,
                        packetCount
                );
            }

        }

        /*
         * Important:
         *
         * Even when there is no remaining buffer, there may already
         * be audio packets scheduled by sendAudio().
         *
         * Therefore the completion callback must be scheduled after
         * the current outbound audio queue.
         */
        if (onPlaybackComplete != null) {

            schedulePlaybackCompletion(
                    callId,
                    onPlaybackComplete
            );
        }
    }

    /**
     * Sends one audio chunk to the provider WebSocket.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     * @param session active WebSocket session
     * @param audioChunk audio chunk
     * @param contentType audio content type
     * @throws Exception when the WebSocket cannot send the message
     */
    private void sendAudioChunk(
            String callId,
            String streamId,
            WebSocketSession session,
            byte[] audioChunk,
            String contentType)
            throws Exception {

        if (!session.isOpen()) {

            throw new IllegalStateException(
                    "Voice Gateway WebSocket session is closed."
            );
        }

        String audioBase64 =
                Base64.getEncoder()
                        .encodeToString(
                                audioChunk
                        );
        log.debug(
                "EXOTEL OUTBOUND AUDIO CHECK. " +
                        "callId={}, streamId={}, sessionOpen={}, " +
                        "audioBytes={}, base64Length={}, contentType={}",
                callId,
                streamId,
                session != null && session.isOpen(),
                audioChunk.length,
                audioBase64.length(),
                contentType
        );

        VoiceGatewayResponseDto response =
                VoiceGatewayResponseDto.builder()
                        .callId(
                                callId
                        )
                        .streamId(
                                streamId
                        )
                        .action(
                                "MEDIA"
                        )
                        .audioBase64(
                                audioBase64
                        )
                        .contentType(
                                contentType
                        )
                        .build();

        String payload =
                responseMapper.toProviderMessage(
                        response
                );

        if (payload == null
                || payload.isBlank()) {

            log.warn(
                    "Unable to create provider audio payload. " +
                            "callId={}, streamId={}",
                    callId,
                    streamId
            );

            return;
        }

        log.debug(
                "Sending TTS audio to Exotel. " +
                        "callId={}, streamId={}, sessionId={}, " +
                        "audioBytes={}, base64Bytes={}, payloadBytes={}",
                callId,
                streamId,
                session.getId(),
                audioChunk.length,
                audioBase64.length(),
                payload.length()
        );

        log.info(
                "EXOTEL AUDIO PACKET SENT. " +
                        "callId={}, streamId={}, sessionId={}, " +
                        "timestamp={}, audioBytes={}, base64Length={}, " +
                        "contentType={}, payloadBytes={}",
                callId,
                streamId,
                session.getId(),
                java.time.Instant.now(),
                audioChunk.length,
                audioBase64.length(),
                contentType,
                payload.length()
        );

        sendText(
                session,
                payload
        );

        log.info(
                "EXOTEL OUTBOUND AUDIO SENT. "
                        + "callId={}, streamId={}, audioBytes={}",
                callId,
                streamId,
                audioChunk.length
        );

        log.debug(
                "Streaming TTS audio chunk sent to Exotel. " +
                        "callId={}, streamId={}, sessionId={}, " +
                        "audioBytes={}, contentType={}",
                callId,
                streamId,
                session.getId(),
                audioChunk.length,
                contentType
        );
    }

    /**
     * Clears already queued provider audio for a call.
     *
     * <p>
     * This method is used during caller barge-in.
     * </p>
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     */
    public void clearAudio(
            String callId,
            String streamId) {

        if (callId == null
                || callId.isBlank()) {

            return;
        }

        log.info(
                "EXOTEL AUDIO CLEAR REQUESTED. " +
                        "callId={}, streamId={}, timestamp={}",
                callId,
                streamId,
                java.time.Instant.now()
        );

        AtomicLong generation =
                audioGeneration.computeIfAbsent(
                        callId,
                        key -> new AtomicLong(0L)
                );

        generation.incrementAndGet();

        outboundAudioPlaybackStarted.remove(callId);

        nextAudioSendNanos.put(
                callId,
                new AtomicLong(
                        System.nanoTime()
                )
        );

        ByteArrayOutputStream buffer =
                outboundAudioBuffers.remove(
                        callId
                );

        if (buffer != null) {

            synchronized (buffer) {

                buffer.reset();
            }

            log.debug(
                    "Discarded buffered TTS audio during barge-in. " +
                            "callId={}",
                    callId
            );
        }

        if (streamId == null
                || streamId.isBlank()) {

            log.debug(
                    "Cannot clear provider audio because streamId " +
                            "is missing. callId={}",
                    callId
            );

            return;
        }

        WebSocketSession session =
                getOpenSession(
                        callId
                );

        if (session == null) {

            return;
        }

        try {

            VoiceGatewayResponseDto response =
                    VoiceGatewayResponseDto.builder()
                            .callId(
                                    callId
                            )
                            .streamId(
                                    streamId
                            )
                            .action(
                                    "LISTEN"
                            )
                            .listen(
                                    true
                            )
                            .clearAudio(
                                    true
                            )
                            .build();

            String payload =
                    responseMapper.toProviderMessage(
                            response
                    );

            if (payload == null
                    || payload.isBlank()) {

                log.warn(
                        "Unable to create provider clear-audio payload. " +
                                "callId={}, streamId={}",
                        callId,
                        streamId
                );

                return;
            }

            sendText(
                    session,
                    payload
            );

            log.info(
                    "Provider audio clear command sent. " +
                            "callId={}, streamId={}, sessionId={}",
                    callId,
                    streamId,
                    session.getId()
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to clear provider audio. " +
                            "callId={}, streamId={}",
                    callId,
                    streamId,
                    exception
            );
        }
    }

    /**
     * Returns the active open WebSocket session for a call.
     *
     * @param callId application call identifier
     * @return open WebSocket session or null
     */
    private WebSocketSession getOpenSession(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            return null;
        }

        WebSocketSession session =
                sessions.get(
                        callId
                );

        if (session == null) {

            log.warn(
                    "No active Voice Gateway session found. callId={}",
                    callId
            );

            return null;
        }

        if (!session.isOpen()) {

            log.warn(
                    "Voice Gateway session is already closed. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId()
            );

            remove(
                    callId
            );

            return null;
        }

        return session;
    }

    /**
     * Sends a text message through a WebSocket session.
     *
     * <p>
     * Spring's standard WebSocket session does not support multiple
     * concurrent writers safely. TTS audio, clear-audio commands,
     * and other gateway responses may be produced by different
     * application threads. Therefore all writes for the same
     * WebSocket session are serialized here.
     *
     * @param session WebSocket session
     * @param payload provider payload
     * @throws Exception when the WebSocket write fails
     */
    private void sendText(
            WebSocketSession session,
            String payload)
            throws Exception {

        synchronized (session) {

            if (!session.isOpen()) {

                throw new IllegalStateException(
                        "Voice Gateway WebSocket session is closed."
                );
            }

            session.sendMessage(
                    new TextMessage(
                            payload
                    )
            );
        }
    }

    /**
     * Closes the active WebSocket session associated with a call.
     *
     * @param callId application call identifier
     */
    public void close(
            String callId) {

        if (callId == null
                || callId.isBlank()) {

            log.warn(
                    "Cannot close Voice Gateway session because " +
                            "callId is missing."
            );

            return;
        }

        WebSocketSession session =
                sessions.get(
                        callId
                );

        if (session == null) {

            log.warn(
                    "No active Voice Gateway WebSocket session found. " +
                            "callId={}",
                    callId
            );

            return;
        }

        if (!session.isOpen()) {

            sessions.remove(
                    callId
            );

            log.debug(
                    "Voice Gateway WebSocket session was already closed. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId()
            );

            return;
        }

        try {

            session.close(
                    CloseStatus.NORMAL
            );

            sessions.remove(
                    callId
            );

            log.info(
                    "Voice Gateway WebSocket session closed. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId()
            );

        } catch (IOException exception) {

            log.error(
                    "Unable to close Voice Gateway WebSocket session. " +
                            "callId={}, sessionId={}",
                    callId,
                    session.getId(),
                    exception
            );
        }
    }

    /**
     * Registers the provider stream ID for a call.
     *
     * @param callId application call identifier
     * @param streamId provider stream identifier
     */
    public void registerStreamId(
            String callId,
            String streamId) {

        if (callId == null
                || callId.isBlank()
                || streamId == null
                || streamId.isBlank()) {

            return;
        }

        streamIds.put(
                callId,
                streamId
        );
    }

    /**
     * Maintains one ordered audio scheduler per active call.
     */
    private final Map<String, ScheduledExecutorService>
            outboundAudioSchedulers =
            new ConcurrentHashMap<>();

    private final Map<String, AtomicLong>
            nextAudioSendNanos =
            new ConcurrentHashMap<>();

    private final Map<String, AtomicLong>
            audioGeneration =
            new ConcurrentHashMap<>();

    private static final long
            OUTBOUND_AUDIO_PACKET_DELAY_MS = 200L;

    @PreDestroy
    public void shutdownAudioScheduler() {

        outboundAudioSchedulers
                .values()
                .forEach(ScheduledExecutorService::shutdownNow);

        outboundAudioSchedulers.clear();
    }

    /**
     * Returns the single-threaded outbound audio scheduler for a call.
     *
     * @param callId application call identifier
     * @return scheduler dedicated to the specified call
     */
    private ScheduledExecutorService schedulerFor(String callId) {

        return outboundAudioSchedulers.computeIfAbsent(
                callId,
                key -> Executors.newSingleThreadScheduledExecutor(
                        runnable -> {

                            Thread thread = new Thread(
                                    runnable,
                                    "exotel-audio-sender-" + key
                            );

                            thread.setDaemon(true);

                            return thread;
                        }
                )
        );
    }
}