
package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import lombok.*;

import java.util.List;

/**
 * Response DTO for displaying provider information.
 *
 * Includes supported capabilities and models.
 * Does not contain API keys or encrypted credentials.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiProviderResponse {

    private String publicId;

    private String providerCode;

    private String providerName;

    private String description;

    private String baseUrl;

    private List<AiServiceType> serviceTypes;

    private List<AiProviderModelResponse> models;

    /**
     * Indicates whether a credential has been configured.
     * The actual credential is never returned.
     */
    private Boolean credentialConfigured;

    private Integer isActive;
}
