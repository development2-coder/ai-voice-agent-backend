
package com.infinitio.aivoiceplatform.telephony.service;

public interface ExotelBridgeClient {

    /**
     * Creates a bridge for the existing customer call.
     * Customer is not joined at this point.
     */
    String createBridge(
            String providerCallId,
            String customerLegSid,
            String supervisorLegSid
    );

    /**
     * Calls supervisor as a separate leg.
     */
    SupervisorCallResult dialSupervisor(
            String providerCallId,
            String supervisorNumber
    );

    /**
     * Plays announcement privately on supervisor leg.
     */
    void playAnnouncement(
            String providerCallId,
            String supervisorLegSid,
            String announcementText
    );

    /**
     * Joins customer and supervisor legs to the bridge.
     */
    //void joinCustomerAndSupervisor(String providerCallId);

    /**
     * Removes only the AI leg from the call.
     */
    void removeAiLeg(String providerCallId);

    /**
     * Handles supervisor unavailable/rejected fallback.
     */
    void handleSupervisorUnavailable(String providerCallId);

    record SupervisorCallResult(String legId) {
    }

    String getCustomerLegSid(String providerCallId);
}
