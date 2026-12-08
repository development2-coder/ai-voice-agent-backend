
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Request DTO for updating an existing AI provider.
 *
 * Provider code is intentionally not editable because
 * it is used as a stable internal provider identifier.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateAiProviderRequest {

    @NotBlank(message = "Provider name is required.")
    @Size(max = 100, message = "Provider name cannot exceed 100 characters.")
    private String providerName;

    @Size(max = 500, message = "Description cannot exceed 500 characters.")
    private String description;

    @Size(max = 500, message = "Base URL cannot exceed 500 characters.")
    private String baseUrl;
}
