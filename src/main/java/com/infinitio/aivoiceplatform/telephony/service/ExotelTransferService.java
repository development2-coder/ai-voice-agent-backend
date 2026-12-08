package com.infinitio.aivoiceplatform.telephony.service;

import com.infinitio.aivoiceplatform.telephony.dto.response.ExotelTransferResponseDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.SupervisorTransferAnnouncementDto;
/**
 * Provides application-side transfer routing information
 * required by Exotel during call handoff.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
public interface ExotelTransferService {

    /**
     * Resolves the transfer destination for an Exotel call.
     *
     * @param providerCallId Exotel CallSid
     * @return transfer routing response
     */
    ExotelTransferResponseDto getTransferDestination(
            String providerCallId
    );

    /**
     * Retrieves the supervisor's number for an active WARM transfer.
     *
     * @param providerCallId Exotel CallSid
     * @return supervisor mobile number
     */
    String getWarmTransferSupervisorNumber(String providerCallId);

    boolean isTransferRequested(String providerCallId);

    /**
     * Retrieves complaint and supervisor announcement
     * information for an active WARM transfer.
     *
     * @param providerCallId Exotel CallSid
     * @return supervisor announcement information
     */
    SupervisorTransferAnnouncementDto getSupervisorAnnouncement(
            String providerCallId
    );
}