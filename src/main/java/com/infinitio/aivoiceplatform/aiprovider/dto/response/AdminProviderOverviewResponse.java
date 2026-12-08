package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import lombok.*;

import java.util.List;

/**
 * Admin details with all assigned AI providers.
 * Used by Super Admin in the provider assignment overview table.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminProviderOverviewResponse {

    private String adminPublicId;

    private String adminName;

    private String email;

    private List<AdminProviderAssignmentResponse> assignments;
}