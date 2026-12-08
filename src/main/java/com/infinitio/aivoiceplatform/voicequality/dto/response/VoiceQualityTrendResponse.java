package com.infinitio.aivoiceplatform.voicequality.dto.response;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
public class VoiceQualityTrendResponse {

    private LocalDate date;

    private Long totalCalls;

    private BigDecimal averageQualityScore;

    private Long averageLatencyMs;

    private Long failedCalls;

}