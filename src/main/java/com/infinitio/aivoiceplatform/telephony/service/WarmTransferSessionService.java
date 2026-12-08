
package com.infinitio.aivoiceplatform.telephony.service;

import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;

public interface WarmTransferSessionService {

    WarmTransferSession create(
            String providerCallId,
            Long createdBy
    );

    WarmTransferSession getRequired(String providerCallId);

    WarmTransferSession updateBridge(
            String providerCallId,
            String bridgeSid
    );

    WarmTransferSession updateSupervisorLeg(
            String providerCallId,
            String supervisorLegSid
    );

    WarmTransferSession updateCustomerLeg(
            String providerCallId,
            String customerLegSid
    );

    WarmTransferSession updateAiLeg(
            String providerCallId,
            String aiLegSid
    );

    WarmTransferSession updateStatus(
            String providerCallId,
            String status
    );

    WarmTransferSession updateAnnouncementStatus(
            String providerCallId,
            String status
    );

    WarmTransferSession updateFailure(
            String providerCallId,
            String reason
    );
}
