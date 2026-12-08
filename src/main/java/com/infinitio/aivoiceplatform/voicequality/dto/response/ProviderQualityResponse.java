package com.infinitio.aivoiceplatform.voicequality.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class ProviderQualityResponse {

    private List<ProviderMetric> stt;

    private List<ProviderMetric> llm;

    private List<ProviderMetric> tts;

    @Data
    @Builder
    public static class ProviderMetric {

        private String provider;

        private Long averageLatencyMs;

        private Long errorCount;

        private Long totalCalls;

    }
}