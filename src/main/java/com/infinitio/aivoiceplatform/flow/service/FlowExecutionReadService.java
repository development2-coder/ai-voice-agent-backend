package com.infinitio.aivoiceplatform.flow.service;

import com.infinitio.aivoiceplatform.flow.dto.response.FlowExecutionResult;

public interface FlowExecutionReadService {

    FlowExecutionResult getExecution(String executionPublicId);
}