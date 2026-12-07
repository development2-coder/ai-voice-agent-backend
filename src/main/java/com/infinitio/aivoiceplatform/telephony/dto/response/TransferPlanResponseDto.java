package com.infinitio.aivoiceplatform.telephony.dto.response;

import lombok.Builder;
import lombok.Getter;

/**
 * Transfer routing policy returned to an Exotel application flow.
 *
 * Exotel must implement consultation, answer detection, caller
 * bridging, and fallback routing using this policy.
 */
@Getter
@Builder
public class ExotelTransferPlanResponseDto {

    private final String providerCallId;

    private final String transferMode;

    private final String primaryDestination;

    private final String fallbackStrategy;

    private final String fallbackDestination;

    private final String fallbackMessage;
}