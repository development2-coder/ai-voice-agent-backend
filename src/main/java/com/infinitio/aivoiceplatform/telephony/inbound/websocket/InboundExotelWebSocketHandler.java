package com.infinitio.aivoiceplatform.telephony.inbound.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.telephony.constants.ExotelWebSocketConstants;
import com.infinitio.aivoiceplatform.telephony.dto.websocket.ExotelWebSocketMessage;
import com.infinitio.aivoiceplatform.telephony.inbound.constants.InboundTelephonyConstants;
import com.infinitio.aivoiceplatform.telephony.inbound.service.InboundCallPreparationService;
import com.infinitio.aivoiceplatform.telephony.inbound.service.InboundCallStatusService;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyService;
import com.infinitio.aivoiceplatform.telephony.websocket.exotel.ExotelWebSocketHandler;
import com.infinitio.aivoiceplatform.telephony.inbound.config.InboundTelephonyProperties;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import com.infinitio.aivoiceplatform.telephony.constants.TelephonyConstants;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.Locale;
import com.infinitio.aivoiceplatform.telephony.dto.response.NormalizedCallEventDto;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
/**
 * WebSocket handler for inbound Exotel voice streams.
 *
 * <p>
 * This handler prepares the application Call and CallSession
 * when the Exotel START event is received and then delegates
 * the complete media processing lifecycle to the existing
 * Exotel WebSocket handler.
 * </p>
 *
 * <p>
 * Existing STT, TTS, Voice Gateway, recording, transcript,
 * DTMF and media processing are intentionally not duplicated.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InboundExotelWebSocketHandler
        extends TextWebSocketHandler {

    /**
     * JSON mapper used to parse Exotel WebSocket messages.
     */
    private final ObjectMapper objectMapper;

    /**
     * Service responsible for preparing the inbound Call
     * and CallSession.
     */
    private final InboundCallPreparationService
            inboundCallPreparationService;

    /**
     * Existing Exotel WebSocket handler responsible for
     * media and Voice Gateway processing.
     */
    private final ExotelWebSocketHandler
            exotelWebSocketHandler;

    private final InboundTelephonyProperties
            inboundTelephonyProperties;

    private final InboundCallStatusService inboundCallStatusService;

    private final TelephonyService telephonyService;

    private final CallRepository callRepository;

    /**
     * Service responsible for ending the Call Session when the
     * provider confirms a terminal call status.
     */
