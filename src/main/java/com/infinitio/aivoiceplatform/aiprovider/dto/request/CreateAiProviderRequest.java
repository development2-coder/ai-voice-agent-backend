
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.Set;

/**
 * Request DTO for creating a new AI provider.
 *
 * Super Admin uses this request to register providers
 * such as Sarvam AI, ElevenLabs and OpenAI.
 *
 * Service capabilities determine which AI services
 * the provider can be assigned to.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAiProviderRequest {

    @NotBlank(message = "Provider code is required.")
    @Size(max = 50, message = "Provider code cannot exceed 50 characters.")
    private String providerCode;

    @NotBlank(message = "Provider name is required.")
    @Size(max = 100, message = "Provider name cannot exceed 100 characters.")
    private String providerName;

    @Size(max = 500, message = "Description cannot exceed 500 characters.")
    private String description;

    @Size(max = 500, message = "Base URL cannot exceed 500 characters.")
    private String baseUrl;

    @NotEmpty(message = "At least one service capability is required.")
    private Set<AiServiceType> serviceTypes;
}
