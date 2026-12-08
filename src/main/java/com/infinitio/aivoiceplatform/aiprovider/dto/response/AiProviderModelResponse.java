
package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import lombok.*;

/**
 * Response DTO for displaying an AI provider model.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiProviderModelResponse {

    private String publicId;

    private AiServiceType serviceType;

    private String modelCode;

    private String modelName;

    private Boolean supportsStreaming;

    private Integer isActive;
}
