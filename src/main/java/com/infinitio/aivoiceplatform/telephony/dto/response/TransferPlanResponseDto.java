
package com.infinitio.aivoiceplatform.telephony.dto.response;

import lombok.Builder;
import lombok.Getter;

/**
 * Provider-independent transfer plan.
 */
@Getter
@Builder
public class TransferPlanResponseDto {

    private final String callPublicId;
    private final String transferMode;
    private final String primaryDestination;
    private final String fallbackStrategy;
    private final String fallbackDestination;
    private final String fallbackMessage;
}
