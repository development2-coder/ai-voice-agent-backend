package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.telephony.dto.request.HangupCallRequestDto;
import com.infinitio.aivoiceplatform.telephony.dto.request.PlaceOutboundCallRequestDto;
import com.infinitio.aivoiceplatform.telephony.dto.request.ProvisionNumberRequestDto;
import com.infinitio.aivoiceplatform.telephony.dto.request.TransferCallRequestDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.NormalizedCallEventDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.NumberResponseDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.ProviderCallResponseDto;
import com.infinitio.aivoiceplatform.telephony.provider.TelephonyProvider;
import com.infinitio.aivoiceplatform.telephony.provider.TelephonyProviderRegistry;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyCallEventService;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyCallStateService;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyService;
import com.infinitio.aivoiceplatform.aidialer.service.DialerCallWebhookService;
import com.infinitio.aivoiceplatform.telephony.dto.request.NumberSearchRequestDto;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.infinitio.aivoiceplatform.callrecording.service.CallRecordingRecoveryService;
import com.infinitio.aivoiceplatform.telephony.constants.TelephonyConstants;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import com.infinitio.aivoiceplatform.callsession.repository.CallSessionRepository;
import com.infinitio.aivoiceplatform.callsession.service.CallSessionUpdateService;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
/**
 * Provider-independent telephony orchestration service.
 *
 * <p>
 * Provider-specific behavior remains inside the
 * TelephonyProvider implementation.
 * </p>
 *
 * <p>
 * Call state management, event persistence and AI Dialer
 * synchronization are delegated to dedicated services.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TelephonyServiceImpl
        implements TelephonyService {

    private static final Integer NOT_DELETED = 0;

    private static final String CALL_NOT_FOUND =
            "Call not found.";

    private final TelephonyProviderRegistry
            telephonyProviderRegistry;

    private final CallRepository
            callRepository;

    private final CallSessionRepository
            callSessionRepository;

    private final CallSessionUpdateService
            callSessionUpdateService;

    private final TelephonyCallStateService
            telephonyCallStateService;

    private final TelephonyCallEventService
            telephonyCallEventService;

    private final DialerCallWebhookService
            dialerCallWebhookService;

    private final CallRecordingRecoveryService callRecordingRecoveryService;

    private final ScheduledExecutorService telephonyHangupScheduler;

    /*
     * Prevent duplicate retry chains for the same provider call.
     */
    private final Set<String> hangupRetriesInProgress =
            ConcurrentHashMap.newKeySet();

    private static final int MAX_HANGUP_ATTEMPTS = 4;

    /*
     * Delays before attempts 2, 3 and 4.
     */
    private static final long[] HANGUP_RETRY_DELAYS_SECONDS = {
            2, 5, 10
    };

    @Override
    public NumberResponseDto provisionNumber(
            String providerCode,
            ProvisionNumberRequestDto request) {

        log.info(
                "Provisioning telephony number. provider={}",
                providerCode
        );

        TelephonyProvider provider =
                getProvider(
                        providerCode
                );

        return provider.provisionNumber(
                request
        );
    }

    /**
     * Places an outbound call.
     *
     * <p>
     * The Call record is initialized and persisted before
     * the external provider call. Provider-specific response
     * information is persisted afterwards.
     * </p>
     */
    @Override
    public ProviderCallResponseDto placeOutboundCall(
            String providerCode,
            PlaceOutboundCallRequestDto request) {

        validateOutboundRequest(
                request
        );

        log.info(
                "Placing outbound call. "
                        + "provider={}, callPublicId={}",
                providerCode,
                request.getCallPublicId()
        );

        Call call =
                getCall(
                        request.getCallPublicId()
                );

        TelephonyProvider provider =
                getProvider(
                        providerCode
                );

        telephonyCallStateService
                .initializeOutboundCall(
                        call,
                        providerCode,
                        request.getFromNumber(),
                        request.getToNumber()
                );

//        callRepository.save(
//                call
//        );

        /*
         * Synchronize CallSession when the provider confirms
         * a terminal call status.
         *
         * This ensures that webhook-driven call completion
         * also terminates the associated CallSession.
         */
//        synchronizeCallSessionTerminalStatus(call);

        try {

            ProviderCallResponseDto response =
                    provider.placeOutboundCall(
                            request
                    );

            if (response == null) {

                telephonyCallStateService
                        .markFailed(
                                call,
                                "Provider returned an empty response."
                        );

                callRepository.save(
                        call
                );

                throw new IllegalStateException(
                        "Provider returned an empty response."
                );
            }

            telephonyCallStateService
                    .updateFromProviderResponse(
                            call,
                            response
                    );

            callRepository.save(
                    call
            );

            log.info(
                    "Outbound call persisted successfully. "
                            + "callPublicId={}, providerCallId={}",
                    call.getPublicId(),
                    call.getProviderCallId()
            );

            return response;

        } catch (Exception exception) {

            log.error(
                    "Outbound call failed. "
                            + "callPublicId={}, provider={}",
                    request.getCallPublicId(),
                    providerCode,
                    exception
            );

            telephonyCallStateService
                    .markFailed(
                            call,
                            exception.getMessage()
                    );

            callRepository.save(
                    call
            );

            throw exception;
        }
    }

    /**
     * Processes a provider webhook.
     */
    @Override
    public NormalizedCallEventDto processInboundCall(
            String providerCode,
            String webhookPayload) {

        log.info(
                "Processing telephony webhook. provider={}",
                providerCode
        );

        TelephonyProvider provider =
                getProvider(
                        providerCode
                );

        NormalizedCallEventDto event =
                provider.normalizeCallEvent(
                        webhookPayload
                );

        if (event == null) {

            log.warn(
                    "Provider returned an empty normalized event. "
                            + "provider={}",
                    providerCode
            );

            return null;
        }

        if (event.getProviderCallId() == null
                || event
                .getProviderCallId()
                .isBlank()) {

            log.warn(
                    "Webhook does not contain a provider call ID. "
                            + "provider={}",
                    providerCode
            );

            return event;
        }

        Call call =
                callRepository
                        .findByProviderCallId(
                                event.getProviderCallId()
                        )
                        .orElse(null);

        if (call == null) {

            log.warn(
                    "Call not found for providerCallId={}",
                    event.getProviderCallId()
            );

            return event;
        }

        /*
         * 1. Update master Call.
         */
        telephonyCallStateService
                .updateFromWebhookEvent(
                        call,
                        event
                );

        callRepository.save(call);

        /*
         * Synchronize CallSession if the provider webhook
         * confirms a terminal call status.
         */
        synchronizeCallSessionTerminalStatus(call);

        /*
         * 2. Persist normalized provider event.
         */
        telephonyCallEventService.save(
                call,
                event
        );

        /*
         * 3. Synchronize AI Dialer when this Call belongs
         * to a DialerCall.
         *
         * This is intentionally after the Call has been
         * updated and the event has been normalized.
         */
        dialerCallWebhookService.synchronize(
                event
        );

        log.info(
                "Telephony call processed successfully. "
                        + "callPublicId={}, providerCallId={}, event={}",
                call.getPublicId(),
                call.getProviderCallId(),
                event.getEvent()
        );

        return event;
    }

    @Override
    public void transferCall(
            String providerCode,
            TransferCallRequestDto request) {

        log.info(
                "Transferring call. provider={}",
                providerCode
        );

        TelephonyProvider provider =
                getProvider(
                        providerCode
                );

        provider.transferCall(
                request
        );
    }

    @Override
    public void hangupCall(
            String providerCode,
            HangupCallRequestDto request) {

        if (providerCode == null || providerCode.isBlank()) {
            throw new IllegalArgumentException(
                    "Telephony provider code is required."
            );
        }

        if (request == null
                || request.getProviderCallId() == null
                || request.getProviderCallId().isBlank()) {

            throw new IllegalArgumentException(
                    "Provider call ID is required to hang up a call."
            );
        }

        String providerCallId = request.getProviderCallId();

        TelephonyProvider provider = getProvider(providerCode);

        log.info(
                "Call hangup requested. provider={}, providerCallId={}",
                providerCode,
                providerCallId
        );

        String retryKey = providerCode.trim().toLowerCase(Locale.ROOT)
                + ":" + providerCallId;

        if (!hangupRetriesInProgress.add(retryKey)) {

            log.info(
                    "Hangup already in progress; duplicate request ignored. "
                            + "provider={}, providerCallId={}",
                    providerCode,
                    providerCallId
            );

            return;
        }

        try {

            provider.hangupCall(request);

            log.info(
                    "Provider accepted hangup request. "
                            + "provider={}, providerCallId={}",
                    providerCode,
                    providerCallId
            );

            /*
             * A successful HTTP response is not proof that the
             * call has actually disconnected.
             */
            if (reconcileTerminalCallStatus(provider, providerCallId)) {

                hangupRetriesInProgress.remove(retryKey);

            } else {

                scheduleHangupRetryTask(
                        retryKey,
                        providerCode,
                        request,
                        2
                );
            }

        } catch (RuntimeException hangupException) {

            log.warn(
                    "Provider hangup attempt failed. Checking provider status "
                            + "before scheduling retry. provider={}, providerCallId={}",
                    providerCode,
                    providerCallId,
                    hangupException
            );

            if (reconcileTerminalCallStatus(provider, providerCallId)) {

                hangupRetriesInProgress.remove(retryKey);

                log.info(
                        "Provider confirms call is already terminal. "
                                + "provider={}, providerCallId={}",
                        providerCode,
                        providerCallId
                );

            } else {

                scheduleHangupRetryTask(
                        retryKey,
                        providerCode,
                        request,
                        2
                );
            }
        }



        /*
         * Preserve your existing Exotel recording-recovery behaviour.
         */
        if (TelephonyConstants.PROVIDER_EXOTEL
                .equalsIgnoreCase(providerCode)) {

            Call call = callRepository
                    .findByProviderCallId(providerCallId)
                    .orElse(null);

            if (call != null) {

                try {

                    callRecordingRecoveryService.recoverRecording(
                            call.getPublicId(),
                            providerCallId
                    );

                } catch (RuntimeException recoveryException) {

                    log.warn(
                            "Recording recovery request failed after hangup. "
                                    + "callPublicId={}, providerCallId={}",
                            call.getPublicId(),
                            providerCallId,
                            recoveryException
                    );
                }

            } else {

                log.warn(
                        "Cannot request recording recovery because the call "
                                + "was not found. providerCallId={}",
                        providerCallId
                );
            }
        }
    }

    private void scheduleHangupRetryTask(
            String retryKey,
            String providerCode,
            HangupCallRequestDto request,
            int attemptNumber) {

        if (attemptNumber > MAX_HANGUP_ATTEMPTS) {

            hangupRetriesInProgress.remove(retryKey);

            log.error(
                    "Provider hangup remains unconfirmed after all attempts. "
                            + "provider={}, providerCallId={}, attempts={}",
                    providerCode,
                    request.getProviderCallId(),
                    MAX_HANGUP_ATTEMPTS
            );

            return;
        }

        long delaySeconds =
                HANGUP_RETRY_DELAYS_SECONDS[attemptNumber - 2];

        try {

            telephonyHangupScheduler.schedule(() -> {

                String providerCallId = request.getProviderCallId();

                TelephonyProvider provider = getProvider(providerCode);

                try {

                    log.warn(
                            "Executing provider hangup retry. "
                                    + "provider={}, providerCallId={}, attempt={}/{}",
                            providerCode,
                            providerCallId,
                            attemptNumber,
                            MAX_HANGUP_ATTEMPTS
                    );

                    provider.hangupCall(request);

                    log.info(
                            "Provider accepted hangup retry. "
                                    + "provider={}, providerCallId={}, attempt={}",
                            providerCode,
                            providerCallId,
                            attemptNumber
                    );

                    if (reconcileTerminalCallStatus(
                            provider,
                            providerCallId
                    )) {

                        hangupRetriesInProgress.remove(retryKey);

                    } else if (attemptNumber >= MAX_HANGUP_ATTEMPTS) {

                        hangupRetriesInProgress.remove(retryKey);

                        log.error(
                                "Hangup accepted but terminal status was not "
                                        + "confirmed within retry limit. "
                                        + "provider={}, providerCallId={}",
                                providerCode,
                                providerCallId
                        );

                    } else {

                        scheduleHangupRetryTask(
                                retryKey,
                                providerCode,
                                request,
                                attemptNumber + 1
                        );
                    }

                } catch (RuntimeException retryException) {

                    log.warn(
                            "Provider hangup retry failed. "
                                    + "provider={}, providerCallId={}, attempt={}/{}",
                            providerCode,
                            providerCallId,
                            attemptNumber,
                            MAX_HANGUP_ATTEMPTS,
                            retryException
                    );

                    if (reconcileTerminalCallStatus(
                            provider,
                            providerCallId
                    )) {

                        hangupRetriesInProgress.remove(retryKey);

                        log.info(
                                "Provider confirms call terminal after failed retry. "
                                        + "provider={}, providerCallId={}",
                                providerCode,
                                providerCallId
                        );

                    } else if (attemptNumber >= MAX_HANGUP_ATTEMPTS) {

                        hangupRetriesInProgress.remove(retryKey);

                        log.error(
                                "Hangup could not be confirmed after retry limit. "
                                        + "provider={}, providerCallId={}",
                                providerCode,
                                providerCallId
                        );

                    } else {

                        scheduleHangupRetryTask(
                                retryKey,
                                providerCode,
                                request,
                                attemptNumber + 1
                        );
                    }
                }

            }, delaySeconds, TimeUnit.SECONDS);

        } catch (RuntimeException schedulingException) {

            hangupRetriesInProgress.remove(retryKey);

            log.error(
                    "Unable to schedule provider hangup retry. "
                            + "provider={}, providerCallId={}",
                    providerCode,
                    request.getProviderCallId(),
                    schedulingException
            );
        }
    }

    /**
     * Retrieves provider call details and applies the normalized event
     * only when the provider confirms a terminal status.
     *
     * @param provider configured telephony provider
     * @param providerCallId provider-specific call identifier
     * @return true when a terminal status was confirmed and persisted
     */
    private boolean reconcileTerminalCallStatus(
            TelephonyProvider provider,
            String providerCallId) {

        try {
            NormalizedCallEventDto event =
                    provider.getCallDetails(providerCallId);

            if (event == null
                    || event.getEvent() == null
                    || event.getEvent().isBlank()) {

                log.warn(
                        "Provider status reconciliation returned no usable "
                                + "event. providerCallId={}",
                        providerCallId
                );

                return false;
            }

            String eventName = event.getEvent().trim();

            boolean terminal = switch (
                    eventName.toUpperCase(java.util.Locale.ROOT)) {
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

            if (!terminal) {
                log.info(
                        "Provider call is not yet confirmed terminal. "
                                + "providerCallId={}, event={}",
                        providerCallId,
                        eventName
                );
                return false;
            }

            /*
             * Route through the normal event-processing method so call
             * state, event history and AI Dialer synchronization stay
             * consistent with webhook-driven updates.
             */
            if (event.getPayload() != null) {
                processInboundCall(
                        provider.getProviderCode(),
                        event.getPayload()
                );
            } else {
                processNormalizedEvent(
                        provider.getProviderCode(),
                        event
                );
            }

            Call updatedCall = callRepository
                    .findByProviderCallId(providerCallId)
                    .orElse(null);

            return updatedCall != null
                    && isTerminalCallStatus(updatedCall.getStatus());

        } catch (RuntimeException exception) {
            log.warn(
                    "Unable to reconcile provider call status. "
                            + "providerCallId={}",
                    providerCallId,
                    exception
            );
            return false;
        }
    }

    /**
     * Applies a normalized provider event to the application call.
     *
     * @param providerCode telephony provider code
     * @param event normalized provider event
     * @return processed normalized event
     */
    private NormalizedCallEventDto processNormalizedEvent(
            String providerCode,
            NormalizedCallEventDto event) {

        if (event == null) {
            log.warn(
                    "Provider returned an empty normalized event. provider={}",
                    providerCode
            );
            return null;
        }

        String providerCallId = event.getProviderCallId();

        if (providerCallId == null || providerCallId.isBlank()) {
            log.warn(
                    "Normalized event has no provider call ID. provider={}",
                    providerCode
            );
            return event;
        }

        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElse(null);

        if (call == null) {
            log.warn(
                    "Call not found for providerCallId={}",
                    providerCallId
            );
            return event;
        }

        telephonyCallStateService.updateFromWebhookEvent(call, event);
        callRepository.save(call);

        /*
         * Reconciliation can also discover a terminal provider
         * status. Keep CallSession synchronized with Call.
         */
        synchronizeCallSessionTerminalStatus(call);

        telephonyCallEventService.save(call, event);
        dialerCallWebhookService.synchronize(event);

        log.info(
                "Telephony call processed. callPublicId={}, "
                        + "providerCallId={}, event={}",
                call.getPublicId(),
                providerCallId,
                event.getEvent()
        );

        return event;
    }

    @Override
    public NormalizedCallEventDto reconcileCallStatus(
            String providerCode,
            String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider call ID is required for reconciliation."
            );
        }

        TelephonyProvider provider = getProvider(providerCode);

        NormalizedCallEventDto event =
                provider.getCallDetails(providerCallId);

        if (event == null) {
            log.warn(
                    "Provider returned no call details. "
                            + "provider={}, providerCallId={}",
                    providerCode,
                    providerCallId
            );
            return null;
        }

        if (event.getProviderCallId() == null
                || !providerCallId.equals(event.getProviderCallId())) {
            log.error(
                    "Provider call details ID mismatch. "
                            + "requestedCallId={}, returnedCallId={}",
                    providerCallId,
                    event.getProviderCallId()
            );
            return null;
        }

        return processNormalizedEvent(providerCode, event);
    }

    /**
     * Synchronizes the associated CallSession when the master
     * Call reaches a terminal status.
     *
     * This operation is idempotent because endCallSession()
     * already protects against duplicate termination.
     *
     * @param call updated master Call
     */
    private void synchronizeCallSessionTerminalStatus(Call call) {

        if (call == null
                || call.getPublicId() == null
                || !isTerminalCallStatus(call.getStatus())) {

            return;
        }

        String callPublicId = call.getPublicId();

        boolean sessionExists =
                callSessionRepository.existsByCallId(callPublicId);

        if (!sessionExists) {

            log.debug(
                    "No CallSession exists for terminal Call. "
                            + "callPublicId={}, status={}",
                    callPublicId,
                    call.getStatus()
            );

            return;
        }

        callSessionUpdateService.endCallSession(
                callPublicId
        );

        log.info(
                "CallSession synchronized with terminal Call status. "
                        + "callPublicId={}, callStatus={}",
                callPublicId,
                call.getStatus()
        );
    }

    /**
     * Checks whether a stored call status is terminal.
     *
     * @param status stored call status
     * @return true when terminal
     */
    private boolean isTerminalCallStatus(String status) {
        if (status == null) {
            return false;
        }

        return switch (status.trim().toUpperCase(java.util.Locale.ROOT)) {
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
     * Resolves a telephony provider from the registry.
     */
    private TelephonyProvider getProvider(
            String providerCode) {

        return telephonyProviderRegistry
                .getProvider(
                        providerCode
                );
    }

    /**
     * Resolves an existing Call.
     */
    private Call getCall(
            String callPublicId) {

        if (callPublicId == null
                || callPublicId.isBlank()) {

            throw new IllegalArgumentException(
                    CALL_NOT_FOUND
            );
        }

        return callRepository
                .findByPublicIdAndIsDeleted(
                        callPublicId,
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                CALL_NOT_FOUND
                        )
                );
    }

    /**
     * Validates outbound call input before accessing
     * the database.
     */
    private void validateOutboundRequest(
            PlaceOutboundCallRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Outbound call request is required."
            );
        }

        if (request.getCallPublicId() == null
                || request
                .getCallPublicId()
                .isBlank()) {

            throw new IllegalArgumentException(
                    "Call public ID is required."
            );
        }

        if (request.getFromNumber() == null
                || request
                .getFromNumber()
                .isBlank()) {

            throw new IllegalArgumentException(
                    "From number is required."
            );
        }

        if (request.getToNumber() == null
                || request
                .getToNumber()
                .isBlank()) {

            throw new IllegalArgumentException(
                    "To number is required."
            );
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<NumberResponseDto> getOwnedNumbers(
            String providerCode) {

        log.info(
                "Fetching provider-owned phone numbers. provider={}",
                providerCode
        );

        TelephonyProvider provider =
                getProvider(providerCode);

        return provider.getOwnedNumbers();
    }

    @Override
    @Transactional(readOnly = true)
    public List<NumberResponseDto> getAvailableNumbers(
            String providerCode,
            NumberSearchRequestDto request) {

        log.info(
                "Fetching available phone numbers. provider={}, "
                        + "countryCode={}, region={}, numberType={}",
                providerCode,
                request != null ? request.getCountryCode() : null,
                request != null ? request.getRegion() : null,
                request != null ? request.getNumberType() : null
        );

        TelephonyProvider provider =
                getProvider(providerCode);

        return provider.getAvailableNumbers(request);
    }
}