//    private final CallSessionUpdateService callSessionUpdateService;

    /**
     * Executor used to reconcile provider call status without
     * blocking the inbound WebSocket message-processing thread.
     */
    @Qualifier("voiceGatewayTaskExecutor")
    private final ThreadPoolTaskExecutor voiceGatewayTaskExecutor;

    /**
     * Tracks inbound calls that currently have a reconciliation job
     * running. Multiple WebSocket lifecycle events for the same call
     * must not start duplicate jobs.
     */
    private final Set<String> reconciliationInProgress =
            ConcurrentHashMap.newKeySet();

    /**
     * Handles a newly established inbound WebSocket connection.
     *
     * @param session WebSocket session
     */
    @Override
    public void afterConnectionEstablished(
            WebSocketSession session) {

        log.info(
                "Inbound Exotel WebSocket connection established. " +
                        "sessionId={}, uri={}",
                session.getId(),
                session.getUri()
        );

        /*
         * Delegate lifecycle handling to the existing handler.
         */
        exotelWebSocketHandler.afterConnectionEstablished(
                session
        );
    }

    /**
     * Delegates a WebSocket message to the existing Exotel
     * message-processing pipeline.
     *
     * <p>
     * This method is exposed for provider-specific WebSocket
     * adapters such as inbound telephony, while keeping the
     * existing message-processing implementation unchanged.
     * </p>
     *
     * @param session WebSocket session
     * @param message incoming WebSocket message
     */
    public void handleMessage(
            WebSocketSession session,
            TextMessage message) {

        handleTextMessage(
                session,
                message
        );
    }

    /**
     * Processes an inbound Exotel WebSocket message.
     *
     * <p>
     * The inbound Call is prepared before the existing handler
     * processes the START event. This is required because the
     * existing handler resolves the application Call ID using
     * the Exotel provider call SID.
     * </p>
     *
     * @param session WebSocket session
     * @param message incoming WebSocket message
     */
    @Override
    protected void handleTextMessage(
            WebSocketSession session,
            TextMessage message) {

        if (message == null
                || message.getPayload() == null
                || message.getPayload().isBlank()) {

            log.warn(
                    "Ignoring empty inbound Exotel WebSocket message. " +
                            "sessionId={}",
                    session.getId()
            );

            return;
        }

        String payload =
                message.getPayload();

        try {

            JsonNode rootNode =
                    objectMapper.readTree(
                            payload
                    );

            String event =
                    rootNode.path(
                            ExotelWebSocketConstants.FIELD_EVENT
                    ).asText();

            if (event == null
                    || event.isBlank()) {

                log.warn(
                        "Inbound Exotel WebSocket message does not " +
                                "contain an event. sessionId={}",
                        session.getId()
                );

                return;
            }

            log.info(
                    "Inbound Exotel WebSocket event received. " +
                            "sessionId={}, event={}",
                    session.getId(),
                    event
            );

            /*
             * -----------------------------------------------------
             * START EVENT
             * -----------------------------------------------------
             *
             * Prepare the application Call and CallSession BEFORE
             * the existing handler processes the START event.
             */
            if (ExotelWebSocketConstants.EVENT_START
                    .equalsIgnoreCase(event)) {

                prepareInboundCall(
                        session,
                        rootNode
                );
            }

            if (ExotelWebSocketConstants.EVENT_MEDIA
                    .equalsIgnoreCase(event)) {

                markInboundCallInProgress(session);
            }


            if (ExotelWebSocketConstants.EVENT_STOP
                    .equalsIgnoreCase(event)) {

                Call call = getInboundCall(session);

                if (call != null
                        && call.getProviderCallId() != null
                        && !call.getProviderCallId().isBlank()) {

                    String callPublicId = call.getPublicId();
                    String providerCallId = call.getProviderCallId();

                    log.info(
                            "Inbound Exotel media stream stopped. "
                                    + "Scheduling status reconciliation. "
                                    + "callPublicId={}, providerCallId={}",
                            callPublicId,
                            providerCallId
                    );

//                    voiceGatewayTaskExecutor.execute(() -> {
//                        try {
//                            telephonyService.reconcileCallStatus(
//                                    TelephonyConstants.PROVIDER_EXOTEL,
//                                    providerCallId
//                            );
//
//                            log.info(
//                                    "Inbound Exotel call status reconciliation "
//                                            + "finished. callPublicId={}, "
//                                            + "providerCallId={}",
//                                    callPublicId,
//                                    providerCallId
//                            );
//
//                        } catch (Exception exception) {
//                            log.warn(
//                                    "Inbound Exotel call status reconciliation "
//                                            + "failed. callPublicId={}, "
//                                            + "providerCallId={}",
//                                    callPublicId,
//                                    providerCallId,
//                                    exception
//                            );
//                        }
//                    });


                    scheduleInboundReconciliation(
                            callPublicId,
                            providerCallId,
                            "STOP"
                    );

                } else {
                    log.warn(
                            "Cannot reconcile inbound Exotel call because "
                                    + "the call or provider call ID is missing. "
                                    + "sessionId={}",
                            session.getId()
                    );
                }
            }


            /*
             * -----------------------------------------------------
             * EXISTING EXOTEL RUNTIME
             * -----------------------------------------------------
             *
             * Do not duplicate existing media/STT/TTS/runtime
             * implementation. The current working handler remains
             * the single owner of Exotel media processing.
             */
            exotelWebSocketHandler.handleMessage(
                    session,
                    message
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to process inbound Exotel WebSocket " +
                            "message. sessionId={}, event={}",
                    session.getId(),
                    extractEvent(payload),
                    exception
            );

            markInboundCallFailed(session);

            closeSessionAfterPreparationFailure(
                    session
            );
        }
    }


    /**
     * Schedules at most one active reconciliation job per provider call.
     *
     * The key is removed when the job finishes, including when retries
     * are exhausted, so a later lifecycle event can trigger recovery again.
     */
    private void scheduleInboundReconciliation(
            String callPublicId,
            String providerCallId,
            String trigger) {

        if (providerCallId == null || providerCallId.isBlank()) {
            log.warn(
                    "Cannot schedule inbound reconciliation: providerCallId is missing. "
                            + "callPublicId={}, trigger={}",
                    callPublicId,
                    trigger
            );
            return;
        }

        if (!reconciliationInProgress.add(providerCallId)) {
            log.debug(
                    "Inbound reconciliation already running; skipping duplicate. "
                            + "callPublicId={}, providerCallId={}, trigger={}",
                    callPublicId,
                    providerCallId,
                    trigger
            );
            return;
        }

        log.info(
                "Scheduling inbound call reconciliation. "
                        + "callPublicId={}, providerCallId={}, trigger={}",
                callPublicId,
                providerCallId,
                trigger
        );

        try {
            voiceGatewayTaskExecutor.execute(() -> {
                try {
                    reconcileInboundCallWithRetries(
                            callPublicId,
                            providerCallId
                    );
                } catch (Exception exception) {
                    log.error(
                            "Unexpected error during inbound call reconciliation. "
                                    + "callPublicId={}, providerCallId={}, trigger={}",
                            callPublicId,
                            providerCallId,
                            trigger,
                            exception
                    );
                } finally {
                    reconciliationInProgress.remove(providerCallId);

                    log.debug(
                            "Inbound reconciliation job released. "
                                    + "callPublicId={}, providerCallId={}",
                            callPublicId,
                            providerCallId
                    );
                }
            });
        } catch (RuntimeException exception) {
            // Release the key if the executor rejects or cannot accept the job.
            reconciliationInProgress.remove(providerCallId);

            log.error(
                    "Unable to submit inbound reconciliation job. "
                            + "callPublicId={}, providerCallId={}, trigger={}",
                    callPublicId,
                    providerCallId,
                    trigger,
                    exception
            );

            throw exception;
        }
    }


    /**
     * Reconciles the inbound call status with the provider using
     * a bounded retry policy.
     *
     * @param callPublicId application call public ID
     * @param providerCallId provider call ID
     */
    private void reconcileInboundCallWithRetries(
            String callPublicId,
            String providerCallId) {

        final int maxAttempts = 4;
        final long retryDelayMillis = 2000L;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                var event = telephonyService.reconcileCallStatus(
                        com.infinitio.aivoiceplatform.telephony.constants
                                .TelephonyConstants.PROVIDER_EXOTEL,
                        providerCallId
                );


//                if (event != null
//                        && event.getEvent() != null
//                        && isTerminalProviderEvent(event.getEvent())) {
//
//                    log.info(
//                            "Terminal inbound call status confirmed. "
//                                    + "callPublicId={}, providerCallId={}, "
//                                    + "status={}, attempt={}",
//                            callPublicId,
//                            providerCallId,
//                            event.getEvent(),
//                            attempt
//                    );
//
////                    try {
////                        callSessionUpdateService.endCallSession(
////                                callPublicId
////                        );
////
////                        log.info(
////                                "Inbound Call Session ended after provider "
////                                        + "terminal status confirmation. "
////                                        + "callPublicId={}, providerCallId={}",
////                                callPublicId,
////                                providerCallId
////                        );
////
////                        return;
////
////                    } catch (Exception exception) {
////                        log.error(
////                                "Provider confirmed terminal status, but "
////                                        + "Call Session termination failed. "
////                                        + "callPublicId={}, providerCallId={}, "
////                                        + "attempt={}/{}",
////                                callPublicId,
////                                providerCallId,
////                                attempt,
////                                maxAttempts,
////                                exception
////                        );
////                    }
//
//                    if (event != null
//                            && event.getEvent() != null
//                            && isTerminalProviderEvent(event.getEvent())) {
//
//                        log.info(
//                                "Terminal inbound call status confirmed. "
//                                        + "callPublicId={}, providerCallId={}, "
//                                        + "status={}, attempt={}",
//                                callPublicId,
//                                providerCallId,
//                                event.getEvent(),
//                                attempt
//                        );
//
//                        /*
//                         * TelephonyServiceImpl already synchronizes
//                         * the CallSession when processing this event.
//                         */
//                        return;
//                    }
//                }

                if (event != null
                        && event.getEvent() != null
                        && isTerminalProviderEvent(event.getEvent())) {

                    log.info(
                            "Terminal inbound call status confirmed. "
                                    + "callPublicId={}, providerCallId={}, "
                                    + "status={}, attempt={}",
                            callPublicId,
                            providerCallId,
                            event.getEvent(),
                            attempt
                    );

                    /*
                     * TelephonyServiceImpl already synchronizes
                     * the CallSession when processing this event.
                     */
                    return;
                }


                log.info(
                        "Inbound call is not yet confirmed terminal. "
                                + "callPublicId={}, providerCallId={}, "
                                + "attempt={}/{}",
                        callPublicId,
                        providerCallId,
                        attempt,
                        maxAttempts
                );

            } catch (Exception exception) {
                log.warn(
                        "Inbound call status reconciliation attempt failed. "
                                + "callPublicId={}, providerCallId={}, "
                                + "attempt={}/{}",
                        callPublicId,
                        providerCallId,
                        attempt,
                        maxAttempts,
                        exception
                );
            }

            if (attempt < maxAttempts) {
                try {
                    Thread.sleep(retryDelayMillis);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();

                    log.warn(
                            "Inbound call reconciliation interrupted. "
                                    + "callPublicId={}, providerCallId={}",
                            callPublicId,
                            providerCallId
                    );

                    return;
                }
            }
        }

        log.warn(
                "Inbound call status remains unconfirmed after retries. "
                        + "callPublicId={}, providerCallId={}",
                callPublicId,
                providerCallId
        );
    }

    /**
     * Checks whether a provider event represents a terminal call state.
     *
     * @param event provider event name
     * @return true if the event is terminal
     */
    private boolean isTerminalProviderEvent(String event) {

        if (event == null || event.isBlank()) {
            return false;
        }

        return switch (event.trim().toUpperCase(Locale.ROOT)) {
            case "COMPLETED",
                 "ENDED",
                 "FAILED",
                 "BUSY",
                 "NO_ANSWER",
                 "CANCELLED",
                 "CANCELED",
                 "REJECTED" -> true;
            default -> false;
        };
    }


    /**
     * Marks the inbound Call as failed when processing
     * of the WebSocket event fails.
     *
     * @param session inbound WebSocket session
     */
    private void markInboundCallFailed(
            WebSocketSession session) {

        Call call = getInboundCall(session);

        if (call == null) {
            return;
        }

        inboundCallStatusService.markFailed(call);
    }

    /**
     * Marks the inbound Call as in progress when media
     * processing starts.
     *
     * @param session inbound WebSocket session
     */
    private void markInboundCallInProgress(
            WebSocketSession session) {

        Call call = getInboundCall(session);

        if (call == null) {
            return;
        }

        inboundCallStatusService.markInProgress(call);
    }

    /**
     * Marks the inbound Call as completed when Exotel
     * sends the STOP event.
     *
     * @param session inbound WebSocket session
     */
    private void markInboundCallCompleted(
            WebSocketSession session) {

        Call call = getInboundCall(session);

        if (call == null) {
            return;
        }

        inboundCallStatusService.markCompleted(call);
    }

    /**
     * Prepares the application Call and CallSession from
     * the Exotel START event.
     *
     * @param session WebSocket session
     * @param rootNode parsed Exotel START event
     */
    private void prepareInboundCall(
            WebSocketSession session,
            JsonNode rootNode) {

        validateInboundConfiguration();

        ExotelWebSocketMessage message =
                objectMapper.convertValue(
                        rootNode,
                        ExotelWebSocketMessage.class
                );

        ExotelWebSocketMessage.ExotelStartMessage start =
                message.getStart();

        if (start == null) {

            throw new IllegalStateException(
                    "Exotel START event does not contain start metadata."
            );
        }

        String providerCallId =
                start.getCallSid();

        String callerNumber =
                start.getFrom();

        String calledNumber =
                start.getTo();

        validateStartData(
                providerCallId,
                callerNumber,
                calledNumber
        );

        log.info(
                "Preparing inbound Exotel call. " +
                        "sessionId={}, providerCallId={}, " +
                        "callerNumber={}, calledNumber={}",
                session.getId(),
                providerCallId,
                maskPhoneNumber(callerNumber),
                maskPhoneNumber(calledNumber)
        );

        Call call =
                inboundCallPreparationService
                        .prepareInboundCall(
                                inboundTelephonyProperties
                                        .getProvider(),
                                providerCallId,
                                callerNumber,
                                calledNumber
                        );

        // Capture the actual customer leg SID from Exotel START.
        String customerLegSid = start.getLegSid();

        if (customerLegSid != null && !customerLegSid.isBlank()) {

            call.setProviderCustomerLegSid(customerLegSid.trim());

            call = callRepository.saveAndFlush(call);

            log.info(
                    "Exotel customer leg SID captured. " +
                            "providerCallId={}, customerLegSid={}",
                    providerCallId,
                    customerLegSid
            );

        } else {

            log.warn(
                    "Exotel START event does not contain leg_sid. " +
                            "providerCallId={}",
                    providerCallId
            );
        }

        session.getAttributes().put(
                InboundTelephonyConstants.ATTRIBUTE_CALL,
                call
        );

        /*
         * Store inbound information in the WebSocket session.
         *
         * The existing ExotelWebSocketHandler will overwrite its
         * own standard attributes when it processes START.
         */
        session.getAttributes().put(
                InboundTelephonyConstants.SESSION_CALL_ID,
                call.getPublicId()
        );

        session.getAttributes().put(
                InboundTelephonyConstants
                        .SESSION_PROVIDER_CALL_ID,
                providerCallId
        );

        session.getAttributes().put(
                InboundTelephonyConstants
                        .SESSION_CALLER_NUMBER,
                callerNumber
        );

        session.getAttributes().put(
                InboundTelephonyConstants
                        .SESSION_CALLED_NUMBER,
                calledNumber
        );

        if (start.getStreamSid() != null
                && !start.getStreamSid().isBlank()) {

            session.getAttributes().put(
                    InboundTelephonyConstants
                            .SESSION_STREAM_ID,
                    start.getStreamSid()
            );
        }

        if (start.getMediaFormat() != null) {

            if (start.getMediaFormat().getSampleRate()
                    != null) {

                session.getAttributes().put(
                        InboundTelephonyConstants
                                .SESSION_SAMPLE_RATE,
                        start.getMediaFormat()
                                .getSampleRate()
                );
            }

            if (start.getMediaFormat().getEncoding()
                    != null
                    && !start.getMediaFormat()
                    .getEncoding()
                    .isBlank()) {

                session.getAttributes().put(
                        InboundTelephonyConstants
                                .SESSION_AUDIO_ENCODING,
                        start.getMediaFormat()
                                .getEncoding()
                );
            }
        }

        log.info(
                "Inbound Exotel Call prepared successfully. " +
                        "sessionId={}, callPublicId={}, " +
                        "providerCallId={}, streamId={}",
                session.getId(),
                call.getPublicId(),
                providerCallId,
                start.getStreamSid()
        );
    }

    /**
     * Validates the inbound telephony configuration required
     * for processing the WebSocket call.
     */
    private void validateInboundConfiguration() {

        if (!Boolean.TRUE.equals(
                inboundTelephonyProperties.getEnabled())) {

            throw new IllegalStateException(
                    "Inbound telephony is disabled."
            );
        }

        if (inboundTelephonyProperties.getProvider() == null
                || inboundTelephonyProperties
                .getProvider()
                .isBlank()) {

            throw new IllegalStateException(
                    "Inbound telephony provider is not configured."
            );
        }
    }

    /**
     * Validates required values received from Exotel START.
     *
     * @param providerCallId provider call ID
     * @param callerNumber caller number
     * @param calledNumber called number
     */
    private void validateStartData(
            String providerCallId,
            String callerNumber,
            String calledNumber) {

        if (providerCallId == null
                || providerCallId.isBlank()) {

            throw new IllegalArgumentException(
                    "Exotel provider call ID is required."
            );
        }

        if (callerNumber == null
                || callerNumber.isBlank()) {

            throw new IllegalArgumentException(
                    "Exotel caller number is required."
            );
        }

        if (calledNumber == null
                || calledNumber.isBlank()) {

            throw new IllegalArgumentException(
                    "Exotel called number is required."
            );
        }
    }

    /**
     * Closes the WebSocket when inbound call preparation fails.
     *
     * @param session WebSocket session
     */
    private void closeSessionAfterPreparationFailure(
            WebSocketSession session) {

        try {

            if (session.isOpen()) {

                session.close(
                        CloseStatus.SERVER_ERROR
                );
            }

        } catch (Exception closeException) {

            log.error(
                    "Unable to close inbound Exotel WebSocket " +
                            "after preparation failure. sessionId={}",
                    session.getId(),
                    closeException
            );
        }
    }

    /**
     * Extracts an event name for error logging.
     *
     * @param payload WebSocket payload
     * @return event name or UNKNOWN
     */
    private String extractEvent(
            String payload) {

        try {

            JsonNode root =
                    objectMapper.readTree(
                            payload
                    );

            return root.path(
                    ExotelWebSocketConstants.FIELD_EVENT
            ).asText("UNKNOWN");

        } catch (Exception exception) {

            return "UNKNOWN";
        }
    }

    /**
     * Masks phone number values before writing them to logs.
     *
     * @param phoneNumber phone number
     * @return masked phone number
     */
    private String maskPhoneNumber(
            String phoneNumber) {

        if (phoneNumber == null
                || phoneNumber.isBlank()) {

            return "****";
        }

        String normalized =
                phoneNumber.trim();

        if (normalized.length() <= 4) {

            return "****";
        }

        return "****"
                + normalized.substring(
                normalized.length() - 4
        );
    }

    /**
     * Handles inbound WebSocket connection closure.
     *
     * @param session WebSocket session
     * @param status close status
     */
    @Override
    public void afterConnectionClosed(
            WebSocketSession session,
            CloseStatus status) {

        log.info(
                "Inbound Exotel WebSocket connection closed. "
                        + "sessionId={}, statusCode={}, reason={}",
                session.getId(),
                status.getCode(),
                status.getReason()
        );

        Call call = getInboundCall(session);

        if (call != null
                && call.getPublicId() != null
                && call.getProviderCallId() != null
                && !call.getProviderCallId().isBlank()) {

            String callPublicId = call.getPublicId();
            String providerCallId = call.getProviderCallId();

            log.info(
                    "Scheduling inbound call reconciliation after "
                            + "WebSocket closure. "
                            + "callPublicId={}, providerCallId={}, "
                            + "closeCode={}",
                    callPublicId,
                    providerCallId,
                    status.getCode()
            );

            scheduleInboundReconciliation(
                    callPublicId,
                    providerCallId,
                    "WEBSOCKET_CLOSED"
            );

        } else {

            log.warn(
                    "Cannot reconcile inbound call after WebSocket closure. "
                            + "Call details unavailable. sessionId={}",
                    session.getId()
            );
        }

        /*
         * Preserve the existing shared Voice Gateway cleanup.
         */
        exotelWebSocketHandler.afterConnectionClosed(
                session,
                status
        );
    }

    /**
     * Handles WebSocket transport errors.
     *
     * @param session WebSocket session
     * @param exception transport exception
     */

    @Override
    public void handleTransportError(
            WebSocketSession session,
            Throwable exception) {

        log.warn(
                "Inbound Exotel WebSocket transport error. "
                        + "sessionId={}, message={}",
                session.getId(),
                exception.getMessage(),
                exception
        );

        Call call = getInboundCall(session);

        if (call != null
                && call.getPublicId() != null
                && call.getProviderCallId() != null
                && !call.getProviderCallId().isBlank()) {

            String callPublicId = call.getPublicId();
            String providerCallId = call.getProviderCallId();

            log.info(
                    "Scheduling Exotel status reconciliation after "
                            + "WebSocket transport error. "
                            + "callPublicId={}, providerCallId={}",
                    callPublicId,
                    providerCallId
            );

            scheduleInboundReconciliation(
                    callPublicId,
                    providerCallId,
                    "TRANSPORT_ERROR"
            );

        } else {
            log.warn(
                    "Cannot reconcile inbound call after WebSocket "
                            + "transport error because call details "
                            + "are missing. sessionId={}",
                    session.getId()
            );
        }

        exotelWebSocketHandler.handleTransportError(
                session,
                exception
        );
    }


    /**
     * Retrieves the inbound Call associated with the WebSocket session.
     *
     * @param session inbound WebSocket session
     * @return associated Call, or null when unavailable
     */
    private Call getInboundCall(
            WebSocketSession session) {

        Object value =
                session.getAttributes().get(
                        InboundTelephonyConstants.ATTRIBUTE_CALL
                );

        if (value instanceof Call call) {
            return call;
        }

        log.warn(
                "Inbound Call not found in WebSocket session. " +
                        "sessionId={}",
                session.getId()
        );

        return null;
    }
}