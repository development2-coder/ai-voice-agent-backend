package com.infinitio.aivoiceplatform.callrecording.service.impl;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.infinitio.aivoiceplatform.callrecording.entity.CallRecording;
import com.infinitio.aivoiceplatform.callrecording.repository.CallRecordingRepository;
import com.infinitio.aivoiceplatform.callrecording.service.CallRecordingStorageService;
import com.infinitio.aivoiceplatform.runtimepersistence.RuntimePersistenceService;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionRequest;
import com.infinitio.aivoiceplatform.stt.dto.runtime.SttTranscriptionResponse;
import com.infinitio.aivoiceplatform.stt.service.SttRuntimeService;
import com.infinitio.aivoiceplatform.transcript.dto.response.TranscriptResponse;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.callrecording.dto.response.CallRecordingResponse;
import com.infinitio.aivoiceplatform.callrecording.service.CallRecordingRecoveryService;
import com.infinitio.aivoiceplatform.callrecording.service.CallRecordingService;
import com.infinitio.aivoiceplatform.telephony.dto.response.NormalizedCallEventDto;
import com.infinitio.aivoiceplatform.telephony.provider.TelephonyProvider;
import com.infinitio.aivoiceplatform.transcript.service.TranscriptService;
import java.time.LocalDateTime;
import com.infinitio.aivoiceplatform.telephony.constants.TelephonyConstants;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Default implementation for recovering call recordings
 * from the telephony provider when the normal callback
 * is not received.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CallRecordingRecoveryServiceImpl
        implements CallRecordingRecoveryService {

    /**
     * Initial delay before querying the provider.
     */
    private static final long INITIAL_DELAY_SECONDS = 10L;

    /**
     * Maximum number of recovery attempts.
     */
    private static final int MAX_ATTEMPTS = 10;

    /**
     * Delay between subsequent recovery attempts.
     */
    private static final long RETRY_DELAY_SECONDS = 30L;

    private final TelephonyProvider telephonyProvider;

    private final CallRecordingService callRecordingService;

    private final TranscriptService transcriptService;

    private final ScheduledExecutorService
            scheduledExecutorService =
            Executors.newScheduledThreadPool(2);

    private final CallRepository callRepository;

    private final CallRecordingRepository callRecordingRepository;

    private final CallRecordingStorageService callRecordingStorageService;

    private final SttRuntimeService sttRuntimeService;

    private final RuntimePersistenceService runtimePersistenceService;

    /**
     * Keeps track of recovery operations which are already
     * scheduled or running for a call.
     */
    private final Set<String> recoveryInProgress =
            ConcurrentHashMap.newKeySet();

    /**
     * Schedules recording recovery.
     *
     * @param callPublicId platform call public identifier
     * @param providerCallId provider call identifier
     */
    @Override
    public void recoverRecording(
            String callPublicId,
            String providerCallId) {

        /*
         * Validate call public ID before creating recovery key.
         */
        if (callPublicId == null
                || callPublicId.isBlank()) {

            log.warn(
                    "Recording recovery skipped because "
                            + "callPublicId is missing."
            );

            return;
        }

        /*
         * Validate provider call ID.
         */
        if (providerCallId == null
                || providerCallId.isBlank()) {

            log.warn(
                    "Recording recovery skipped because "
                            + "providerCallId is missing. "
                            + "callPublicId={}",
                    callPublicId
            );

            return;
        }

        /*
         * Create a unique key for this recovery operation.
         */
        String recoveryKey =
                callPublicId + ":" + providerCallId;

        /*
         * Prevent duplicate recovery scheduling for the same call.
         *
         * This is important because recovery can be triggered
         * from more than one WebSocket lifecycle event.
         */
        if (!recoveryInProgress.add(recoveryKey)) {

            log.info(
                    "Recording recovery already scheduled. "
                            + "callPublicId={}, providerCallId={}",
                    callPublicId,
                    providerCallId
            );

            return;
        }

        log.info(
                "Scheduling Exotel recording recovery. "
                        + "callPublicId={}, providerCallId={}, "
                        + "initialDelaySeconds={}",
                callPublicId,
                providerCallId,
                INITIAL_DELAY_SECONDS
        );

        try {

            scheduledExecutorService.schedule(
                    () -> executeRecovery(
                            callPublicId,
                            providerCallId,
                            1,
                            recoveryKey
                    ),
                    INITIAL_DELAY_SECONDS,
                    TimeUnit.SECONDS
            );

        } catch (Exception exception) {

            /*
             * If scheduling itself fails, remove the key so that
             * another recovery attempt can be scheduled later.
             */
            recoveryInProgress.remove(
                    recoveryKey
            );

            log.error(
                    "Unable to schedule Exotel recording recovery. "
                            + "callPublicId={}, providerCallId={}",
                    callPublicId,
                    providerCallId,
                    exception
            );
        }
    }

    /**
     * Executes one recording recovery attempt.
     *
     * @param callPublicId platform call public identifier
     * @param providerCallId provider call identifier
     * @param attempt current attempt number
     * @param recoveryKey unique recovery key
     */
    private void executeRecovery(
            String callPublicId,
            String providerCallId,
            int attempt,
            String recoveryKey) {

        try {

            log.info(
                    "Starting call recording recovery. "
                            + "callPublicId={}, providerCallId={}, "
                            + "attempt={}/{}",
                    callPublicId,
                    providerCallId,
                    attempt,
                    MAX_ATTEMPTS
            );

            NormalizedCallEventDto callDetails =
                    telephonyProvider.getCallDetails(
                            providerCallId
                    );

            if (callDetails == null) {

                log.warn(
                        "Provider returned no call details. "
                                + "callPublicId={}, providerCallId={}, "
                                + "attempt={}",
                        callPublicId,
                        providerCallId,
                        attempt
                );

                scheduleRetryIfRequired(
                        callPublicId,
                        providerCallId,
                        attempt,
                        recoveryKey
                );

                return;
            }

            updateCallStatusFromRecovery(
                    callPublicId,
                    callDetails
            );

            String recordingUrl =
                    callDetails.getRecordingUrl();

            if (recordingUrl == null
                    || recordingUrl.isBlank()) {

                log.warn(
                        "Recording URL is not available yet. "
                                + "callPublicId={}, providerCallId={}, "
                                + "status={}, attempt={}/{}",
                        callPublicId,
                        providerCallId,
                        callDetails.getEvent(),
                        attempt,
                        MAX_ATTEMPTS
                );

                scheduleRetryIfRequired(
                        callPublicId,
                        providerCallId,
                        attempt,
                        recoveryKey
                );

                return;
            }

            log.info(
                    "Recording URL found through Exotel Call Details API. "
                            + "callPublicId={}, providerCallId={}",
                    callPublicId,
                    providerCallId
            );

            /*
             * Existing recording creation flow.
             */
            CallRecordingResponse recording =
                    callRecordingService.createFromWebhook(
                            callPublicId,
                            recordingUrl,
                            callDetails.getRecordingDurationSeconds(),
                            callDetails.getProvider()
                    );

            String recordingPublicId =
                    recording != null
                            ? recording.getPublicId()
                            : null;

            /*
             * Update the Call entity with the recovered recording URL.
             *
             * This is required so the Calls API can return the
             * recording URL to the frontend after recovery.
             */
            Call call =
                    callRepository
                            .findByPublicId(callPublicId)
                            .orElse(null);

            if (call == null) {
                log.warn(
                        "Call not found while recovering recording and duration. "
                                + "callPublicId={}",
                        callPublicId
                );

                scheduleRetryIfRequired(
                        callPublicId,
                        providerCallId,
                        attempt,
                        recoveryKey
                );

                return;
            }

            Integer providerDuration =
                    callDetails.getCallDurationSeconds();

            if (providerDuration != null && providerDuration > 0) {

                // Prefer the duration supplied by the telephony provider.
                call.setDurationSeconds(providerDuration);

            } else {

                /*
                 * Provider duration is missing or zero.
                 * Calculate a fallback from persisted call timestamps.
                 */
                LocalDateTime startTime =
                        call.getAnsweredAt() != null
                                ? call.getAnsweredAt()
                                : call.getStartedAt();

                LocalDateTime endTime =
                        call.getEndedAt();

                if (startTime != null && endTime != null) {

                    long calculatedDuration =
                            Duration.between(startTime, endTime).getSeconds();

                    if (calculatedDuration >= 0
                            && calculatedDuration <= Integer.MAX_VALUE) {

                        call.setDurationSeconds((int) calculatedDuration);

                        log.info(
                                "Call duration calculated from timestamps. "
                                        + "callPublicId={}, startTime={}, endTime={}, "
                                        + "durationSeconds={}",
                                callPublicId,
                                startTime,
                                endTime,
                                calculatedDuration
                        );
                    }
                } else {
                    log.warn(
                            "Cannot calculate fallback call duration because "
                                    + "call timestamps are missing. "
                                    + "callPublicId={}, startedAt={}, answeredAt={}, endedAt={}",
                            callPublicId,
                            call.getStartedAt(),
                            call.getAnsweredAt(),
                            call.getEndedAt()
                    );
                }

                callRepository.save(call);

                log.info(
                        "Recovered call duration persisted. "
                                + "callPublicId={}, durationSeconds={}",
                        callPublicId,
                        call.getDurationSeconds()
                );
            }


//            else {
//
//                log.warn(
//                        "Call not found while updating recovered recording URL. "
//                                + "callPublicId={}",
//                        callPublicId
//                );
//            }

            log.info(
                    "Call recording recovered successfully. "
                            + "callPublicId={}, providerCallId={}, "
                            + "recordingPublicId={}",
                    callPublicId,
                    providerCallId,
                    recordingPublicId
            );

            /*
             * Existing transcript finalization flow.
             */
            finalizeTranscript(
                    callPublicId,
                    recordingPublicId
            );

            /*
             * Recovery completed successfully.
             * Remove the key so future recovery requests are allowed
             * if they are genuinely required.
             */
            recoveryInProgress.remove(
                    recoveryKey
            );

        } catch (Exception exception) {

            log.error(
                    "Call recording recovery failed. "
                            + "callPublicId={}, providerCallId={}, "
                            + "attempt={}/{}",
                    callPublicId,
                    providerCallId,
                    attempt,
                    MAX_ATTEMPTS,
                    exception
            );

            scheduleRetryIfRequired(
                    callPublicId,
                    providerCallId,
                    attempt,
                    recoveryKey
            );
        }
    }

    /**
     * Schedules another recovery attempt when the maximum
     * number of attempts has not been reached.
     *
     * @param callPublicId platform call public identifier
     * @param providerCallId provider call identifier
     * @param attempt current attempt number
     * @param recoveryKey unique recovery key
     */
    private void scheduleRetryIfRequired(
            String callPublicId,
            String providerCallId,
            int attempt,
            String recoveryKey) {

        if (attempt >= MAX_ATTEMPTS) {

            log.error(
                    "Call recording recovery exhausted all attempts. "
                            + "callPublicId={}, providerCallId={}, "
                            + "attempts={}",
                    callPublicId,
                    providerCallId,
                    MAX_ATTEMPTS
            );

            /*
             * Recovery is finished because no more retries
             * will be scheduled.
             */
            recoveryInProgress.remove(
                    recoveryKey
            );

            return;
        }

        int nextAttempt =
                attempt + 1;

        log.info(
                "Scheduling call recording recovery retry. "
                        + "callPublicId={}, providerCallId={}, "
                        + "nextAttempt={}, delaySeconds={}",
                callPublicId,
                providerCallId,
                nextAttempt,
                RETRY_DELAY_SECONDS
        );

        try {

            scheduledExecutorService.schedule(
                    () -> executeRecovery(
                            callPublicId,
                            providerCallId,
                            nextAttempt,
                            recoveryKey
                    ),
                    RETRY_DELAY_SECONDS,
                    TimeUnit.SECONDS
            );

        } catch (Exception exception) {

            /*
             * If retry scheduling fails, remove the recovery key
             * because there will be no further recovery execution.
             */
            recoveryInProgress.remove(
                    recoveryKey
            );

            log.error(
                    "Unable to schedule call recording recovery retry. "
                            + "callPublicId={}, providerCallId={}, "
                            + "nextAttempt={}",
                    callPublicId,
                    providerCallId,
                    nextAttempt,
                    exception
            );
        }
    }

    /**
     * Updates the platform Call state using the recovered
     * Exotel Call Details response.
     *
     * <p>
     * This is required when the normal Exotel terminal
     * status callback is not received and the WebSocket
     * closes abnormally.
     * </p>
     *
     * @param callPublicId platform call public identifier
     * @param callDetails recovered provider call details
     */
    private void updateCallFromRecoveredDetails(
            String callPublicId,
            NormalizedCallEventDto callDetails) {

        if (callDetails == null) {
            return;
        }

        if (!TelephonyConstants.EVENT_CALL_COMPLETED
                .equalsIgnoreCase(
                        callDetails.getEvent()
                )
                && !TelephonyConstants.EVENT_CALL_ENDED
                .equalsIgnoreCase(
                        callDetails.getEvent()
                )) {

            return;
        }

        Call call =
                callRepository
                        .findByPublicId(
                                callPublicId
                        )
                        .orElse(null);

        if (call == null) {

            log.warn(
                    "Call not found while updating recovered "
                            + "call status. callPublicId={}",
                    callPublicId
            );

            return;
        }

        call.setStatus(
                TelephonyConstants.EVENT_CALL_COMPLETED
        );

//        if (callDetails.getTimestamp() != null) {
//
//            call.setEndedAt(
//                    LocalDateTime.ofInstant(
//                            callDetails.getTimestamp(),
//                            java.time.ZoneId.systemDefault()
//                    )
//            );
//
//        } else if (call.getEndedAt() == null) {
//
//            call.setEndedAt(
//                    LocalDateTime.now()
//            );
//        }

        Instant endTimestamp = callDetails.getEndTimestamp() != null
                ? callDetails.getEndTimestamp()
                : callDetails.getTimestamp();

        if (endTimestamp != null) {

            call.setEndedAt(
                    LocalDateTime.ofInstant(
                            endTimestamp,
                            java.time.ZoneId.systemDefault()
                    )
            );

        } else if (call.getEndedAt() == null) {

            call.setEndedAt(LocalDateTime.now());
        }

        if (callDetails.getCallDurationSeconds() != null
                && callDetails.getCallDurationSeconds() >= 0) {

            call.setDurationSeconds(
                    callDetails.getCallDurationSeconds()
            );
        }

        callRepository.save(
                call
        );

        log.info(
                "Call status updated from recovered Exotel "
                        + "call details. callPublicId={}, status={}, "
                        + "endedAt={}, durationSeconds={}",
                callPublicId,
                call.getStatus(),
                call.getEndedAt(),
                call.getDurationSeconds()
        );
    }

    /**
     * Updates the platform Call entity using the status
     * recovered from Exotel Call Details API.
     *
     * @param callPublicId platform call public identifier
     * @param callDetails recovered Exotel call details
     */
    /**
     * Updates the Call entity using recovered Exotel call details.
     *
     * @param callPublicId platform call public identifier
     * @param callDetails recovered Exotel call details
     */
    private void updateCallStatusFromRecovery(
            String callPublicId,
            NormalizedCallEventDto callDetails) {

        if (callDetails == null
                || callDetails.getEvent() == null) {
            return;
        }

        String event = callDetails.getEvent()
                .trim()
                .toUpperCase(java.util.Locale.ROOT);

        boolean terminal = switch (event) {
            case "COMPLETED", "ENDED", "FAILED", "BUSY",
                 "NO_ANSWER", "CANCELLED", "CANCELED", "REJECTED" -> true;
            default -> false;
        };

        if (!terminal) {
            log.debug(
                    "Exotel recovery found a non-terminal call. "
                            + "callPublicId={}, event={}",
                    callPublicId,
                    event
            );
            return;
        }

        Call call = callRepository
                .findByPublicId(callPublicId)
                .orElse(null);

        if (call == null) {
            log.warn(
                    "Call not found while updating recovered status. "
                            + "callPublicId={}",
                    callPublicId
            );
            return;
        }

        // Do not overwrite an existing terminal state with a stale response.
        if (call.getEndedAt() != null
                && isTerminalStatusForRecovery(call.getStatus())
                && !call.getStatus().equalsIgnoreCase(event)
                && !"ENDED".equals(event)) {

            log.info(
                    "Call already has a terminal status. "
                            + "callPublicId={}, currentStatus={}, recoveredEvent={}",
                    callPublicId,
                    call.getStatus(),
                    event
            );
            return;
        }

        String finalStatus = "ENDED".equals(event)
                ? "COMPLETED"
                : event;

        call.setStatus(finalStatus);

        Instant endTimestamp = callDetails.getEndTimestamp() != null
                ? callDetails.getEndTimestamp()
                : callDetails.getTimestamp();

        if (endTimestamp != null) {
            call.setEndedAt(
                    LocalDateTime.ofInstant(
                            endTimestamp,
                            java.time.ZoneId.systemDefault()
                    )
            );
        } else if (call.getEndedAt() == null) {
            call.setEndedAt(LocalDateTime.now());
        }

        Integer actualDuration = callDetails.getCallDurationSeconds();

        if (actualDuration != null && actualDuration >= 0) {
            call.setDurationSeconds(actualDuration);
        } else {
            /*
             * Do not calculate duration from provider timestamps when
             * the provider's timestamp timezone has not been verified.
             * Preserve a valid duration already saved by the lifecycle
             * callback, if one exists.
             */
            if (call.getDurationSeconds() == null
                    || call.getDurationSeconds() < 0) {
                call.setDurationSeconds(0);
            }

            log.warn(
                    "Provider duration is unavailable; preserving existing " +
                            "duration rather than calculating from timestamps. " +
                            "callPublicId={}, existingDurationSeconds={}",
                    callPublicId,
                    call.getDurationSeconds()
            );
        }

        callRepository.save(call);

        log.info(
                "Call lifecycle recovered from Exotel. "
                        + "callPublicId={}, status={}, endedAt={}, "
                        + "durationSeconds={}",
                callPublicId,
                call.getStatus(),
                call.getEndedAt(),
                call.getDurationSeconds()
        );
    }

    /**
     * Finalizes the transcript after the recording has
     * been successfully recovered.
     *
     * If no conversation messages exist, generates a fallback
     * transcript from the recovered recording using batch STT.
     *
     * @param callPublicId platform call public identifier
     * @param recordingPublicId recovered recording public ID
     */
    private void finalizeTranscript(
            String callPublicId,
            String recordingPublicId) {

        // Step 1: Recover transcript from recording if required.
        recoverTranscriptFromRecording(
                callPublicId,
                recordingPublicId
        );

        try {

            // Step 2: Verify that messages now exist.
            boolean transcriptExists =
                    transcriptService.hasConversationMessages(
                            callPublicId
                    );

            if (!transcriptExists) {

                log.warn(
                        "Transcript finalization skipped because no "
                                + "conversation messages are available. "
                                + "callPublicId={}, recordingPublicId={}",
                        callPublicId,
                        recordingPublicId
                );

                return;
            }

            // Step 3: Finalize the transcript.
            TranscriptResponse response =
                    transcriptService.finalizeCallTranscript(
                            callPublicId,
                            recordingPublicId
                    );

            if (response == null) {

                log.warn(
                        "Transcript finalization returned no result. "
                                + "callPublicId={}, recordingPublicId={}",
                        callPublicId,
                        recordingPublicId
                );

                return;
            }

            log.info(
                    "Transcript finalized successfully after recording "
                            + "recovery. callPublicId={}, recordingPublicId={}",
                    callPublicId,
                    recordingPublicId
            );

        } catch (Exception exception) {

            log.error(
                    "Transcript finalization failed after recording recovery. "
                            + "callPublicId={}, recordingPublicId={}",
                    callPublicId,
                    recordingPublicId,
                    exception
            );
        }
    }

    private boolean isTerminalStatusForRecovery(String status) {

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

    /**
     * Shuts down the recovery scheduler when the application
     * is stopped.
     */
    @PreDestroy
    public void shutdown() {

        log.info(
                "Shutting down call recording recovery scheduler."
        );

        scheduledExecutorService.shutdown();

        try {

            if (!scheduledExecutorService.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {

                scheduledExecutorService.shutdownNow();
            }

        } catch (InterruptedException exception) {

            scheduledExecutorService.shutdownNow();

            Thread.currentThread().interrupt();

            log.warn(
                    "Interrupted while shutting down "
                            + "call recording recovery scheduler.",
                    exception
            );
        }
    }

    /**
     * Generates a fallback transcript from the recovered call recording
     * when neither the runtime transcript artifact nor legacy
     * conversation storage contains messages.
     *
     * @param callPublicId platform call public identifier
     * @param recordingPublicId recovered recording public identifier
     */
    private void recoverTranscriptFromRecording(
            String callPublicId,
            String recordingPublicId) {

        try {

            /*
             * Step 1: Check whether a transcript already exists.
             *
             * Do not transcribe the recording again if live STT
             * or legacy conversation storage already contains messages.
             */
            boolean transcriptExists =
                    transcriptService.hasConversationMessages(
                            callPublicId
                    );

            if (transcriptExists) {

                log.info(
                        "Recording transcription skipped because "
                                + "conversation messages already exist. "
                                + "callPublicId={}",
                        callPublicId
                );

                return;
            }

            /*
             * Step 2: Retrieve the recovered recording.
             */
            CallRecording recording =
                    callRecordingRepository
                            .findByPublicIdAndIsDeleted(
                                    recordingPublicId,
                                    0
                            )
                            .orElseThrow(() ->
                                    new IllegalStateException(
                                            "Recovered call recording not found: "
                                                    + recordingPublicId
                                    )
                            );

            /*
             * Step 3: Validate the recording file path.
             */
            if (recording.getFilePath() == null
                    || recording.getFilePath().isBlank()) {

                throw new IllegalStateException(
                        "Recording file path is not available."
                );
            }

            /*
             * Step 4: Load the locally stored recording.
             */
            Resource recordingResource =
                    callRecordingStorageService.load(
                            recording.getFilePath()
                    );

            if (recordingResource == null
                    || !recordingResource.exists()) {

                throw new IllegalStateException(
                        "Recovered recording file does not exist."
                );
            }

            /*
             * Step 5: Read the actual audio bytes.
             */
            byte[] audioBytes =
                    recordingResource.getContentAsByteArray();

            if (audioBytes == null || audioBytes.length == 0) {

                throw new IllegalStateException(
                        "Recovered recording contains no audio data."
                );
            }

            log.info(
                    "Starting recording-based STT recovery. "
                            + "callPublicId={}, recordingPublicId={}, "
                            + "fileName={}, audioSizeBytes={}",
                    callPublicId,
                    recordingPublicId,
                    recording.getFileName(),
                    audioBytes.length
            );

            /*
             * Step 6: Build the batch STT request.
             *
             * Provider and model are intentionally not set here.
             * SttRuntimeService resolves them from the call's
             * Agent Configuration.
             */
            SttTranscriptionRequest request =
                    SttTranscriptionRequest.builder()
                            .callId(callPublicId)
                            .audio(audioBytes)
                            .contentType("audio/mpeg")
                            .fileName(recording.getFileName())
                            .language("auto")
                            .finalTranscript(true)
                            .build();

            /*
             * Step 7: Perform batch transcription.
             *
             * IMPORTANT:
             * transcribe() already persists the STT interaction
             * and appends the USER transcript message through
             * RuntimePersistenceServiceImpl.saveStt().
             *
             * Do not manually save the transcript again.
             */
            SttTranscriptionResponse response =
                    sttRuntimeService.transcribe(request);

            if (response == null
                    || response.getTranscript() == null
                    || response.getTranscript().isBlank()) {

                log.warn(
                        "Recording-based STT returned an empty transcript. "
                                + "callPublicId={}, recordingPublicId={}",
                        callPublicId,
                        recordingPublicId
                );

                return;
            }

            log.info(
                    "Recording-based STT recovery completed. "
                            + "callPublicId={}, recordingPublicId={}, "
                            + "provider={}, language={}, transcriptLength={}",
                    callPublicId,
                    recordingPublicId,
                    response.getProvider(),
                    response.getLanguage(),
                    response.getTranscript().length()
            );

        } catch (IOException exception) {

            log.error(
                    "Unable to read recovered recording for STT. "
                            + "callPublicId={}, recordingPublicId={}",
                    callPublicId,
                    recordingPublicId,
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Recording-based transcript recovery failed. "
                            + "callPublicId={}, recordingPublicId={}",
                    callPublicId,
                    recordingPublicId,
                    exception
            );
        }
    }
}