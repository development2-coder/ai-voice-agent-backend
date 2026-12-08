package com.infinitio.aivoiceplatform.telephony.service;

import com.infinitio.aivoiceplatform.telephony.dto.response.TransferPlanResponseDto;

/**
 * Provider-independent transfer orchestration contract.
 */
public interface TransferService {

    /**
     * Retrieves the transfer plan for an active platform call.
     *
     * @param callPublicId platform call public identifier
     * @return transfer plan
     */
    TransferPlanResponseDto getTransferPlan(String callPublicId);
}