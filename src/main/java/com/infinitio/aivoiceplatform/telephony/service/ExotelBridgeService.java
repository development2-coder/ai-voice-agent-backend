
package com.infinitio.aivoiceplatform.telephony.service;

public interface ExotelBridgeService {

    void startWarmTransfer(String providerCallId);

    void handleSupervisorAnswered(
            String providerCallId,
            String supervisorLegSid
    );

    void handleSupervisorAnnouncementCompleted(
            String providerCallId
    );

    void handleSupervisorRejected(
            String providerCallId
    );

    void handleCustomerBridgeCompleted(
            String providerCallId
    );
}
