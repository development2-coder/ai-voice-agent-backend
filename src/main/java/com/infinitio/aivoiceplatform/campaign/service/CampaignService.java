package com.infinitio.aivoiceplatform.campaign.service;

import com.infinitio.aivoiceplatform.campaign.dto.request.CreateCampaignRequest;
import com.infinitio.aivoiceplatform.campaign.dto.request.UpdateCampaignRequest;
import com.infinitio.aivoiceplatform.campaign.dto.response.CampaignResponse;
import com.infinitio.aivoiceplatform.common.dto.PageResponse;

/**
 * Service interface for Campaign.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
public interface CampaignService {

    CampaignResponse create(
            CreateCampaignRequest request
    );

    CampaignResponse update(
            UpdateCampaignRequest request
    );

    CampaignResponse getByPublicId(
            String publicId
    );

    PageResponse<CampaignResponse> getAll();

    /**
     * Retrieves campaigns for a specified tenant.
     *
     * <p>This operation is restricted to SUPER_ADMIN.</p>
     *
     * @param tenantPublicId tenant public identifier
     * @return campaigns belonging to the selected tenant
     */
    PageResponse<CampaignResponse> getByTenantPublicId(
            String tenantPublicId
    );

    void delete(String publicId);

    void activate(String publicId);

    void deactivate(String publicId);

    /**
     * Marks a campaign as completed by its scheduler lifecycle.
     *
     * @param publicId campaign public identifier
     */
    void complete(String publicId);
}