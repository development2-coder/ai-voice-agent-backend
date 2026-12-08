
package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import lombok.*;

/**
 * Response DTO for a single provider assignment.
 *
 * Used by Super Admin to view provider assignments
 * belonging to a particular Admin.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminProviderAssignmentResponse {

    private String publicId;

    private String adminPublicId;

    private String adminName;

    private String providerPublicId;

    private String providerCode;

    private String providerName;

    private AiServiceType serviceType;

    private String modelPublicId;

    private String modelCode;

    private String modelName;

    private Boolean isDefault;

    private Integer isActive;
}
