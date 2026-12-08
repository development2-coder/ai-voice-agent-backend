package com.infinitio.aivoiceplatform.aiprovider.dto.runtime;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ResolvedAiProvider<T> {

    private final T provider;

    private final String providerCode;

    private final String modelCode;

    private final Long adminId;

    private final String agentPublicId;
}