package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.telephony.dto.response.ExotelTransferResponseDto;
import com.infinitio.aivoiceplatform.telephony.service.ExotelTransferService;
import com.infinitio.aivoiceplatform.complaint.entity.Complaint;
import com.infinitio.aivoiceplatform.complaint.repository.ComplaintRepository;
import com.infinitio.aivoiceplatform.telephony.dto.response.SupervisorTransferAnnouncementDto;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

/**
 * Default implementation of application-side Exotel
 * transfer routing.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExotelTransferServiceImpl
        implements ExotelTransferService {

    private final CallRepository callRepository;

    private final ComplaintRepository complaintRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public ExotelTransferResponseDto getTransferDestination(
            String providerCallId) {

        if (providerCallId == null
                || providerCallId.isBlank()) {

            log.warn(
                    "Transfer destination requested without "
                            + "provider call ID."
            );

            throw new IllegalArgumentException(
                    "Provider call ID is required."
            );
        }

        log.info(
                "Resolving transfer destination. "
                        + "providerCallId={}",
                providerCallId
        );

        Call call =
                callRepository
                        .findByProviderCallId(providerCallId)
                        .orElseThrow(() -> {

                            log.warn(
                                    "Call not found while resolving "
                                            + "transfer destination. "
                                            + "providerCallId={}",
                                    providerCallId
                            );

                            return new IllegalStateException(
                                    "Call not found for provider call ID."
                            );
                        });

        if (!Boolean.TRUE.equals(call.getTransferRequested())) {
            log.info(
                    "No transfer requested; returning empty destination list for Exotel no-dial branch. providerCallId={}",
                    providerCallId
            );
            return emptyDestinationResponse();
        }

// WARM transfers must be handled by ExotelBridgeServiceImpl.
// Do not expose the supervisor number through the legacy
// Exotel direct-transfer endpoint.
        if ("WARM".equalsIgnoreCase(call.getTransferMode())) {
            log.warn(
                    "Legacy direct transfer blocked for WARM transfer. providerCallId={}",
                    providerCallId
            );

            return emptyDestinationResponse();
        }

        String destination = call.getTransferDestination();
        if (destination == null || destination.isBlank()) {
            if ("WARM".equalsIgnoreCase(call.getTransferMode())
                    && "HANGUP".equalsIgnoreCase(call.getTransferFallbackStrategy())) {
                log.warn(
                        "WARM transfer has no supervisor destination; returning empty list for Exotel Hangup branch. providerCallId={}",
                        providerCallId
                );
                return emptyDestinationResponse();
            }
            throw new IllegalStateException(
                    "Transfer destination is not available and no HANGUP fallback applies."
            );
        }

        log.info(
                "Transfer destination resolved successfully. "
                        + "providerCallId={}, destination={}",
                providerCallId,
                destination
        );

        return ExotelTransferResponseDto.builder()
                .destination(
                        ExotelTransferResponseDto.Destination
                                .builder()
                                .numbers(
                                        java.util.List.of(
                                                destination
                                        )
                                )
                                .build()
                )
                .build();
    }


    private ExotelTransferResponseDto emptyDestinationResponse() {
        return ExotelTransferResponseDto.builder()
                .destination(ExotelTransferResponseDto.Destination.builder()
                        .numbers(java.util.Collections.emptyList())
                        .build())
                .build();
    }


    /**
     * Retrieves the supervisor destination specifically for
     * an active WARM transfer.
     *
     * This method is used by ExotelBridgeServiceImpl and must
     * not be used by the legacy DIRECT transfer endpoint.
     *
     * @param providerCallId Exotel CallSid
     * @return supervisor mobile number
     */
    @Override
    @Transactional(readOnly = true)
    public String getWarmTransferSupervisorNumber(String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider call ID is required."
            );
        }

        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Call not found for provider call ID: "
                                        + providerCallId
                        )
                );

        if (!Boolean.TRUE.equals(call.getTransferRequested())
                || !"WARM".equalsIgnoreCase(call.getTransferMode())) {

            throw new IllegalStateException(
                    "No active WARM transfer found for call: "
                            + providerCallId
            );
        }

        String destination = call.getTransferDestination();

        if (destination == null || destination.isBlank()) {
            throw new IllegalStateException(
                    "Supervisor destination is not available for call: "
                            + providerCallId
            );
        }

        log.info(
                "WARM transfer supervisor destination resolved. providerCallId={}",
                providerCallId
        );

        return destination.trim();
    }

    @Override
    public boolean isTransferRequested(String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider call ID is required."
            );
        }

        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElseThrow(() -> new IllegalStateException(
                        "Call not found for provider call ID: "
                                + providerCallId
                ));

        boolean transferRequested =
                Boolean.TRUE.equals(call.getTransferRequested());

        log.info(
                "Exotel transfer check completed. "
                        + "providerCallId={}, transferRequested={}",
                providerCallId,
                transferRequested
        );

        return transferRequested;
    }


    private static final Integer NOT_DELETED = 0;

    @Override
    @Transactional(readOnly = true)
    public SupervisorTransferAnnouncementDto getSupervisorAnnouncement(
            String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider call ID is required."
            );
        }

        Call call = callRepository
                .findByProviderCallIdAndIsDeleted(
                        providerCallId,
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Call not found for provider call ID."
                        )
                );

        if (!Boolean.TRUE.equals(call.getTransferRequested())
                || !"WARM".equalsIgnoreCase(call.getTransferMode())) {
            throw new IllegalStateException(
                    "No active WARM transfer exists for this call."
            );
        }

        Complaint complaint = complaintRepository
                .findByCall_PublicIdAndIsDeleted(
                        call.getPublicId(),
                        NOT_DELETED
                )
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Complaint not found for this call."
                        )
                );

        if (complaint.getAssignedSupervisor() == null) {
            throw new IllegalStateException(
                    "No supervisor is assigned to this complaint."
            );
        }

        String supervisorName =
                complaint.getAssignedSupervisor().getFullName();

        String complaintNumber = complaint.getComplaintNumber();

        String summary = complaint.getConversationSummary();

        if (summary == null || summary.isBlank()) {
            summary = complaint.getDescription();
        }

        if (summary == null || summary.isBlank()) {
            summary = complaint.getSubject();
        }

        // Keep the spoken announcement short.
        if (summary != null && summary.length() > 400) {
            summary = summary.substring(0, 400) + "...";
        }

        String announcementText =
                "You have a new customer support transfer. "
                        + "Complaint reference number: "
                        + complaintNumber + ". "
                        + "Department: " + complaint.getDepartment() + ". "
                        + "Customer name: "
                        + safeText(complaint.getCustomerName(), "Not provided") + ". "
                        + "Customer mobile number: "
                        + safeText(complaint.getCustomerMobile(), "Not provided") + ". "
                        + "Issue: "
                        + safeText(complaint.getSubject(), "Not provided") + ". "
                        + "Issue summary: "
                        + safeText(summary, "No summary available") + ".";

        log.info(
                "Supervisor announcement prepared. providerCallId={}, "
                        + "complaintNumber={}, supervisor={}",
                providerCallId,
                complaintNumber,
                supervisorName
        );

        return SupervisorTransferAnnouncementDto.builder()
                .complaintNumber(complaintNumber)
                .department(complaint.getDepartment())
                .customerName(complaint.getCustomerName())
                .customerMobile(complaint.getCustomerMobile())
                .subject(complaint.getSubject())
                .complaintSummary(summary)
                .supervisorName(supervisorName)
                .announcementText(announcementText)
                .build();
    }

    private String safeText(String value, String fallback) {
        return value == null || value.isBlank()
                ? fallback
                : value.trim();
    }


}