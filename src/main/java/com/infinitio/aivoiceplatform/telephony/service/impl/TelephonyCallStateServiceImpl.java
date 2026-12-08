package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.callrecording.service.CallRecordingService;
import com.infinitio.aivoiceplatform.telephony.constants.TelephonyConstants;
import com.infinitio.aivoiceplatform.telephony.dto.response.NormalizedCallEventDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.ProviderCallResponseDto;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyCallStateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.infinitio.aivoiceplatform.callrecording.dto.response.CallRecordingResponse;
import com.infinitio.aivoiceplatform.transcript.service.TranscriptService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Implementation responsible for Call lifecycle state changes.
 *
 * <p>
 * Provider-specific events must already be normalized before
 * reaching this service.
 * </p>
 *
 * <p>
 * Recording information received through a telephony webhook
 * is forwarded to CallRecordingService after the Call entity
 * is updated.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TelephonyCallStateServiceImpl
        implements TelephonyCallStateService {

    private static final String OUTBOUND =
            "OUTBOUND";

    private static final String INITIATED =
            "INITIATED";

    private final CallRecordingService
            callRecordingService;

    private final TranscriptService
            transcriptService;

    /**
     * Initializes a Call before the provider request.
     *
     * @param call call entity
     * @param providerCode provider code
     * @param fromNumber caller number
     * @param toNumber destination number
     */
    @Override
    public void initializeOutboundCall(
            Call call,
            String providerCode,
            String fromNumber,
            String toNumber) {

        if (call == null) {

            log.warn(
                    "Cannot initialize null Call."
            );

            return;
        }

        call.setProvider(
                providerCode
        );

        call.setFromNumber(
                fromNumber
        );

        call.setToNumber(
                toNumber
        );

        call.setDirection(
                OUTBOUND
        );

        call.setStatus(
                INITIATED
        );

        call.setStartedAt(
                LocalDateTime.now()
        );

        log.info(
                "Call initialized for outbound telephony. "
                        + "callPublicId={}, provider={}, "
                        + "from={}, to={}",
                call.getPublicId(),
                providerCode,
                fromNumber,
                toNumber
        );
    }

    /**
     * Updates a Call using the provider response received
     * immediately after the outbound request.
     *
     * @param call call entity
     * @param response provider response
     */
    @Override
    public void updateFromProviderResponse(
            Call call,
            ProviderCallResponseDto response) {

        if (call == null
                || response == null) {

            return;
        }

        if (response.getProviderCallId() != null
                && !response
                .getProviderCallId()
                .isBlank()) {

            call.setProviderCallId(
                    response.getProviderCallId()
            );
        }


        if (response.getStatus() != null
                && !response.getStatus().isBlank()) {

            String providerStatus = response.getStatus()
                    .trim()
                    .toLowerCase(java.util.Locale.ROOT);

            /*
             * The immediate create-call response only confirms that
             * Exotel accepted the request. It does not prove that the
             * customer answered. The actual answer state is established
             * by the normalized provider webhook event.
             */
            switch (providerStatus) {

                case "in-progress",
                     "in_progress",
                     "answered",
                     "connected" ->

                        call.setStatus(
                                TelephonyConstants.EVENT_CALL_INITIATED
                        );

                case "queued",
                     "initiated",
                     "ringing" ->

                        call.setStatus(
                                providerStatus.equals("ringing")
                                        ? TelephonyConstants.EVENT_CALL_RINGING
                                        : TelephonyConstants.EVENT_CALL_INITIATED
                        );

                case "completed",
                     "failed",
                     "busy",
                     "no-answer",
                     "no_answer",
                     "cancelled",
                     "canceled",
                     "rejected" ->

                        call.setStatus(
                                providerStatus.replace('-', '_')
                                        .toUpperCase(java.util.Locale.ROOT)
                        );

                default -> log.warn(
                        "Unknown immediate provider status; "
                                + "keeping call non-connected. "
                                + "callPublicId={}, providerStatus={}",
                        call.getPublicId(),
                        response.getStatus()
                );
            }
        }


        log.info(
                "Call updated from provider response. "
                        + "callPublicId={}, providerCallId={}, "
                        + "providerStatus={}",
                call.getPublicId(),
                call.getProviderCallId(),
                response.getStatus()
        );
    }

    /**
     * Updates Call lifecycle state from a normalized
     * provider webhook event.
     *
     * @param call call entity
     * @param event normalized provider event
     */
    @Override
    public void updateFromWebhookEvent(
            Call call,
            NormalizedCallEventDto event) {

        if (call == null
                || event == null) {

            log.warn(
                    "Cannot update Call lifecycle because "
                            + "Call or event is null."
            );

            return;
        }

        String eventName =
                event.getEvent();

        log.info(
                "Updating Call from telephony webhook. "
                        + "callPublicId={}, providerCallId={}, event={}",
                call.getPublicId(),
                call.getProviderCallId(),
                eventName
        );

        updateProviderInformation(
                call,
                event
        );

        if (isTerminalStatus(call.getStatus())
                && !isTerminalEvent(eventName)) {

            if (event.getRecordingUrl() != null
                    && !event.getRecordingUrl().isBlank()) {

                processRecording(call, event);
            }

            log.info(
                    "Ignoring non-terminal event for an already terminal call. "
                            + "callPublicId={}, currentStatus={}, incomingEvent={}",
                    call.getPublicId(),
                    call.getStatus(),
                    eventName
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL INITIATED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_INITIATED
                .equalsIgnoreCase(
                        eventName
                )) {

            call.setStatus(
                    TelephonyConstants
                            .EVENT_CALL_INITIATED
            );

            if (call.getStartedAt() == null) {

                call.setStartedAt(
                        toLocalDateTime(
                                event.getTimestamp()
                        )
                );
            }

            log.debug(
                    "Call marked as initiated. "
                            + "callPublicId={}",
                    call.getPublicId()
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL RINGING
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_RINGING
                .equalsIgnoreCase(
                        eventName
                )) {

            call.setStatus(
                    TelephonyConstants
                            .EVENT_CALL_RINGING
            );

            if (call.getStartedAt() == null) {

                call.setStartedAt(
                        toLocalDateTime(
                                event.getTimestamp()
                        )
                );
            }

            log.debug(
                    "Call marked as ringing. "
                            + "callPublicId={}",
                    call.getPublicId()
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL ANSWERED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_ANSWERED
                .equalsIgnoreCase(
                        eventName
                )) {

            call.setStatus(
                    TelephonyConstants
                            .EVENT_CALL_ANSWERED
            );

            LocalDateTime answeredAt =
                    toLocalDateTime(
                            event.getTimestamp()
                    );

            call.setAnsweredAt(
                    answeredAt
            );

            if (call.getStartedAt() == null) {

                call.setStartedAt(
                        answeredAt
                );
            }

            log.info(
                    "Call marked as answered. "
                            + "callPublicId={}, answeredAt={}",
                    call.getPublicId(),
                    answeredAt
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL COMPLETED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_COMPLETED
                .equalsIgnoreCase(
                        eventName
                )
                || TelephonyConstants.EVENT_CALL_ENDED
                .equalsIgnoreCase(
                        eventName
                )) {

            call.setStatus(
                    TelephonyConstants
                            .EVENT_CALL_COMPLETED
            );

            LocalDateTime endedAt = toLocalDateTime(
                    event.getEndTimestamp() != null
                            ? event.getEndTimestamp()
                            : event.getTimestamp()
            );

            call.setEndedAt(endedAt);

            updateDuration(
                    call,
                    endedAt,
                    event.getCallDurationSeconds()
            );

            /*
             * Process recording first.
             *
             * Recording download failure must NOT prevent
             * complete transcript finalization.
             */
            CallRecordingResponse recordingResponse =
                    processRecording(
                            call,
                            event
                    );

            /*
             * Finalize the complete transcript independently
             * from recording persistence.
             *
             * If recording was successfully persisted, associate
             * the transcript with that recording.
             *
             * If recording is unavailable, transcript is still
             * finalized with a null recording reference.
             */
            try {

                String recordingPublicId = null;

                if (recordingResponse != null
                        && recordingResponse.getPublicId() != null
                        && !recordingResponse
                        .getPublicId()
                        .isBlank()) {

                    recordingPublicId =
                            recordingResponse.getPublicId();
                }

                transcriptService.finalizeCallTranscript(
                        call.getPublicId(),
                        recordingPublicId
                );

                log.info(
                        "Complete call transcript finalized "
                                + "independently of recording. "
                                + "callPublicId={}, recordingPublicId={}",
                        call.getPublicId(),
                        recordingPublicId
                );

            } catch (Exception exception) {

                /*
                 * Transcript finalization failure must not prevent
                 * the call itself from being marked completed.
                 */
                log.error(
                        "Unable to finalize complete call transcript. "
                                + "callPublicId={}, reason={}",
                        call.getPublicId(),
                        exception.getMessage(),
                        exception
                );
            }

            log.info(
                    "Call marked as completed. "
                            + "callPublicId={}, endedAt={}, "
                            + "durationSeconds={}",
                    call.getPublicId(),
                    endedAt,
                    call.getDurationSeconds()
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL FAILED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_FAILED
                .equalsIgnoreCase(
                        eventName
                )) {

            markFailed(
                    call,
                    "Telephony provider reported call failure."
            );

            /*
             * A provider may send recording information together
             * with a terminal event. Process it independently.
             */
            processRecording(
                    call,
                    event
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL BUSY
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_BUSY
                .equalsIgnoreCase(
                        eventName
                )) {

            markTerminalStatus(
                    call,
                    TelephonyConstants.EVENT_CALL_BUSY
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL NO ANSWER
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_NO_ANSWER
                .equalsIgnoreCase(
                        eventName
                )) {

            markTerminalStatus(
                    call,
                    TelephonyConstants.EVENT_CALL_NO_ANSWER
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL CANCELLED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_CANCELLED
                .equalsIgnoreCase(
                        eventName
                )) {

            markTerminalStatus(
                    call,
                    TelephonyConstants.EVENT_CALL_CANCELLED
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * CALL REJECTED
         * ---------------------------------------------------------
         */
        if (TelephonyConstants.EVENT_CALL_REJECTED
                .equalsIgnoreCase(
                        eventName
                )) {

            markTerminalStatus(
                    call,
                    TelephonyConstants.EVENT_CALL_REJECTED
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * RECORDING-ONLY EVENT
         * ---------------------------------------------------------
         *
         * Some providers send the recording callback separately
         * from call.completed.
         */
        if (event.getRecordingUrl() != null
                && !event
                .getRecordingUrl()
                .isBlank()) {

            processRecording(
                    call,
                    event
            );

            return;
        }

        /*
         * ---------------------------------------------------------
         * UNKNOWN EVENT
         * ---------------------------------------------------------
         */
        log.warn(
                "Unknown normalized telephony event. "
                        + "callPublicId={}, event={}",
                call.getPublicId(),
                eventName
        );
    }


    private boolean isTerminalStatus(String status) {

        if (status == null) {
            return false;
        }

        return switch (status.trim().toUpperCase(
                java.util.Locale.ROOT)) {
            case "COMPLETED", "ENDED", "FAILED", "BUSY",
                 "NO_ANSWER", "CANCELLED", "CANCELED", "REJECTED" -> true;
            default -> false;
        };
    }

    private boolean isTerminalEvent(String event) {
        return isTerminalStatus(event);
    }

    /**
     * Updates basic provider information from the webhook.
     *
     * @param call call entity
     * @param event normalized event
     */
    private void updateProviderInformation(
            Call call,
            NormalizedCallEventDto event) {

        if (event.getProviderCallId() != null
                && !event
                .getProviderCallId()
                .isBlank()) {

            call.setProviderCallId(
                    event.getProviderCallId()
            );
        }

        if (event.getProvider() != null
                && !event
                .getProvider()
                .isBlank()) {

            call.setProvider(
                    event.getProvider()
            );
        }

        /*
         * ---------------------------------------------------------
         * NUMBER HANDLING
         * ---------------------------------------------------------
         *
         * The Call entity stores the platform-level logical
         * direction:
         *
         * OUTBOUND:
         *     fromNumber = configured caller / Exotel number
         *     toNumber   = customer destination
         *
         * Exotel's outbound Connect webhook represents the
         * provider call legs differently. Therefore, provider
         * webhook From/To values must not overwrite the logical
         * Call numbers for outbound calls.
         *
         * The correct numbers were already persisted when the
         * outbound Call was created.
         */
        if (!OUTBOUND.equalsIgnoreCase(
                call.getDirection()
        )) {

            if (event.getFromNumber() != null
                    && !event
                    .getFromNumber()
                    .isBlank()) {

                call.setFromNumber(
                        event.getFromNumber()
                );
            }

            if (event.getToNumber() != null
                    && !event
                    .getToNumber()
                    .isBlank()) {

                call.setToNumber(
                        event.getToNumber()
                );
            }

        } else {

            log.debug(
                    "Preserving logical outbound Call numbers. "
                            + "callPublicId={}, fromNumber={}, toNumber={}, "
                            + "providerFrom={}, providerTo={}",
                    call.getPublicId(),
                    call.getFromNumber(),
                    call.getToNumber(),
                    event.getFromNumber(),
                    event.getToNumber()
            );
        }
    }

    /**
     * Processes recording information received from the provider.
     *
     * <p>
     * Recording persistence is intentionally isolated from the
     * Call lifecycle. A recording failure must not cause a
     * successfully completed call to become failed.
     * </p>
     *
     * @param call call entity
     * @param event normalized provider event
     */
    private CallRecordingResponse processRecording(
            Call call,
            NormalizedCallEventDto event) {

        if (event.getRecordingUrl() == null
                || event
                .getRecordingUrl()
                .isBlank()) {

            log.info(
                    "No recording URL available for call. "
                            + "callPublicId={}",
                    call.getPublicId()
            );

            return null;
        }

        call.setRecordingUrl(
                event.getRecordingUrl()
        );

        log.info(
                "Recording URL received. "
                        + "callPublicId={}, provider={}, "
                        + "recordingUrl={}, durationSeconds={}",
                call.getPublicId(),
                event.getProvider(),
                event.getRecordingUrl(),
                event.getRecordingDurationSeconds()
        );

        try {

            CallRecordingResponse recordingResponse =
                    callRecordingService.createFromWebhook(
                            call.getPublicId(),
                            event.getRecordingUrl(),
                            event.getRecordingDurationSeconds(),
                            event.getProvider()
                    );

            if (recordingResponse != null
                    && recordingResponse.getPublicId() != null
                    && !recordingResponse
                    .getPublicId()
                    .isBlank()) {

                try {

                    transcriptService.finalizeCallTranscript(
                            call.getPublicId(),
                            recordingResponse.getPublicId()
                    );

                    log.info(
                            "Complete call transcript updated with "
                                    + "recording after recording callback. "
                                    + "callPublicId={}, recordingPublicId={}",
                            call.getPublicId(),
                            recordingResponse.getPublicId()
                    );

                } catch (Exception exception) {

                    log.error(
                            "Unable to associate recording with complete "
                                    + "call transcript. "
                                    + "callPublicId={}, recordingPublicId={}, reason={}",
                            call.getPublicId(),
                            recordingResponse.getPublicId(),
                            exception.getMessage(),
                            exception
                    );
                }
            }

//            if (recordingResponse != null
//                    && recordingResponse.getPublicId() != null
//                    && !recordingResponse
//                    .getPublicId()
//                    .isBlank()) {
//
//                transcriptService.finalizeCallTranscript(
//                        call.getPublicId(),
//                        recordingResponse.getPublicId()
//                );
//
//                log.info(
//                        "Complete call transcript finalized after "
//                                + "recording persistence. "
//                                + "callPublicId={}, recordingPublicId={}",
//                        call.getPublicId(),
//                        recordingResponse.getPublicId()
//                );
//            }

            log.info(
                    "CallRecording processed successfully. "
                            + "callPublicId={}, recordingUrl={}",
                    call.getPublicId(),
                    event.getRecordingUrl()
            );

            return recordingResponse;

        } catch (Exception exception) {

            log.error(
                    "Unable to create CallRecording from "
                            + "telephony webhook. "
                            + "callPublicId={}, recordingUrl={}, "
                            + "reason={}",
                    call.getPublicId(),
                    event.getRecordingUrl(),
                    exception.getMessage(),
                    exception
            );

            return null;
        }
    }

    /**
     * Marks a Call as failed.
     *
     * @param call call entity
     * @param reason failure reason
     */
    @Override
    public void markFailed(
            Call call,
            String reason) {

        if (call == null) {

            return;
        }

        call.setStatus(
                TelephonyConstants
                        .EVENT_CALL_FAILED
        );

        call.setFailureReason(
                truncate(
                        reason,
                        500
                )
        );

        LocalDateTime endedAt =
                LocalDateTime.now();

        call.setEndedAt(
                endedAt
        );

        updateDuration(
                call,
                endedAt
        );

        log.warn(
                "Call marked as failed. "
                        + "callPublicId={}, reason={}",
                call.getPublicId(),
                reason
        );
    }

    /**
     * Marks a Call with a terminal provider event.
     *
     * @param call call entity
     * @param status normalized terminal status
     */
    private void markTerminalStatus(
            Call call,
            String status) {

        call.setStatus(
                status
        );

        LocalDateTime endedAt =
                LocalDateTime.now();

        call.setEndedAt(
                endedAt
        );

        updateDuration(
                call,
                endedAt
        );

        log.info(
                "Call marked with terminal status. "
                        + "callPublicId={}, status={}, endedAt={}",
                call.getPublicId(),
                status,
                endedAt
        );
    }

    /**
     * Updates duration using Call start and end timestamps.
     *
     * @param call call entity
     * @param endedAt call end timestamp
     */
    /**
     * Persists call duration from the best available call timestamps.
     *
     * Answer time is preferred because it represents the connected
     * conversation duration. Started time is the fallback for existing
     * flows that do not provide a separate answer timestamp.
     *
     * @param call call entity
     * @param endedAt call end timestamp
     */
    /**
     * Calculates duration from the available call timestamps.
     *
     * @param call call entity
     * @param endedAt call end timestamp
     */
    private void updateDuration(
            Call call,
            LocalDateTime endedAt) {

        updateDuration(call, endedAt, null);
    }

    /**
     * Persists provider-reported duration when available.
     * Otherwise, calculates duration from the call timestamps.
     *
     * @param call call entity
     * @param endedAt call end timestamp
     * @param providerDurationSeconds duration reported by provider
     */

    private void updateDuration(
            Call call,
            LocalDateTime endedAt,
            Integer providerDurationSeconds) {

        if (call == null || endedAt == null) {
            return;
        }

        // Use the provider duration only when it is positive.
        if (providerDurationSeconds != null
                && providerDurationSeconds > 0) {
            call.setDurationSeconds(providerDurationSeconds);
            return;
        }

        // Otherwise, calculate duration from the connected time.
        LocalDateTime durationStart =
                call.getAnsweredAt() != null
                        ? call.getAnsweredAt()
                        : call.getStartedAt();

        if (durationStart == null) {
            log.warn(
                    "Cannot calculate call duration: start timestamp is missing. "
                            + "callPublicId={}",
                    call.getPublicId()
            );
            return;
        }

        long durationSeconds = Duration.between(
                durationStart,
                endedAt
        ).getSeconds();

        if (durationSeconds >= 0
                && durationSeconds <= Integer.MAX_VALUE) {
            call.setDurationSeconds((int) durationSeconds);
        }
    }


    /**
     * Converts provider timestamp to LocalDateTime.
     *
     * @param timestamp provider timestamp
     * @return local date time in UTC
     */
    private LocalDateTime toLocalDateTime(
            Instant timestamp) {

        if (timestamp == null) {

            return LocalDateTime.now();
        }

        return LocalDateTime.ofInstant(
                timestamp,
                ZoneOffset.UTC
        );
    }

    /**
     * Limits a string to the requested maximum length.
     *
     * @param value value
     * @param maxLength maximum length
     * @return truncated value
     */
    private String truncate(
            String value,
            int maxLength) {

        if (value == null) {

            return null;
        }

        if (value.length() <= maxLength) {

            return value;
        }

        return value.substring(
                0,
                maxLength
        );
    }
}