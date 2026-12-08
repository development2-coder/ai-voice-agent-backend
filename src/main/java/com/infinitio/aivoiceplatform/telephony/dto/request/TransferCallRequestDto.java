package com.infinitio.aivoiceplatform.telephony.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request for transferring an active telephony call.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferCallRequestDto {

    /**
     * Provider-specific call identifier, such as Exotel CallSid.
     */
    @NotBlank
    private String providerCallId;

    /**
     * Primary transfer destination.
     */
    /** Required for DIRECT; may be null for WARM when no supervisor is eligible. */
    private String destination;

    /**
     * DIRECT preserves the existing transfer behavior.
     * WARM requests consultation before connecting the caller.
     */
    private String transferMode;

    /**
     * AI resumes the existing AI conversation.
     * DEPARTMENT routes to the configured fallback destination.
     */
    private String fallbackStrategy;

    /**
     * Optional department or queue fallback number.
     */
    private String fallbackDestination;

    /**
     * Optional message played to the caller when transfer fails.
     */
    private String fallbackMessage;
}