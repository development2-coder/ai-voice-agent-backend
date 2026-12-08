
package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import lombok.*;

import java.util.List;

/**
 * Response DTO containing all provider assignments
 * for a particular Admin.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminProviderAssignmentListResponse {

    private String adminPublicId;

    private String adminName;

    private List<AdminProviderAssignmentResponse> assignments;
}
