
package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.telephony.dto.response.ExotelTransferResponseDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.SupervisorTransferAnnouncementDto;
import com.infinitio.aivoiceplatform.telephony.service.ExotelBridgeClient;
import com.infinitio.aivoiceplatform.telephony.service.ExotelBridgeService;
import com.infinitio.aivoiceplatform.telephony.service.ExotelTransferService;
import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.telephony.service.WarmTransferSessionService;
import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Orchestrates supervisor-first warm transfer using Exotel bridge operations.
 *
 * Flow:
 * 1. Create bridge.
 * 2. Dial supervisor separately.
 * 3. Play complaint announcement privately to supervisor.
 * 4. Add customer and supervisor to bridge.
 * 5. Remove AI leg.
 *
 * ExotelBridgeClient is responsible for the actual Exotel API calls.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExotelBridgeServiceImpl implements ExotelBridgeService {

    private final ExotelBridgeClient exotelBridgeClient;

    private final ExotelTransferService exotelTransferService;

    private final WarmTransferSessionService warmTransferSessionService;
    private final CallRepository callRepository;

    /**
     * Starts supervisor-first warm transfer.
     *
     * The customer must remain connected to the AI at this stage.
     */

    @Override
    public void startWarmTransfer(String providerCallId) {

        validateProviderCallId(providerCallId);

        if (!exotelTransferService.isTransferRequested(providerCallId)) {
            throw new IllegalStateException(
                    "No transfer request found for call: " + providerCallId
            );
        }

        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElseThrow(() -> new IllegalStateException(
                        "Call not found for providerCallId: " + providerCallId
                ));

        warmTransferSessionService.create(
                providerCallId,
                call.getCreatedBy()
        );

        String customerLegSid =
                exotelBridgeClient.getCustomerLegSid(providerCallId);

        if (customerLegSid == null || customerLegSid.isBlank()) {
            throw new IllegalStateException(
                    "Customer leg SID is not available for: " + providerCallId
            );
        }

        warmTransferSessionService.updateCustomerLeg(
                providerCallId,
                customerLegSid
        );

        String supervisorNumber =
                exotelTransferService.getWarmTransferSupervisorNumber(
                        providerCallId
                );

        if (supervisorNumber == null || supervisorNumber.isBlank()) {
            throw new IllegalStateException(
                    "Supervisor mobile number is not available."
            );
        }

        // Dial supervisor separately. Do not create the bridge yet.
        ExotelBridgeClient.SupervisorCallResult supervisorCall =
                exotelBridgeClient.dialSupervisor(
                        providerCallId,
                        supervisorNumber
                );

        if (supervisorCall == null
                || supervisorCall.legId() == null
                || supervisorCall.legId().isBlank()) {
            throw new IllegalStateException(
                    "Unable to initiate supervisor call."
            );
        }

        warmTransferSessionService.updateSupervisorLeg(
                providerCallId,
                supervisorCall.legId()
        );

        warmTransferSessionService.updateStatus(
                providerCallId,
                "WAITING_FOR_SUPERVISOR"
        );

        log.info(
                "Supervisor call initiated. providerCallId={}, customerLegSid={}, supervisorLegSid={}",
                providerCallId,
                customerLegSid,
                supervisorCall.legId()
        );
    }


    /**
     * Called when Exotel confirms that the supervisor answered.
     */
    @Override
    public void handleSupervisorAnswered(
            String providerCallId,
            String supervisorLegSid) {

        validateProviderCallId(providerCallId);

        if (supervisorLegSid == null || supervisorLegSid.isBlank()) {
            throw new IllegalArgumentException(
                    "Supervisor leg SID is required."
            );
        }

        warmTransferSessionService.updateSupervisorLeg(
                providerCallId,
                supervisorLegSid
        );

        warmTransferSessionService.updateStatus(
                providerCallId,
                "SUPERVISOR_ANSWERED"
        );

        log.info(
                "Supervisor answered. providerCallId={}, supervisorLegSid={}",
                providerCallId,
                supervisorLegSid
        );

        // 1. Fetch complaint details from the existing service.
        SupervisorTransferAnnouncementDto announcement =
                exotelTransferService.getSupervisorAnnouncement(
                        providerCallId
                );

        if (announcement == null
                || announcement.getAnnouncementText() == null
                || announcement.getAnnouncementText().isBlank()) {

            throw new IllegalStateException(
                    "Supervisor announcement is not available."
            );
        }

        log.info(
                "Playing complaint announcement to supervisor. "
                        + "providerCallId={}, complaintNumber={}",
                providerCallId,
                announcement.getComplaintNumber()
        );

        // 2. Play the announcement privately on the supervisor leg.
        // Persist state before invoking Exotel because the callback
// may arrive immediately after the playback request.
        warmTransferSessionService.updateAnnouncementStatus(
                providerCallId,
                "PLAYING"
        );

        exotelBridgeClient.playAnnouncement(
                providerCallId,
                supervisorLegSid,
                announcement.getAnnouncementText()
        );

        /*
         * Do not join the customer yet.
         *
         * Wait for Exotel to confirm that announcement playback
         * has completed.
         */
    }

    /**
     * Called after Exotel confirms announcement playback completion.
     */


    @Override
    public void handleSupervisorAnnouncementCompleted(
            String providerCallId) {

        validateProviderCallId(providerCallId);

        WarmTransferSession session =
                warmTransferSessionService.getRequired(providerCallId);

        if ("COMPLETED".equalsIgnoreCase(session.getTransferStatus())
                || "BRIDGE_ESTABLISHED".equalsIgnoreCase(
                session.getTransferStatus())) {
            log.info(
                    "Transfer already completed or bridged. Ignoring duplicate callback. providerCallId={}",
                    providerCallId
            );
            return;
        }

        if (!"PLAYING".equalsIgnoreCase(
                session.getAnnouncementStatus())) {
            log.warn(
                    "Announcement is not in PLAYING state. providerCallId={}, status={}",
                    providerCallId,
                    session.getAnnouncementStatus()
            );
            return;
        }

        String customerLegSid = session.getCustomerLegSid();
        String supervisorLegSid = session.getSupervisorLegSid();

        if (customerLegSid == null || customerLegSid.isBlank()
                || supervisorLegSid == null || supervisorLegSid.isBlank()) {
            throw new IllegalStateException(
                    "Customer or supervisor leg SID is missing. providerCallId="
                            + providerCallId
            );
        }

        warmTransferSessionService.updateAnnouncementStatus(
                providerCallId,
                "COMPLETED"
        );

        warmTransferSessionService.updateStatus(
                providerCallId,
                "BRIDGE_CONNECTING"
        );

        // Create the bridge only after the private announcement finishes.
        String bridgeSid = exotelBridgeClient.createBridge(
                providerCallId,
                customerLegSid,
                supervisorLegSid
        );

        if (bridgeSid == null || bridgeSid.isBlank()) {
            warmTransferSessionService.updateFailure(
                    providerCallId,
                    "Exotel did not return a valid bridge SID."
            );
            throw new IllegalStateException(
                    "Exotel bridge creation failed."
            );
        }

        warmTransferSessionService.updateBridge(
                providerCallId,
                bridgeSid
        );

        /*
         * IMPORTANT:
         * Set BRIDGE_ESTABLISHED here ONLY if Exotel confirms that a
         * successful createBridge response means both supplied legs
         * have actually been connected.
         *
         * If Exotel sends a separate bridge-established callback or
         * requires a status API check, wait for that confirmation here.
         */
        warmTransferSessionService.updateStatus(
                providerCallId,
                "BRIDGE_ESTABLISHED"
        );

        log.info(
                "Exotel bridge created. providerCallId={}, bridgeSid={}",
                providerCallId,
                bridgeSid
        );

        handleCustomerBridgeCompleted(providerCallId);
    }


    /**
     * Called after Exotel confirms that customer and supervisor
     * are connected to the bridge.
     */

    @Override
    public void handleCustomerBridgeCompleted(
            String providerCallId) {

        validateProviderCallId(providerCallId);

        WarmTransferSession session =
                warmTransferSessionService.getRequired(providerCallId);

        if ("COMPLETED".equalsIgnoreCase(session.getTransferStatus())) {
            log.info(
                    "Warm transfer already completed. providerCallId={}",
                    providerCallId
            );
            return;
        }

        if (!"BRIDGE_ESTABLISHED".equalsIgnoreCase(
                session.getTransferStatus())) {

            throw new IllegalStateException(
                    "Cannot remove AI media before bridge is established. " +
                            "Current status: " + session.getTransferStatus()
            );
        }

        log.info(
                "Bridge established. Stopping AI media. providerCallId={}",
                providerCallId
        );

        // Stops AI media only. Must not hang up customer or supervisor.
        exotelBridgeClient.removeAiLeg(providerCallId);

        warmTransferSessionService.updateStatus(
                providerCallId,
                "COMPLETED"
        );

        log.info(
                "Warm transfer completed. Customer and supervisor remain " +
                        "connected. providerCallId={}",
                providerCallId
        );
    }


    /**
     * Called when supervisor does not answer or rejects the call.
     */
    @Override
    public void handleSupervisorRejected(String providerCallId) {

        validateProviderCallId(providerCallId);

        warmTransferSessionService.updateFailure(
                providerCallId,
                "Supervisor did not answer or rejected the transfer."
        );

        log.warn(
                "Supervisor unavailable. Applying warm-transfer fallback. "
                        + "providerCallId={}",
                providerCallId
        );

        /*
         * Keep the customer connected to the AI.
         * Let the configured fallback flow handle the call.
         */
        exotelBridgeClient.handleSupervisorUnavailable(
                providerCallId
        );
    }

    private void validateProviderCallId(String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider call ID is required."
            );
        }
    }
}
