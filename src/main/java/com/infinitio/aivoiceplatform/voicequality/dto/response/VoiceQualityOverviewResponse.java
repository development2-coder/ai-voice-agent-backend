package com.infinitio.aivoiceplatform.voicequality.dto.response;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class VoiceQualityOverviewResponse {

    private Long totalCalls;

    private Long completedCalls;

    private Long failedCalls;

    private Long transferredCalls;

    private BigDecimal averageQualityScore;

    private Long averageSttLatencyMs;

    private Long averageLlmLatencyMs;

    private Long averageTtsLatencyMs;

    private Long averageFirstAudioLatencyMs;

    private Long totalInterruptions;

    private Long totalErrors;

}