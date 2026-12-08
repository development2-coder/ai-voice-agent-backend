package com.infinitio.aivoiceplatform.voicequality.dto.request;

import lombok.Data;

@Data
public class QualityEventRequest {

    private String callPublicId;

    private String component;

    private String provider;

    private Long latencyMs;

    private String eventType;

    private String errorMessage;

}