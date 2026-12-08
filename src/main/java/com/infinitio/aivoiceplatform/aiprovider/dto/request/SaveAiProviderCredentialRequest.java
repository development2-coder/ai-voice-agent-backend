
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Request DTO for saving provider credentials.
 *
 * The credential value must be encrypted by the backend
 * before it is saved in the database.
 *
 * SECURITY:
 * - Never log this request object.
 * - Never return the credential in API responses.
 * - Never store plaintext API keys in the database.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveAiProviderCredentialRequest {

    @NotBlank(message = "Provider credential is required.")
    @Size(max = 4000, message = "Credential cannot exceed 4000 characters.")
    private String credentialValue;
}
