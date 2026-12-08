
package com.infinitio.aivoiceplatform.aiprovider.dto.request;

import com.infinitio.aivoiceplatform.aiprovider.enums.AiServiceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

/**
 * Request DTO for assigning AI providers to a particular Admin.
 *
 * Only Super Admin is permitted to execute this operation.
 *
 * Each assignment identifies:
 * 1. Provider
 * 2. AI service type
 * 3. Permitted model
 * 4. Whether it is the default provider for that service
 *
 * All provider and model references use public IDs.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignAdminProvidersRequest {

    @NotBlank(message = "Admin public ID is required.")
    private String adminPublicId;

    @NotEmpty(message = "At least one provider assignment is required.")
    @Valid
    private List<ProviderAssignmentItem> assignments;

    /**
     * Individual provider assignment details.
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProviderAssignmentItem {

        @NotBlank(message = "Provider public ID is required.")
        private String providerPublicId;

        @NotNull(message = "Service type is required.")
        private AiServiceType serviceType;

        /**
         * Optional model public ID.
         * Service layer will validate that the model belongs
         * to the specified provider and service.
         */
        private String modelPublicId;

        @NotNull(message = "Default provider selection is required.")
        private Boolean isDefault;
    }
}
