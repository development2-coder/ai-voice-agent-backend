package com.infinitio.aivoiceplatform.voicequality.service;

import com.infinitio.aivoiceplatform.voicequality.dto.response.*;

import java.time.LocalDate;
import java.util.List;

public interface VoiceQualityService {

    VoiceQualityOverviewResponse getOverview(
            String tenantId,
            LocalDate from,
            LocalDate to
    );

    List<VoiceQualityTrendResponse> getTrends(
            String tenantId,
            int days
    );

    ProviderQualityResponse getProviderQuality(
            String tenantId,
            LocalDate from,
            LocalDate to
    );

}