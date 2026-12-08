package com.infinitio.aivoiceplatform.flow.service;

import com.infinitio.aivoiceplatform.flow.dto.response.FlowNodeExecutionLogResponse;
import com.infinitio.aivoiceplatform.flow.entity.FlowExecution;
import com.infinitio.aivoiceplatform.flow.entity.FlowNode;

import java.util.List;
import java.util.Map;

public interface FlowNodeExecutionLogService {

    void recordStarted(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> inputData
    );

    void recordCompleted(
            FlowExecution execution,
            FlowNode node,
            Map<String, Object> inputData,
            Map<String, Object> outputData,
            String outputText,
            String status
    );

    List<FlowNodeExecutionLogResponse> getExecutionHistory(
            String executionPublicId
    );
}